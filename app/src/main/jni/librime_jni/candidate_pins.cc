#include "candidate_pins.h"
#include "emoji_expanded.h"
#include "emoji_limit.h"
#include "emoji_pref.h"
#include "sentence_block.h"
#include "typed_english.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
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
#include <pinyin_syllable_selection.h>
#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/composition.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/gear/translator_commons.h>
#include <rime/menu.h>
#include <rime/registry.h>
#include <rime/schema.h>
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

// 扩充候选表情映射表（emoji_expanded.h）：Initialize 时从 <user_dir>/opencc/cyime_emoji_expanded.txt 整表读入，
// 读写用同一把锁，重新 Initialize 时整体替换。文件不存在时表为空。
std::mutex emoji_expanded_mutex;
std::unordered_map<std::string, std::vector<std::string>> emoji_expanded_table;

// 偏好记录闸门（与运行时选项同步）：子开关 _cyime_emoji_expanded_off 或主开关 emoji 任一关闭时，
// 停止记录新的偏好统计与写盘（含普通词分母），已存数据不动；两者相互独立，避免一个 setOption 覆盖另一个。
std::atomic<bool> g_emoji_expanded_pref{true};
std::atomic<bool> g_emoji_master_on{true};

std::vector<std::string> ExpandedEmojisFor(const std::string& word) {
  std::lock_guard<std::mutex> lock(emoji_expanded_mutex);
  const auto found = emoji_expanded_table.find(word);
  if (found == emoji_expanded_table.end()) return {};
  return found->second;
}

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

// 候选表情接管方式：由 PinFilter 按当前方案的 emoji/opencc_config 与运行时开关决定。
enum class EmojiHandling {
  kLegacy,    // 非中文方案，或中文 emoji.json 但扩充关闭（或主开关关）：原生表情按原版 legacy_emoji 规则摆放
  kExpanded,  // 中文 emoji.json 方案且主开关与扩充子开关均开：丢弃中文原生表情，按扩充映射表合成
};

