#include "candidate_pins.h"
#include "emoji_limit.h"
#include "emoji_pref.h"
#include "sentence_block.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <ctime>
#include <deque>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <map>
#include <mutex>
#include <set>
#include <sstream>
#include <unordered_map>
#include <utility>
#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/composition.h>
#include <rime/context.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/gear/translator_commons.h>
#include <rime/menu.h>
#include <rime/registry.h>
#include <rime/segmentation.h>
#include <rime/translation.h>

namespace cyime::pins {
namespace {
using namespace rime;

constexpr char kHeader[] = "# CyIME pinned candidates 1: code<TAB>text<TAB>pinned at (Unix seconds)[<TAB>place[<TAB>schema]]";
// How far down the list a pinned word is looked for. The menu of a code rarely goes this deep.
constexpr size_t kScan = 200;
constexpr size_t kMaxPins = 5000, kMaxCode = 64, kMaxText = 256, kMaxSchema = 64;

struct Pin { std::string text; long long time = 0; int place = 0; std::string schema; };

std::mutex mutex;
std::map<std::string, std::vector<Pin>> pins;  // code -> pins, first pinned first
std::vector<std::string> unreadable;           // lines kept as they are, never dropped by a save
std::filesystem::path file;
bool writable = false;
size_t count = 0;

// 本地个人偏好（emoji_pref.h）：独立锁，候选过滤里读、选词成功后写。
std::mutex emoji_mutex;
emoji_pref::Data emoji_prefs;
std::filesystem::path emoji_file;
bool emoji_writable = false;

// 候选指针 → 产出它的原始普通词（表情候选标记 is_emoji）。独立锁，与 emoji_mutex 不嵌套。
struct EmojiOwnerEntry {
  an<Candidate> keep_alive;  // 与 map 键指向同一候选对象，防止地址被复用
  std::string word;
  bool is_emoji = false;
};
struct EmojiOwnerLink {
  std::string word;
  bool is_emoji = false;
};
std::mutex emoji_owner_mutex;
std::unordered_map<const Candidate*, EmojiOwnerEntry> emoji_owners;
std::deque<const Candidate*> emoji_owner_order;
constexpr size_t kMaxEmojiOwners = 2048;

void RememberEmojiOwner(const an<Candidate>& candidate, const std::string& owner, bool is_emoji) {
  if (!candidate || !emoji_pref::ValidWord(owner)) return;
  std::lock_guard<std::mutex> lock(emoji_owner_mutex);
  const Candidate* key = candidate.get();
  const auto found = emoji_owners.find(key);
  if (found != emoji_owners.end()) {
    found->second.word = owner;
    found->second.is_emoji = is_emoji;
    return;
  }
  while (emoji_owners.size() >= kMaxEmojiOwners && !emoji_owner_order.empty()) {
    const Candidate* oldest = emoji_owner_order.front();
    emoji_owner_order.pop_front();
    emoji_owners.erase(oldest);
  }
  emoji_owners.emplace(key, EmojiOwnerEntry{candidate, owner, is_emoji});
  emoji_owner_order.push_back(key);
}

bool LookupEmojiOwner(const Candidate* candidate, EmojiOwnerLink* link) {
  if (!candidate || !link) return false;
  std::lock_guard<std::mutex> lock(emoji_owner_mutex);
  const auto found = emoji_owners.find(candidate);
  if (found == emoji_owners.end()) return false;
  link->word = found->second.word;
  link->is_emoji = found->second.is_emoji;
  return true;
}

// 节流落盘状态（都在 emoji_mutex 保护下访问）。
bool emoji_dirty = false;
bool emoji_last_write_set = false;
std::chrono::steady_clock::time_point emoji_last_write;
// 当前挂在哪个 Context 的 commit_notifier 上（全局最多一条连接）。
std::mutex commit_hook_mutex;
Context* hooked_context = nullptr;
connection commit_connection;
std::atomic<std::uint64_t> commit_seq{0};

bool Valid(const std::string& code, const std::string& text) {
  return !code.empty() && code.size() <= kMaxCode && !text.empty() && text.size() <= kMaxText &&
         code.find_first_of("\t\r\n") == std::string::npos && text.find_first_of("\t\r\n") == std::string::npos;
}

void Load() {
  pins.clear();
  unreadable.clear();
  count = 0;
  std::error_code error;
  const bool exists = std::filesystem::exists(file, error);
  std::ifstream in(file, std::ios::binary);
  // A file that exists but cannot be read is never overwritten.
  writable = !exists || static_cast<bool>(in);
  if (!in) return;
  std::string line;
  while (std::getline(in, line)) {
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty() || line == kHeader) continue;
    if (line.front() == '#') { unreadable.push_back(line); continue; }
    const auto first = line.find('\t');
    const auto second = first == std::string::npos ? first : line.find('\t', first + 1);
    const auto code = line.substr(0, first);
    const auto text = first == std::string::npos ? std::string() :
        line.substr(first + 1, second == std::string::npos ? std::string::npos : second - first - 1);
    long long time = 0;
    int place = 0;
    std::string schema;
    if (second != std::string::npos) {
      const auto third = line.find('\t', second + 1);
      const auto fourth = third == std::string::npos ? third : line.find('\t', third + 1);
      try {
        time = std::stoll(line.substr(second + 1, third == std::string::npos ? std::string::npos : third - second - 1));
        if (third != std::string::npos)
          place = std::stoi(line.substr(third + 1, fourth == std::string::npos ? std::string::npos : fourth - third - 1));
      } catch (...) { time = -1; }
      if (fourth != std::string::npos) schema = line.substr(fourth + 1);
    }
    auto& list = pins[NormalizeCode(code)];
    if (!Valid(code, text) || time < 0 || place < 0 || place > kMaxPlace || count >= kMaxPins ||
        schema.size() > kMaxSchema || schema.find('\t') != std::string::npos ||
        std::any_of(list.begin(), list.end(), [&](const Pin& pin) { return pin.text == text; })) {
      if (list.empty()) pins.erase(NormalizeCode(code));
      unreadable.push_back(line);
      continue;
    }
    list.push_back({text, time, place, schema});
    ++count;
  }
  for (auto& [code, list] : pins)
    std::stable_sort(list.begin(), list.end(), [](const Pin& a, const Pin& b) { return a.time < b.time; });
}

bool Save() {
  if (!writable || file.empty()) return false;
  auto pending = file;
  pending += ".tmp";
  {
    std::ofstream out(pending, std::ios::binary | std::ios::trunc);
    if (!out) return false;
    out << kHeader << '\n';
    for (const auto& line : unreadable) out << line << '\n';
    for (const auto& [code, list] : pins)
      for (const auto& pin : list) {
        out << code << '\t' << pin.text << '\t' << pin.time;
        // Front pins without a schema keep the old three columns; a schema needs the place column before it.
        if (pin.place > 0 || !pin.schema.empty()) out << '\t' << pin.place;
        if (!pin.schema.empty()) out << '\t' << pin.schema;
        out << '\n';
      }
    out.flush();
    if (!out) return false;
  }
  std::error_code error;
  std::filesystem::rename(pending, file, error);  // replaces the old file on Windows too
  return !error;
}

void LoadEmojiPrefs() {
  emoji_prefs = emoji_pref::Data{};
  std::error_code error;
  const bool exists = std::filesystem::exists(emoji_file, error);
  std::ifstream in(emoji_file, std::ios::binary);
  // A file that exists but cannot be read is never overwritten.
  emoji_writable = !exists || static_cast<bool>(in);
  if (!in) return;
  std::string content((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
  emoji_prefs = emoji_pref::Parse(content);
}

bool SaveEmojiPrefs() {
  if (!emoji_writable || emoji_file.empty()) return false;
  auto pending = emoji_file;
  pending += ".tmp";
  {
    std::ofstream out(pending, std::ios::binary | std::ios::trunc);
    if (!out) return false;
    const std::string content = emoji_pref::Serialize(emoji_prefs);
    out.write(content.data(), static_cast<std::streamsize>(content.size()));
    out.flush();
    if (!out) return false;
  }
  std::error_code error;
  std::filesystem::rename(pending, emoji_file, error);
  return !error;
}

// The menu of a code with pins: the first candidates are read (until every pin is found and every fixed
// place is filled, at most kScan) and put in order by detail::Arrange; the rest follow as they come, without
// another copy of a pinned word. Words not offered for this input are not added.
class PinTranslation : public Translation {
 public:
  PinTranslation(an<Translation> source, const std::vector<detail::Placed>& pins) : source_(source) {
    size_t needed = 0;  // candidates to read so that the highest fixed place exists
    for (const auto& pin : pins) needed = std::max(needed, static_cast<size_t>(pin.place));
    std::set<std::string> wanted;
    for (const auto& pin : pins) wanted.insert(pin.text);
    CandidateList scanned;
    std::vector<std::string> texts;
    std::set<std::string> found;
    // Non-pinned candidates read, so that `needed` counts places the pins do not take.
    size_t others = 0;
    while (scanned.size() < kScan && !source_->exhausted() &&
           (found.size() < wanted.size() || others + found.size() < needed)) {
      auto candidate = source_->Peek();
      source_->Next();
      if (!candidate) continue;
      if (wanted.count(candidate->text())) found.insert(candidate->text()); else ++others;
      scanned.push_back(candidate);
      texts.push_back(candidate->text());
    }
    for (const auto index : detail::Arrange(texts, pins)) buffered_.push_back(scanned[index]);
    moved_ = found;
    Advance();
  }
  bool Next() override {
    if (exhausted()) return false;
    if (source_at_current_) {
      source_at_current_ = false;
      source_->Next();
    }
    Advance();
    return !exhausted();
  }
  an<Candidate> Peek() override { return current_; }

 private:
  void Advance() {
    current_.reset();
    if (position_ < buffered_.size()) {
      current_ = buffered_[position_++];
      return;
    }
    while (!source_->exhausted()) {
      auto candidate = source_->Peek();
      // A pinned word already placed is not offered a second time further down.
      if (!candidate || moved_.count(candidate->text())) {
        source_->Next();
        continue;
      }
      current_ = candidate;
      source_at_current_ = true;
      return;
    }
    set_exhausted(true);
  }
  an<Translation> source_;
  CandidateList buffered_;
  size_t position_ = 0;
  std::set<std::string> moved_;
  an<Candidate> current_;
  bool source_at_current_ = false;
};

std::vector<detail::Placed> PinsOf(const std::string& code) {
  std::vector<detail::Placed> placed;
  std::lock_guard<std::mutex> lock(mutex);
  const auto found = pins.find(code);
  if (found == pins.end()) return placed;
  for (const auto& pin : found->second) placed.push_back({pin.text, pin.place});
  return placed;
}

// 候选里的附加条目（时间日期、希腊字母、表情）同类首栏最多一个、最早排第三（emoji_limit.h）：
// - 普通词保前两位；同类首项在前面不够两个普通词时先压着，够了按时间日期→希腊字母→表情依次放出；
// - 多余的时间日期与希腊字母包成 cyime_*_extra 延后到前 4 个普通词之后并仅在展开页显示；
// - 每个普通词的表情组先按本地偏好（这个词总选哪个表情）重排，再交给 ExtraPlacement：
//   第 1 个照旧争顶条主位置，第 2–4 个与进不了顶条的第 1 个包成 cyime_emoji_extra 延后；
//   只有前 2 个有表情的词组能给展开页补项，更后的词组若顶条已占就整组丢弃；第 5 个起丢弃；
//   不够两个普通词而进不了候选栏的主表情在流尽头也按仅展开项发出；
// - 用户固定的候选（`pinned`）按普通词原样放过，固定的表情也算那一个。
class ExtraLimitTranslation : public Translation {
 public:
  ExtraLimitTranslation(an<Translation> source, std::set<std::string> pinned, bool pinned_emoji)
      : source_(std::move(source)), pinned_(std::move(pinned)), placement_(pinned_emoji) {
    Advance();
  }
  bool Next() override {
    if (exhausted()) return false;
    if (source_at_current_) {
      source_at_current_ = false;
      source_->Next();
    }
    Advance();
    return !exhausted();
  }
  an<Candidate> Peek() override { return current_; }

 private:
  emoji_limit::ExtraKind Classify(const an<Candidate>& candidate) const {
    if (pinned_.count(candidate->text())) return emoji_limit::ExtraKind::kNormal;
    // Only emoji a simplifier (simplifier@emoji) put after a word; punct lists and user phrases are left alone.
    if (candidate->type() == "simplified" && emoji_limit::IsEmoji(candidate->text())) {
      return emoji_limit::ExtraKind::kEmoji;
    }
    // Check genuine candidate type too so traditionalized datetime hints (e.g. 周六 -> 週六) keep their kind.
    const auto genuine = Candidate::GetGenuineCandidate(candidate);
    const std::string& type = genuine ? genuine->type() : candidate->type();
    if (emoji_limit::IsDatetimeType(candidate->type()) || emoji_limit::IsDatetimeType(type)) {
      return emoji_limit::ExtraKind::kDatetime;
    }
    if (emoji_limit::IsGreekType(candidate->type()) || emoji_limit::IsGreekType(type)) {
      return emoji_limit::ExtraKind::kGreek;
    }
    return emoji_limit::ExtraKind::kNormal;
  }

  static an<Candidate> WrapOverflow(const an<Candidate>& candidate, emoji_limit::ExtraKind kind) {
    const char* extra_type = emoji_limit::OverflowTypeFor(kind);
    if (candidate->type() == extra_type) return candidate;
    return New<ShadowCandidate>(candidate, extra_type, std::string(), std::string(), true);
  }

  an<Candidate> TakeHeld(emoji_limit::ExtraKind kind) {
    if (kind == emoji_limit::ExtraKind::kDatetime) return std::move(held_datetime_);
    if (kind == emoji_limit::ExtraKind::kGreek) return std::move(held_greek_);
    if (kind == emoji_limit::ExtraKind::kEmoji) return std::move(held_emoji_);
    return nullptr;
  }

  void StoreHeld(emoji_limit::ExtraKind kind, an<Candidate> candidate) {
    if (kind == emoji_limit::ExtraKind::kDatetime) held_datetime_ = std::move(candidate);
    else if (kind == emoji_limit::ExtraKind::kGreek) held_greek_ = std::move(candidate);
    else if (kind == emoji_limit::ExtraKind::kEmoji) held_emoji_ = std::move(candidate);
  }

  struct PendingCandidate {
    an<Candidate> candidate;
    std::string emoji_owner;  // 空表示非表情溢出项
  };

  // 把 source_ 上一段连续的简化器表情先消费进本地队列，按它前面最近的普通词偏好重排。
  // 消费过的表情已调过 source_->Next()，以后从队列吐出时 source_at_current_ 保持 false，
  // Next() 不会对 source_ 多推进一步。
  void BufferEmojiGroup() {
    const std::string owner = last_normal_word_;
    std::vector<an<Candidate>> group;
    std::set<std::string> seen;
    while (!source_->exhausted()) {
      auto candidate = source_->Peek();
      if (!candidate) {
        source_->Next();
        continue;
      }
      if (Classify(candidate) != emoji_limit::ExtraKind::kEmoji) break;
      // 同一组里重复文字只留第一个（与上游 uniquifier 对已在菜单里的候选一样，不重复上屏）。
      if (seen.insert(candidate->text()).second) group.push_back(candidate);
      source_->Next();
    }
    if (group.empty()) return;
    // 该组表情对应的普通词候选（也记入同一张指针表，普通词上屏时用于准确计入分母）。
    RememberEmojiOwner(last_normal_candidate_, owner, false);
    std::vector<std::string> original;
    original.reserve(group.size());
    for (const auto& candidate : group) original.push_back(candidate->text());
    std::vector<std::string> reordered = original;
    ReorderEmojiCandidates(last_normal_word_, reordered);
    if (reordered != original) {
      const auto found = std::find(original.begin(), original.end(), reordered.front());
      if (found != original.end()) {
        const auto index = static_cast<std::size_t>(found - original.begin());
        if (index > 0) {
          const auto offset = static_cast<std::ptrdiff_t>(index);
          std::rotate(group.begin(), group.begin() + offset, group.begin() + offset + 1);
        }
      }
    }
    for (auto& candidate : group) {
      emoji_buffer_.push_back(PendingCandidate{std::move(candidate), owner});
    }
  }

  void Advance() {
    current_.reset();
    source_at_current_ = false;
    while (true) {
      if (const auto due = placement_.NextPrimaryDue(); due != emoji_limit::ExtraKind::kNormal) {
        const std::string owner =
            due == emoji_limit::ExtraKind::kEmoji ? std::move(held_emoji_owner_) : std::string();
        current_ = TakeHeld(due);
        placement_.MarkPrimaryShown(due);
        if (current_) {
          if (!owner.empty()) RememberEmojiOwner(current_, owner, true);
          return;
        }
        continue;
      }
      if (placement_.OverflowDue() && !deferred_overflow_.empty()) {
        auto item = std::move(deferred_overflow_.front());
        deferred_overflow_.pop_front();
        current_ = std::move(item.candidate);
        if (!item.emoji_owner.empty()) RememberEmojiOwner(current_, item.emoji_owner, true);
        return;
      }
      // 本地队列里的表情已经从 source_ 消费过（source_at_current_ 保持 false）。
      if (!emoji_buffer_.empty()) {
        auto item = std::move(emoji_buffer_.front());
        emoji_buffer_.pop_front();
        // 同一个表情文字整个菜单只放第一个；重复的不能喂给 Offer，免得虚增组计数。
        if (!claimed_emoji_texts_.insert(item.candidate->text()).second) continue;
        switch (placement_.Offer(emoji_limit::ExtraKind::kEmoji)) {
          case emoji_limit::ExtraPlacement::Action::kShow:
            current_ = std::move(item.candidate);
            if (!item.emoji_owner.empty()) RememberEmojiOwner(current_, item.emoji_owner, true);
            return;
          case emoji_limit::ExtraPlacement::Action::kShowOverflow:
            current_ = WrapOverflow(item.candidate, emoji_limit::ExtraKind::kEmoji);
            if (!item.emoji_owner.empty()) RememberEmojiOwner(current_, item.emoji_owner, true);
            return;
          case emoji_limit::ExtraPlacement::Action::kHoldPrimary:
            held_emoji_ = std::move(item.candidate);
            held_emoji_owner_ = std::move(item.emoji_owner);
            break;
          case emoji_limit::ExtraPlacement::Action::kHoldOverflow:
            deferred_overflow_.push_back(PendingCandidate{
                WrapOverflow(item.candidate, emoji_limit::ExtraKind::kEmoji), std::move(item.emoji_owner)});
            break;
          case emoji_limit::ExtraPlacement::Action::kDrop:
            break;
        }
        continue;
      }
      if (source_->exhausted()) {
        // Source exhausted: flush any held datetime/greek primary (for pure shortcuts like rqzh/rqen),
        // keep a held emoji that never reached third place as an expanded-only extra, then any deferred items.
        if (const auto end_due = placement_.NextPrimaryAtEnd(); end_due != emoji_limit::ExtraKind::kNormal) {
          const std::string owner =
              end_due == emoji_limit::ExtraKind::kEmoji ? std::move(held_emoji_owner_) : std::string();
          auto held = TakeHeld(end_due);
          placement_.MarkPrimaryShown(end_due);
          if (held) {
            if (end_due == emoji_limit::ExtraKind::kEmoji) {
              current_ = WrapOverflow(held, end_due);
              if (!owner.empty()) RememberEmojiOwner(current_, owner, true);
            } else {
              current_ = std::move(held);
            }
            return;
          }
          continue;
        }
        if (!deferred_overflow_.empty()) {
          auto item = std::move(deferred_overflow_.front());
          deferred_overflow_.pop_front();
          current_ = std::move(item.candidate);
          if (!item.emoji_owner.empty()) RememberEmojiOwner(current_, item.emoji_owner, true);
          return;
        }
        set_exhausted(true);
        return;
      }
      // Keep source_ positioned on a directly yielded candidate until Next() runs (after Menu::Prepare
      // appends current_ to Menu::candidates_), so upstream UniquifiedTranslation sees it in
      // Menu::candidates_ and merges duplicates instead of letting the last candidate repeat.
      auto candidate = source_->Peek();
      if (!candidate) {
        source_->Next();
        continue;
      }
      const auto kind = Classify(candidate);
      if ((kind == emoji_limit::ExtraKind::kDatetime || kind == emoji_limit::ExtraKind::kGreek) &&
          !seen_extras_.insert(candidate->text()).second) {
        source_->Next();
        continue;
      }
      if (kind == emoji_limit::ExtraKind::kEmoji) {
        BufferEmojiGroup();
        continue;
      }
      switch (placement_.Offer(kind)) {
        case emoji_limit::ExtraPlacement::Action::kShow:
          if (kind == emoji_limit::ExtraKind::kNormal && !emoji_limit::IsEmoji(candidate->text())) {
            last_normal_word_ = candidate->text();
            last_normal_candidate_ = candidate;
          }
          current_ = candidate;
          source_at_current_ = true;
          return;
        case emoji_limit::ExtraPlacement::Action::kShowOverflow:
          current_ = WrapOverflow(candidate, kind);
          source_at_current_ = true;
          return;
        case emoji_limit::ExtraPlacement::Action::kHoldPrimary:
          StoreHeld(kind, candidate);
          source_->Next();
          break;
        case emoji_limit::ExtraPlacement::Action::kHoldOverflow:
          deferred_overflow_.push_back(PendingCandidate{WrapOverflow(candidate, kind), std::string()});
          source_->Next();
          break;
        case emoji_limit::ExtraPlacement::Action::kDrop:
          source_->Next();
          break;
      }
    }
  }
  an<Translation> source_;
  std::set<std::string> pinned_;
  std::set<std::string> seen_extras_;
  emoji_limit::ExtraPlacement placement_;
  an<Candidate> held_datetime_;
  an<Candidate> held_greek_;
  an<Candidate> held_emoji_;
  std::string held_emoji_owner_;
  std::deque<PendingCandidate> deferred_overflow_;
  std::deque<PendingCandidate> emoji_buffer_;
  std::string last_normal_word_;
  an<Candidate> last_normal_candidate_;
  std::set<std::string> claimed_emoji_texts_;
  an<Candidate> current_;
  bool source_at_current_ = false;
};

// 强偏好晋升：某个词的表情已进入首位晋升状态时，把缓冲区里已登记归属且尚未被手动固定的那个表情
// 移到这批候选的最前面（候选栏索引 0）。只预读前 32 个流位置，不越过中间的普通候选继续找；
// 缓冲项从 source_ 消费过，发出时不重复推进 source_，缓冲发完后再逐条转发剩余流。
// 预读发生在 Menu::Prepare 把候选写入 Menu::candidates_ 之前，上游 UniquifiedTranslation 看不到
// 这批缓冲项；因此预读时按文字合并重复项（同样是 UniquifiedCandidate），不靠 moved_ 另记已放项。
class PromotedEmojiTranslation : public Translation {
 public:
  PromotedEmojiTranslation(an<Translation> source, const std::set<std::string>& pinned)
      : source_(std::move(source)) {
    constexpr size_t kLookahead = 32;
    size_t positions = 0;
    while (positions < kLookahead && !source_->exhausted()) {
      auto candidate = source_->Peek();
      source_->Next();
      ++positions;
      if (!candidate) continue;
      BufferCandidate(candidate);
    }
    for (size_t i = 0; i < buffered_.size(); ++i) {
      const auto& candidate = buffered_[i];
      if (!candidate || pinned.count(candidate->text()) ||
          emoji_limit::IsExpandedExtraType(candidate->type()) ||
          !emoji_limit::IsEmoji(candidate->text())) {
        continue;
      }
      EmojiOwnerLink link;
      if (!LookupEmojiOwner(candidate.get(), &link) || !link.is_emoji || link.word.empty()) continue;
      if (!IsPromotedForWord(link.word, candidate->text())) continue;
      if (i > 0) {
        const auto offset = static_cast<std::ptrdiff_t>(i);
        std::rotate(buffered_.begin(), buffered_.begin() + offset, buffered_.begin() + offset + 1);
      }
      break;
    }
    Advance();
  }
  bool Next() override {
    if (exhausted()) return false;
    if (source_at_current_) {
      source_at_current_ = false;
      source_->Next();
    }
    Advance();
    return !exhausted();
  }
  an<Candidate> Peek() override { return current_; }

 private:
  void BufferCandidate(const an<Candidate>& candidate) {
    const auto same = std::find_if(buffered_.begin(), buffered_.end(),
                                   [&](const an<Candidate>& item) {
                                     return item->text() == candidate->text();
                                   });
    if (same == buffered_.end()) {
      buffered_.push_back(candidate);
      return;
    }
    if (auto merged = As<UniquifiedCandidate>(*same)) {
      merged->Append(candidate);
      return;
    }
    auto merged = New<UniquifiedCandidate>(*same, "uniquified");
    merged->Append(candidate);
    // 合并会用新对象替换原候选指针，把生成时登记的归属词同步过去。
    EmojiOwnerLink link;
    if (LookupEmojiOwner(same->get(), &link)) {
      RememberEmojiOwner(merged, link.word, link.is_emoji);
    }
    *same = std::move(merged);
  }

  void Advance() {
    current_.reset();
    if (position_ < buffered_.size()) {
      current_ = buffered_[position_++];
      return;
    }
    while (!source_->exhausted()) {
      auto candidate = source_->Peek();
      if (!candidate) {
        source_->Next();
        continue;
      }
      current_ = candidate;
      source_at_current_ = true;
      return;
    }
    set_exhausted(true);
  }
  an<Translation> source_;
  CandidateList buffered_;
  size_t position_ = 0;
  an<Candidate> current_;
  bool source_at_current_ = false;
};

// 删掉的现算整句（sentence_block.h）：cyime_sentence_block.txt 只由安卓端写，按修改时间和大小缓存，变了才重读。
// Initialize 用和 cyime_pins.txt 同一个用户目录打开它；没打开时什么都不挪。
sentence_block::BlockFile block_file;

// A sentence the engine composed (two words or more), not a dictionary or user word.
bool ComposedSentence(const an<Candidate>& candidate) {
  const auto sentence = As<Sentence>(Candidate::GetGenuineCandidate(candidate));
  return sentence && sentence->components().size() >= 2;
}

// The menu of a code with blocked sentences: candidates are read until sentence_block::kKeep others are found (or the
// menu ends); a blocked sentence among them goes after those, the rest follow as they come.
class SentenceBlockTranslation : public Translation {
 public:
  // `blocked`: the sentences blocked for `code`, the code of the segment; only a candidate spanning that same code
  // (a sentence of the whole segment, as SentenceBlockList.kt records it) is moved.
  SentenceBlockTranslation(an<Translation> source, const std::string& input, const std::string& code,
                           const std::set<std::string>& blocked)
      : source_(std::move(source)) {
    CandidateList scanned;
    std::vector<bool> flags;
    size_t others = 0;
    while (others < sentence_block::kKeep && scanned.size() < kScan && !source_->exhausted()) {
      auto candidate = source_->Peek();
      source_->Next();
      if (!candidate) continue;
      const bool hit = blocked.count(candidate->text()) && candidate->end() > candidate->start() &&
          candidate->end() <= input.size() && ComposedSentence(candidate) &&
          sentence_block::NormalizeCode(input.substr(candidate->start(), candidate->end() - candidate->start())) == code;
      if (!hit) ++others;
      scanned.push_back(candidate);
      flags.push_back(hit);
    }
    for (const auto index : sentence_block::Demote(flags)) buffered_.push_back(scanned[index]);
    Advance();
  }
  bool Next() override {
    if (exhausted()) return false;
    if (source_at_current_) {
      source_at_current_ = false;
      source_->Next();
    }
    Advance();
    return !exhausted();
  }
  an<Candidate> Peek() override { return current_; }

 private:
  void Advance() {
    current_.reset();
    if (position_ < buffered_.size()) {
      current_ = buffered_[position_++];
      return;
    }
    while (!source_->exhausted()) {
      auto candidate = source_->Peek();
      if (!candidate) {
        source_->Next();
        continue;
      }
      current_ = candidate;
      source_at_current_ = true;
      return;
    }
    set_exhausted(true);
  }
  an<Translation> source_;
  CandidateList buffered_;
  size_t position_ = 0;
  an<Candidate> current_;
  bool source_at_current_ = false;
};

// Appended by the engine after every schema's own filters (engine.cc): the emoji limit for every menu, blocked
// sentences moved down, then the pins of the code when it has any (a pin still wins over a block).
class PinFilter : public Filter {
 public:
  explicit PinFilter(const Ticket& ticket) : Filter(ticket) {}
  // The engine applies a filter right after asking whether it applies to the segment.
  bool AppliesToSegment(Segment* segment) override {
    pinned_.clear();
    blocked_.clear();
    input_.clear();
    code_.clear();
    if (!engine_ || !segment || !engine_->context()) return false;
    const auto& input = engine_->context()->composition().input();
    if (segment->end > segment->start && segment->end <= input.size()) {
      const auto code = NormalizeCode(input.substr(segment->start, segment->end - segment->start));
      pinned_ = PinsOf(code);
      blocked_ = block_file.For(code);
      if (!blocked_.empty()) { input_ = input; code_ = code; }
    }
    return true;
  }
  an<Translation> Apply(an<Translation> translation, CandidateList*) override {
    if (!translation) return translation;
    std::set<std::string> texts;
    bool pinned_emoji = false;
    for (const auto& pin : pinned_) {
      texts.insert(pin.text);
      pinned_emoji = pinned_emoji || emoji_limit::IsEmoji(pin.text);
    }
    translation = New<ExtraLimitTranslation>(translation, texts, pinned_emoji);
    // 强偏好表情升到第 1 位；有手动固定时由外层 PinTranslation 的 Arrange 把固定的候选项排在前面。
    translation = New<PromotedEmojiTranslation>(translation, texts);
    if (!blocked_.empty()) translation = New<SentenceBlockTranslation>(translation, input_, code_, blocked_);
    if (pinned_.empty()) return translation;
    return New<PinTranslation>(translation, pinned_);
  }

 private:
  std::vector<detail::Placed> pinned_;
  std::set<std::string> blocked_;
  std::string input_;
  std::string code_;
};

// Adds, moves (place changed) or removes the pin of `text` for `code` and saves. `place` -1 removes.
// True when the pins now are as requested.
bool Change(const std::string& code, const std::string& text, int place, const std::string& schema = {}) {
  if (!Valid(code, text) || place < -1 || place > kMaxPlace || schema.size() > kMaxSchema ||
      schema.find_first_of("\t\r\n") != std::string::npos) return false;
  std::lock_guard<std::mutex> lock(mutex);
  auto& list = pins[code];
  const auto existing = std::find_if(list.begin(), list.end(), [&](const Pin& pin) { return pin.text == text; });
  const bool unchanged = place < 0 ? existing == list.end() : existing != list.end() && existing->place == place;
  if (unchanged) {
    if (list.empty()) pins.erase(code);
    return true;
  }
  const auto before = list;
  const auto countBefore = count;
  // Moving a pin to another place keeps the schema it was first pinned in when none is given now.
  const auto pinnedIn = !schema.empty() || existing == list.end() ? schema : existing->schema;
  if (existing != list.end()) { list.erase(existing); --count; }
  // One place holds one word: a word fixed at a place another pin of this code holds replaces that pin, which
  // goes back to its learned order. Pushing it one place down instead (as before) made both cards wrong: the new
  // word showed 「第 2 位」 at 3, and the words fixed below it moved down one each.
  if (place > 0) {
    const auto size = list.size();
    list.erase(std::remove_if(list.begin(), list.end(), [&](const Pin& pin) { return pin.place == place; }), list.end());
    count -= size - list.size();
  }
  if (place >= 0) {
    if (count >= kMaxPins) { list = before; count = countBefore; if (list.empty()) pins.erase(code); return false; }
    // Later than every pin of this code, so a clock set back still appends.
    long long time = static_cast<long long>(std::time(nullptr));
    for (const auto& pin : list) time = std::max(time, pin.time);
    list.push_back({text, time, place, pinnedIn});
    ++count;
  }
  if (list.empty()) pins.erase(code);
  if (!Save()) {
    if (before.empty()) pins.erase(code); else pins[code] = before;
    count = countBefore;
    return false;
  }
  return true;
}
}  // namespace

void Initialize(const std::string& user_dir) {
  {
    std::lock_guard<std::mutex> lock(mutex);
    file = std::filesystem::u8path(user_dir) / "cyime_pins.txt";
    Load();
  }
  {
    std::lock_guard<std::mutex> lock(emoji_mutex);
    emoji_file = std::filesystem::u8path(user_dir) / "cyime_emoji_prefs.txt";
    LoadEmojiPrefs();
    emoji_dirty = false;
    emoji_last_write_set = false;
  }
  block_file.Open(user_dir);
  Registry::instance().Register("cyime_pins", new Component<PinFilter>());
}

std::string NormalizeCode(const std::string& input) {
  std::string code;
  for (const char c : input)
    if (c != '\'' && c != ' ') code.push_back(c);
  return code;
}

std::string ActiveCode(Context* context) {
  if (!context || context->composition().empty()) return {};
  const auto& composition = context->composition();
  const auto& segment = composition.back();
  const auto& input = composition.input();
  if (segment.end <= segment.start || segment.end > input.size()) return {};
  return NormalizeCode(input.substr(segment.start, segment.end - segment.start));
}

void ReorderEmojiCandidates(const std::string& word, std::vector<std::string>& emojis) {
  if (word.empty() || emojis.size() < 2) return;
  std::lock_guard<std::mutex> lock(emoji_mutex);
  const auto reordered = emoji_pref::ReorderByPreference(emoji_prefs, word, emojis);
  emojis = reordered;
}

namespace {

bool HasWordStats(const std::string& word) {
  std::lock_guard<std::mutex> lock(emoji_mutex);
  return emoji_prefs.words.find(word) != emoji_prefs.words.end();
}

void NoteCompositionCommit(Context* context) {
  ++commit_seq;
  if (!context) return;
  for (const auto& segment : context->composition()) {
    if (segment.HasTag("phony")) continue;
    const auto candidate = segment.GetSelectedCandidate();
    if (!candidate) continue;
    CommitOutcome outcome;
    if (!ResolveOutcomeForCandidate(candidate, &outcome)) continue;
    if (!outcome.word.empty()) {
      RecordWordCommit(outcome.word, outcome.is_emoji ? outcome.emoji : std::string());
    }
  }
}

}  // namespace

bool ResolveOutcomeForCandidate(const std::shared_ptr<rime::Candidate>& candidate,
                                CommitOutcome* outcome) {
  if (!candidate || !outcome) return false;
  EmojiOwnerLink link;
  if (LookupEmojiOwner(candidate.get(), &link)) {
    if (link.is_emoji) {
      if (!emoji_pref::ValidWord(link.word) || !emoji_limit::IsEmoji(candidate->text())) return false;
      outcome->word = link.word;
      outcome->emoji = candidate->text();
      outcome->is_emoji = true;
      return true;
    }
    if (!emoji_pref::ValidWord(link.word)) return false;
    outcome->word = link.word;
    outcome->emoji.clear();
    outcome->is_emoji = false;
    return true;
  }
  const std::string& text = candidate->text();
  if (emoji_limit::IsExpandedExtraType(candidate->type()) || emoji_limit::IsEmoji(text) ||
      !emoji_pref::ValidWord(text)) {
    return false;
  }
  if (!HasWordStats(text)) return false;
  outcome->word = text;
  outcome->emoji.clear();
  outcome->is_emoji = false;
  return true;
}

bool ResolveOutcomeForText(Context* context, const std::string& text, CommitOutcome* outcome) {
  if (!context || !outcome || text.empty() || context->composition().empty()) return false;
  const auto& menu = context->composition().back().menu;
  if (!menu) return false;
  CommitOutcome fallback;
  bool have_fallback = false;
  for (size_t i = 0; i < kScan; ++i) {
    const auto candidate = menu->GetCandidateAt(i);
    if (!candidate) break;
    if (candidate->text() != text) continue;
    EmojiOwnerLink link;
    if (LookupEmojiOwner(candidate.get(), &link)) {
      if (ResolveOutcomeForCandidate(candidate, outcome)) return true;
      continue;
    }
    if (!have_fallback) {
      CommitOutcome resolved;
      if (ResolveOutcomeForCandidate(candidate, &resolved)) {
        fallback = std::move(resolved);
        have_fallback = true;
      }
    }
  }
  if (have_fallback) {
    *outcome = std::move(fallback);
    return true;
  }
  return false;
}

bool RecordWordCommit(const std::string& word, const std::string& emoji_or_empty) {
  const long long now = static_cast<long long>(std::time(nullptr));
  std::lock_guard<std::mutex> lock(emoji_mutex);
  if (!emoji_pref::ObserveCommit(emoji_prefs, word, emoji_or_empty, now)) return false;
  emoji_dirty = true;
  const auto steady = std::chrono::steady_clock::now();
  if (!emoji_last_write_set || steady - emoji_last_write >= std::chrono::seconds(2)) {
    emoji_last_write = steady;
    emoji_last_write_set = true;
    if (SaveEmojiPrefs()) emoji_dirty = false;
  }
  return true;
}

void EnsureCommitHook(Context* context) {
  if (!context) return;
  std::lock_guard<std::mutex> lock(commit_hook_mutex);
  if (hooked_context == context && commit_connection.connected()) return;
  commit_connection.disconnect();
  commit_connection = context->commit_notifier().connect([](Context* ctx) { NoteCompositionCommit(ctx); });
  hooked_context = context;
}

std::uint64_t CommitEventSeq() {
  return commit_seq.load();
}

void FlushEmojiPrefs() {
  std::lock_guard<std::mutex> lock(emoji_mutex);
  if (!emoji_dirty) return;
  if (SaveEmojiPrefs()) {
    emoji_dirty = false;
    emoji_last_write = std::chrono::steady_clock::now();
    emoji_last_write_set = true;
  }
}

bool IsPromotedForWord(const std::string& word, const std::string& emoji) {
  if (word.empty() || emoji.empty()) return false;
  std::lock_guard<std::mutex> lock(emoji_mutex);
  return emoji_pref::IsPromotedEmoji(emoji_prefs, word, emoji);
}

std::vector<std::string> Pinned(const std::string& code) {
  std::vector<std::string> texts;
  std::lock_guard<std::mutex> lock(mutex);
  const auto found = pins.find(code);
  if (found == pins.end()) return texts;
  for (const auto& pin : found->second) texts.push_back(pin.text);
  return texts;
}

bool IsPinned(const std::string& code, const std::string& text) {
  std::lock_guard<std::mutex> lock(mutex);
  const auto found = pins.find(code);
  return found != pins.end() && std::any_of(found->second.begin(), found->second.end(),
      [&](const Pin& pin) { return pin.text == text; });
}

int PinnedPlace(const std::string& code, const std::string& text) {
  std::lock_guard<std::mutex> lock(mutex);
  const auto found = pins.find(code);
  if (found == pins.end()) return -1;
  for (const auto& pin : found->second)
    if (pin.text == text) return pin.place;
  return -1;
}

int MenuPlace(Context* context, const std::string& text) {
  if (!context || context->composition().empty() || text.empty()) return 0;
  const auto& menu = context->composition().back().menu;
  for (size_t i = 0; menu && i < kScan; ++i) {
    const auto candidate = menu->GetCandidateAt(i);
    if (!candidate) break;
    if (candidate->text() == text) return static_cast<int>(i) + 1;
  }
  return 0;
}

namespace {
bool SetActive(Context* context, const std::string& text, int place, const std::string& schema) {
  const auto code = ActiveCode(context);
  if (!Valid(code, text)) return false;
  if (place >= 0 && MenuPlace(context, text) == 0) return false;
  if (!Change(code, text, place, schema)) return false;
  context->RefreshNonConfirmedComposition();
  return true;
}
}  // namespace

bool SetPinned(Context* context, const std::string& text, bool pinned, const std::string& schema) {
  return SetActive(context, text, pinned ? 0 : -1, schema);
}

bool SetPinnedAt(Context* context, const std::string& text, int place, const std::string& schema) {
  return place >= 1 && SetActive(context, text, place, schema);
}

bool PinCode(const std::string& code, const std::string& text, int place, const std::string& schema) {
  return place >= 0 && Change(NormalizeCode(code), text, place, schema);
}

bool UnpinCode(const std::string& code, const std::string& text) {
  return Change(NormalizeCode(code), text, -1);
}

std::vector<Entry> All() {
  std::vector<Entry> entries;
  std::lock_guard<std::mutex> lock(mutex);
  for (const auto& [code, list] : pins)
    for (const auto& pin : list) entries.push_back({code, pin.text, pin.place, pin.schema});
  return entries;
}

namespace detail {
std::vector<size_t> Arrange(const std::vector<std::string>& texts, const std::vector<Placed>& pins) {
  std::vector<size_t> at(pins.size(), texts.size());  // where each pin's text first appears
  std::set<std::string> pinned;
  for (size_t p = 0; p < pins.size(); ++p) {
    if (!pinned.insert(pins[p].text).second) continue;  // a text pinned twice: the first pin counts
    const auto found = std::find(texts.begin(), texts.end(), pins[p].text);
    if (found != texts.end()) at[p] = found - texts.begin();
  }
  std::vector<size_t> order;
  for (size_t p = 0; p < pins.size(); ++p)
    if (at[p] < texts.size() && pins[p].place == 0) order.push_back(at[p]);
  for (size_t i = 0; i < texts.size(); ++i)
    if (!pinned.count(texts[i])) order.push_back(i);
  std::vector<size_t> fixed;
  for (size_t p = 0; p < pins.size(); ++p)
    if (at[p] < texts.size() && pins[p].place > 0) fixed.push_back(p);
  // Lowest place first; two pins at one place (a file written before Change replaced such a pin): the later pin
  // keeps it, as it would replace the earlier one now, and the earlier one goes right after.
  std::stable_sort(fixed.begin(), fixed.end(), [&](size_t a, size_t b) {
    return pins[a].place != pins[b].place ? pins[a].place < pins[b].place : a > b;
  });
  size_t next = 0;
  for (const auto p : fixed) {
    const auto slot = std::min(std::max(static_cast<size_t>(pins[p].place - 1), next), order.size());
    order.insert(order.begin() + slot, at[p]);
    next = slot + 1;
  }
  return order;
}
}  // namespace detail
}  // namespace cyime::pins