// 候选里的附加条目（时间日期、希腊字母、表情）同类首栏最多一个、最早排第三（emoji_limit.h）：
// - 普通词保前两位；同类首项在前面不够两个普通词时先压着，够了按时间日期→希腊字母→表情依次放出；
// - 多余的时间日期与希腊字母包成 cyime_*_extra 延后到前 4 个普通词之后并仅在展开页显示；
// - 中文 simplifier 的表情分两种模式：
//   扩充开启（默认）：OpenCC simplifier 仍读上游 cyime_emoji.txt，但它吐出的原生表情全部丢弃；
//     每当发出一个未被固定的普通词且命中扩充表时，按表内顺序合成表情组，先按本地偏好重排，
//     再交给扩充版 ExtraPlacement：第 1 个凑顶条主位置，第 2–4 个和进不了顶条的放展开页，
//     只有前 2 个有表情的词组能给展开页补项，更后的词组若顶条已占就整组丢弃；第 5 个起丢弃；
//   扩充关闭及非中文 simplifier（英文、日文等）：原生表情不重排、不登记归属，直接按 legacy_emoji 的原版
//     规则逐条放行（同词只留首个、落选的首表情都能进展开页，不限组数）；
// - 用户固定的候选（`pinned`）按普通词原样放过，固定的表情也算那一个。
class ExtraLimitTranslation : public Translation {
 public:
  ExtraLimitTranslation(an<Translation> source, std::set<std::string> pinned, bool pinned_emoji,
                        EmojiHandling emoji_handling = EmojiHandling::kExpanded)
      : source_(std::move(source)), pinned_(std::move(pinned)), emoji_handling_(emoji_handling),
        placement_(pinned_emoji, emoji_handling == EmojiHandling::kLegacy) {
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

  // 扩充模式：普通词命中扩充映射表时，按表内顺序合成该词的表情组（先按本地偏好重排），
  // 入本地队列等 Advance 按原有流水线放置。表情候选与所属普通词都登记指针归属，供上屏统计使用。
  void QueueEmojiGroup(const an<Candidate>& word_candidate) {
    const std::string word = word_candidate->text();
    auto emojis = ExpandedEmojisFor(word);
    if (emojis.empty()) return;
    RememberEmojiOwner(word_candidate, word, false);
    ReorderEmojiCandidates(word, emojis);
    for (const auto& emoji : emojis) {
      // 与 simplifier.cc 一致用 ShadowCandidate 包住原词：type 为 simplified、text 为表情，
      // 区间与质量分继承原词，preedit() 回退原词预编辑，上屏正文取 text() 即表情本身。
      emoji_buffer_.push_back(PendingCandidate{
          New<ShadowCandidate>(word_candidate, "simplified", emoji, std::string(), false), word});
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
      if (kind == emoji_limit::ExtraKind::kEmoji && emoji_handling_ == EmojiHandling::kExpanded) {
        // 扩充模式：中文 simplifier 现在读上游 cyime_emoji.txt，这些原生产出的表情全部丢弃，
        // 改由普通词发射时按扩充映射表合成。已从 source_ 取出，推进 source_->Next() 且保持 source_at_current_ 为 false。
        source_->Next();
        continue;
      }
      switch (placement_.Offer(kind)) {
        case emoji_limit::ExtraPlacement::Action::kShow:
          if (kind == emoji_limit::ExtraKind::kNormal && !emoji_limit::IsEmoji(candidate->text())) {
            if (emoji_handling_ == EmojiHandling::kExpanded) QueueEmojiGroup(candidate);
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
  EmojiHandling emoji_handling_;
  emoji_limit::ExtraPlacement placement_;
  an<Candidate> held_datetime_;
  an<Candidate> held_greek_;
  an<Candidate> held_emoji_;
  std::string held_emoji_owner_;
  std::deque<PendingCandidate> deferred_overflow_;
  std::deque<PendingCandidate> emoji_buffer_;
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

// ---- Typed English picks and demoted words (typed_english.h) ----
// cyime_typed_english.txt (append-only lowercase picks, compacted when it grows past 2x the limit) and
// cyime_en_demoted.txt are read through size+mtime caches: the app rewrites them (EnglishWordMemory.kt) without
// restarting the engine, so a changed file must be read again on the next key.
struct TypedFileStamp {
  std::filesystem::file_time_type time{};
  std::uintmax_t size = 0;
  bool exists = false;
};

void ReadTypedStamp(const std::filesystem::path& path, TypedFileStamp* stamp) {
  *stamp = {};
  if (path.empty()) return;
  std::error_code error;
  const auto time = std::filesystem::last_write_time(path, error);
  if (error) return;
  const auto size = std::filesystem::file_size(path, error);
  stamp->time = time;
  stamp->size = error ? 0 : size;
  stamp->exists = true;
}

bool SameTypedStamp(const TypedFileStamp& a, const TypedFileStamp& b) {
  return a.exists == b.exists && a.time == b.time && a.size == b.size;
}

bool WriteTypedWords(const std::filesystem::path& path, const std::vector<std::string>& words) {
  if (path.empty()) return false;
  auto pending = path;
  pending += ".tmp";
  {
    std::ofstream out(pending, std::ios::binary | std::ios::trunc);
    if (!out) return false;
    for (const auto& word : words) out << word << '\n';
    out.flush();
    if (!out) return false;
  }
  std::error_code error;
  std::filesystem::rename(pending, path, error);
  if (error) {
    std::error_code ignored;
    std::filesystem::remove(path, ignored);
    error.clear();
    std::filesystem::rename(pending, path, error);
  }
  return !error;
}

std::mutex typed_mutex;
std::filesystem::path typed_counts_path;
std::filesystem::path typed_demoted_path;
std::map<std::string, int> typed_counts;
TypedFileStamp typed_counts_stamp;
bool typed_counts_loaded = false;
std::size_t typed_counts_lines = 0;
std::set<std::string> typed_demoted;
TypedFileStamp typed_demoted_stamp;
bool typed_demoted_loaded = false;

void LoadTypedCounts(const TypedFileStamp& stamp) {
  typed_counts.clear();
  typed_counts_lines = 0;
  typed_counts_stamp = stamp;
  typed_counts_loaded = true;
  if (!stamp.exists) return;
  std::ifstream in(typed_counts_path, std::ios::binary);
  if (!in) return;
  std::deque<std::string> recent;
  bool overflow = false;
  std::string line;
  while (std::getline(in, line)) {
    const auto word = typed_english::CountedWord(line);
    if (word.empty()) continue;
    if (recent.size() >= typed_english::kCompactAtCountLines) {
      recent.pop_front();
      overflow = true;
    }
    recent.push_back(word);
  }
  if (overflow) {
    while (recent.size() > typed_english::kMaxCountLines) recent.pop_front();
    const std::vector<std::string> kept(recent.begin(), recent.end());
    if (WriteTypedWords(typed_counts_path, kept)) {
      TypedFileStamp updated;
      ReadTypedStamp(typed_counts_path, &updated);
      typed_counts_stamp = updated;
    }
  }
  typed_counts_lines = recent.size();
  const std::vector<std::string> words(recent.begin(), recent.end());
  typed_counts = typed_english::CountWords(words);
}

void RefreshTypedCounts() {
  if (typed_counts_path.empty()) return;
  TypedFileStamp stamp;
  ReadTypedStamp(typed_counts_path, &stamp);
  if (typed_counts_loaded && SameTypedStamp(stamp, typed_counts_stamp)) return;
  LoadTypedCounts(stamp);
}

void AppendTypedCount(const std::string& word) {
  if (typed_counts_lines >= typed_english::kCompactAtCountLines) {
    std::deque<std::string> recent;
    std::ifstream in(typed_counts_path, std::ios::binary);
    std::string line;
    while (std::getline(in, line)) {
      const auto old = typed_english::CountedWord(line);
      if (old.empty()) continue;
      if (recent.size() >= typed_english::kCompactAtCountLines) recent.pop_front();
      recent.push_back(old);
    }
    while (recent.size() >= typed_english::kMaxCountLines) recent.pop_front();
    recent.push_back(word);
    const std::vector<std::string> kept(recent.begin(), recent.end());
    if (!WriteTypedWords(typed_counts_path, kept)) return;
    typed_counts = typed_english::CountWords(kept);
    typed_counts_lines = kept.size();
    TypedFileStamp stamp;
    ReadTypedStamp(typed_counts_path, &stamp);
    typed_counts_stamp = stamp;
    typed_counts_loaded = true;
    return;
  }
  std::ofstream out(typed_counts_path, std::ios::binary | std::ios::app);
  if (!out) return;
  out << word << '\n';
  out.flush();
  if (!out) return;
  ++typed_counts[word];
  ++typed_counts_lines;
  TypedFileStamp stamp;
  ReadTypedStamp(typed_counts_path, &stamp);
  typed_counts_stamp = stamp;
  typed_counts_loaded = true;
}

int TypedPickCount(const std::string& lower_word) {
  std::lock_guard<std::mutex> lock(typed_mutex);
  if (typed_counts_path.empty()) return 0;
  RefreshTypedCounts();
  const auto found = typed_counts.find(lower_word);
  return found == typed_counts.end() ? 0 : found->second;
}

void RecordTypedPick(const std::string& lower_word) {
  std::lock_guard<std::mutex> lock(typed_mutex);
  if (typed_counts_path.empty() || !typed_english::IsAsciiLetters(lower_word)) return;
  RefreshTypedCounts();
  AppendTypedCount(lower_word);
}

void LoadTypedDemoted(const TypedFileStamp& stamp) {
  typed_demoted.clear();
  typed_demoted_stamp = stamp;
  typed_demoted_loaded = true;
  if (!stamp.exists) return;
  std::ifstream in(typed_demoted_path, std::ios::binary);
  if (!in) return;
  std::string line;
  while (std::getline(in, line)) {
    const auto word = typed_english::CountedWord(line);
    if (!word.empty()) typed_demoted.insert(word);
  }
}

void RefreshTypedDemoted() {
  if (typed_demoted_path.empty()) return;
  TypedFileStamp stamp;
  ReadTypedStamp(typed_demoted_path, &stamp);
  if (typed_demoted_loaded && SameTypedStamp(stamp, typed_demoted_stamp)) return;
  LoadTypedDemoted(stamp);
}

bool IsTypedDemoted(const std::string& lower_word) {
  std::lock_guard<std::mutex> lock(typed_mutex);
  if (typed_demoted_path.empty()) return false;
  RefreshTypedDemoted();
  return typed_demoted.count(lower_word) != 0;
}

void OpenTypedEnglish(const std::string& user_dir) {
  std::lock_guard<std::mutex> lock(typed_mutex);
  typed_counts.clear();
  typed_counts_loaded = false;
  typed_counts_stamp = {};
  typed_counts_lines = 0;
  typed_demoted.clear();
  typed_demoted_loaded = false;
  typed_demoted_stamp = {};
  if (user_dir.empty()) {
    typed_counts_path.clear();
    typed_demoted_path.clear();
    return;
  }
  const auto dir = std::filesystem::u8path(user_dir);
  typed_counts_path = dir / typed_english::kCountFileName;
  typed_demoted_path = dir / typed_english::kDemotedFileName;
}

constexpr char kTypedEnglishLearnerProperty[] = "cyime_typed_english_learn";

// One commit notifier per context (a session property, never cleared by Context::Clear), unincognito only.
// It does not capture the filter, so the lambda cannot outlive anything it points at.
void EnsureTypedEnglishLearner(Context* context) {
  if (!context || !context->get_property(kTypedEnglishLearnerProperty).empty()) return;
  context->set_property(kTypedEnglishLearnerProperty, "1");
  context->commit_notifier().connect([](Context* ctx) {
    if (!ctx || ctx->get_option("_cyime_incognito")) return;
    const std::string input = ctx->input();
    const std::string committed = ctx->GetCommitText();
    if (!typed_english::CountableCommit(input, committed)) return;
    RecordTypedPick(typed_english::CountKey(committed));
  });
}

bool IsSyntheticEnglish(const an<Candidate>& candidate) {
  if (!candidate) return false;
  bool synthetic = false;
  for (const auto& item : Candidate::GetGenuineCandidates(candidate)) {
    if (!item) continue;
    if (item->type() != "cyime_en") return false;
    synthetic = true;
  }
  return synthetic;
}

// Unified final placement for a typed English word that has enough select evidence. The menu stream is already
// past the schema filters (candidate policy, mixed order, Lua memory, simplifier, uniquifier); this wrapper moves
// the one matching candidate to the front and passes everything else in order. It reads at most kScanLimit
// candidates ahead and then continues lazily, so the rest of the menu is never drained for one word.
class TypedEnglishTranslation : public Translation {
 public:
  TypedEnglishTranslation(an<Translation> source, const std::string& code, std::size_t start, std::size_t end)
      : source_(std::move(source)), code_(code), start_(start), end_(end) {
    std::vector<an<Candidate>> scanned;
    std::vector<typed_english::Variant> matches;
    while (scanned.size() < typed_english::kScanLimit && !source_->exhausted()) {
      auto candidate = source_->Peek();
      if (!candidate) {
        source_->Next();
        continue;
      }
      const std::size_t index = scanned.size();
      scanned.push_back(candidate);
      if (candidate->start() == start_ && candidate->end() == end_ &&
          typed_english::Matches(code_, candidate->text(), true)) {
        matches.push_back({candidate->text(), IsSyntheticEnglish(candidate), index});
      }
      if (scanned.size() < typed_english::kScanLimit) {
        source_->Next();
      } else {
        // Leave source_ positioned on the last scanned candidate until the buffered head has been yielded, so the
        // inner UniquifiedTranslation sees the menu's earlier candidates before it dedups the first tail one.
        pending_advance_ = true;
      }
    }
    const auto lead = typed_english::ChooseLead(code_, matches);
    const auto order = typed_english::OrderWithLead(scanned.size(), lead);
    std::vector<std::string> texts;
    texts.reserve(order.size());
    for (const auto index : order) texts.push_back(scanned[index]->text());
    // Draining the head ahead of Menu::Prepare keeps the inner uniquifier from seeing earlier candidates, so equal
    // texts in this window are merged here exactly as it would have done; duplicate text is never shown twice.
    for (const auto& group : typed_english::GroupByText(texts)) {
      auto candidate = scanned[order[group.first]];
      if (!group.extra.empty()) {
        auto merged = New<UniquifiedCandidate>(candidate, "uniquified");
        for (const auto position : group.extra) merged->Append(scanned[order[position]]);
        candidate = merged;
      }
      buffered_.push_back(candidate);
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
  void Advance() {
    current_.reset();
    if (position_ < buffered_.size()) {
      current_ = buffered_[position_++];
      return;
    }
    if (pending_advance_) {
      pending_advance_ = false;
      if (!source_->exhausted()) source_->Next();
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
  std::string code_;
  std::size_t start_ = 0;
  std::size_t end_ = 0;
  CandidateList buffered_;
  std::size_t position_ = 0;
  bool pending_advance_ = false;
  an<Candidate> current_;
  bool source_at_current_ = false;
};

// 当前方案对候选表情的接管方式：只有 emoji/opencc_config 为中文专属的 emoji.json 且扩充开启才走扩充合成。
// 非中文方案（如英文 cyime_emoji_en.json）原生表情仍走原版位置规则；主开关 emoji 关时 simplifier 不出表情，
// 子开关 _cyime_emoji_expanded_off 开时走上游 cyime_emoji.txt，二者都走 kLegacy 原版逐条透传路径。
// 没有 engine（回放/单测）时保持默认的扩充行为。
EmojiHandling ResolveEmojiHandling(Engine* engine) {
  if (!engine) return EmojiHandling::kExpanded;
  Context* context = engine->context();
  if (!context) return EmojiHandling::kExpanded;
  Schema* schema = engine->schema();
  std::string opencc;
  const bool chinese = schema && schema->config() &&
      schema->config()->GetString("emoji/opencc_config", &opencc) && opencc == "emoji.json";
  if (!chinese) return EmojiHandling::kLegacy;
  if (!context->get_option("emoji") || context->get_option("_cyime_emoji_expanded_off"))
    return EmojiHandling::kLegacy;
  return EmojiHandling::kExpanded;
}

// Appended by the engine after every schema's own filters (engine.cc): the emoji limit for every menu, blocked
// sentences moved down, the typed-English promotion when its evidence is enough, then the pins of the code when it
// has any (a pin still wins over an automatic promotion).
class PinFilter : public Filter {
 public:
  explicit PinFilter(const Ticket& ticket) : Filter(ticket) {}
  // The engine applies a filter right after asking whether it applies to the segment.
  bool AppliesToSegment(Segment* segment) override {
    pinned_.clear();
    blocked_.clear();
    input_.clear();
    code_.clear();
    span_code_.clear();
    span_start_ = 0;
    span_end_ = 0;
    if (!engine_ || !segment || !engine_->context()) return false;
    EnsureTypedEnglishLearner(engine_->context());
    const auto& input = engine_->context()->composition().input();
    if (segment->end > segment->start && segment->end <= input.size()) {
      span_start_ = segment->start;
      span_end_ = segment->end;
      typed_english::TypedCode(input, span_start_, span_end_, &span_code_);
      const auto code = NormalizeCode(input.substr(segment->start, segment->end - segment->start));
      pinned_ = PinsOf(code);
      blocked_ = block_file.For(code);
      if (!blocked_.empty()) { input_ = input; code_ = code; }
    }
    return true;
  }
  an<Translation> Apply(an<Translation> translation, CandidateList*) override {
    if (Context* context = engine_ ? engine_->context() : nullptr) {
      // 与 JNI setOption 同步的兜底：方案选项可能先于 setOption 存在或经其它途径变更。
      g_emoji_expanded_pref.store(!context->get_option("_cyime_emoji_expanded_off"));
      g_emoji_master_on.store(context->get_option("emoji"));
    }
    if (!translation) return translation;
    const EmojiHandling emoji_handling = ResolveEmojiHandling(engine_);
    std::set<std::string> texts;
    bool pinned_emoji = false;
    for (const auto& pin : pinned_) {
      texts.insert(pin.text);
      pinned_emoji = pinned_emoji || emoji_limit::IsEmoji(pin.text);
    }
    translation = New<ExtraLimitTranslation>(translation, texts, pinned_emoji, emoji_handling);
    // 强偏好表情升到第 1 位只在中文 simplifier 扩充开启时启用；有手动固定时由外层 PinTranslation 的 Arrange
    // 把固定的候选项排在前面。
    if (emoji_handling == EmojiHandling::kExpanded)
      translation = New<PromotedEmojiTranslation>(translation, texts);
    if (!blocked_.empty()) translation = New<SentenceBlockTranslation>(translation, input_, code_, blocked_);
    if (engine_ && engine_->context() && !span_code_.empty()) {
      auto* context = engine_->context();
      int configured = typed_english::kLeadPicks;
      if (auto* schema = engine_->schema(); schema && schema->config())
        schema->config()->GetInt(typed_english::kLeadPicksConfig, &configured);
      const int threshold = typed_english::LeadThreshold(configured);
      const std::string lower_code = typed_english::Lower(span_code_);
      const int picks = TypedPickCount(lower_code);
      const bool blocked = !context->get_property("cyime_aux").empty() ||
          ::cyime::pinyin_selection::HasActiveSelection(*context, engine_->schema());
      const bool demoted = picks >= threshold && IsTypedDemoted(lower_code);
      if (typed_english::AllowedToLead(picks, threshold, demoted, blocked))
        translation = New<TypedEnglishTranslation>(translation, span_code_, span_start_, span_end_);
    }
    if (pinned_.empty()) return translation;
    return New<PinTranslation>(translation, pinned_);
  }

 private:
  std::vector<detail::Placed> pinned_;
  std::set<std::string> blocked_;
  std::string input_;
  std::string code_;
  std::string span_code_;
  std::size_t span_start_ = 0;
  std::size_t span_end_ = 0;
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
  {
    // 扩充映射表由构建产物随 opencc 资源装到用户目录，文件不存在时表为空（扩充模式不新增表情）。
    const auto expanded_file =
        std::filesystem::u8path(user_dir) / "opencc" / "cyime_emoji_expanded.txt";
    std::ifstream in(expanded_file, std::ios::binary);
    std::unordered_map<std::string, std::vector<std::string>> loaded;
    if (in) {
      const std::string content((std::istreambuf_iterator<char>(in)),
                                std::istreambuf_iterator<char>());
      loaded = emoji_expanded::Parse(content);
    }
    std::lock_guard<std::mutex> lock(emoji_expanded_mutex);
    emoji_expanded_table = std::move(loaded);
  }
  block_file.Open(user_dir);
  OpenTypedEnglish(user_dir);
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
  if (!g_emoji_expanded_pref.load(std::memory_order_relaxed) ||
      !g_emoji_master_on.load(std::memory_order_relaxed)) return false;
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

void SetEmojiPrefsEnabled(bool enabled) {
  g_emoji_expanded_pref.store(enabled, std::memory_order_relaxed);
}

void SetEmojiMasterOn(bool enabled) {
  g_emoji_master_on.store(enabled, std::memory_order_relaxed);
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
