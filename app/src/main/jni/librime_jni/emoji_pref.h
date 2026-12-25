#pragma once
// 本地个人偏好（「这个词你总选哪个 emoji」）：按词记总上屏次数、最近活跃时间、各表情次数与是否处于首位晋升状态。
// 只重排候选表里已经有的表情，绝不把词表外的表情插进来，也不碰任何设置项。
// 纯 C++17、不依赖 librime，方便独立测试（test/emoji_limit_test.cc）。
// 存储格式（cyime_emoji_prefs.txt，UTF-8，一行一条）：
//   # CyIME emoji word preference 2: word<TAB>emoji<TAB>count<TAB>total<TAB>time<TAB>promoted
//   word<TAB>emoji<TAB>count<TAB>total<TAB>time<TAB>promoted   （表情记录；同词 total/promoted 相同）
//   word<TAB><TAB>0<TAB>total<TAB>last_active<TAB>promoted     （只有普通词上屏、还没有表情记录时的汇总行）
// 解析不了的行原样留在 unreadable 里，写盘时照抄回去，不丢未知行。旧版 v1 四列行也能读入，total 累加各行 count 兜底。
// 规则：count 最大者优先；并列时 last_time 新者优先；再并列保持原有先后。最多 8000 个词
// （超出时淘汰 last_active 最旧的词；并列淘汰字典序靠前的），每词最多 8 个不同表情
// （超出时淘汰次数最少、其次最久未选中的那条）。
// 首位晋升：未晋升时首选表情 count >= 5 且占该词总上屏次数 70% 以上晋升；已晋升后跌到 40% 以下才退出。
// 每次 total 达到 100 时把 total 与各 count 一起整除 2，清零的记录删掉；晋升判定在衰减之后。
#include <algorithm>
#include <cctype>
#include <climits>
#include <cstddef>
#include <iterator>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace cyime::emoji_pref {

inline constexpr std::size_t kMaxWords = 8000;
inline constexpr std::size_t kMaxEmojisPerWord = 8;
inline constexpr std::size_t kMaxWordBytes = 64;
inline constexpr long long kCounterCap = LLONG_MAX / 4;

inline constexpr char kHeaderV1[] =
    "# CyIME emoji word preference 1: word<TAB>emoji<TAB>count<TAB>time";
inline constexpr char kHeaderV2[] =
    "# CyIME emoji word preference 2: word<TAB>emoji<TAB>count<TAB>total<TAB>time<TAB>promoted";
inline constexpr const char* kHeader = kHeaderV2;

struct Record {
  std::string emoji;
  long long count = 0;
  long long last_time = 0;
};

struct WordEntry {
  long long total = 0;
  long long last_active = 0;
  bool promoted = false;
  std::vector<Record> records;
};

struct Data {
  std::map<std::string, WordEntry> words;
  std::vector<std::string> unreadable;
};

inline bool HasWhitespace(const std::string& text) {
  for (const char c : text) {
    if (std::isspace(static_cast<unsigned char>(c))) return true;
  }
  return false;
}

inline bool ValidWord(const std::string& word) {
  return !word.empty() && word.size() <= kMaxWordBytes &&
         word.find_first_of("\t\r\n") == std::string::npos && !HasWhitespace(word);
}

inline bool ValidEmoji(const std::string& emoji) {
  return !emoji.empty() && emoji.find_first_of("\t\r\n") == std::string::npos && !HasWhitespace(emoji);
}

namespace detail {

inline bool ParseNonNegative(const std::string& text, bool positive, long long* out) {
  if (text.empty()) return false;
  long long value = 0;
  for (const char c : text) {
    if (c < '0' || c > '9') return false;
    const int digit = c - '0';
    if (value > (LLONG_MAX - digit) / 10) return false;
    value = value * 10 + digit;
  }
  if (positive && value < 1) return false;
  *out = value;
  return true;
}

inline long long SaturatingIncrement(long long value) {
  return value < kCounterCap ? value + 1 : value;
}

inline long long SaturatingAdd(long long a, long long b) {
  if (a >= kCounterCap || b >= kCounterCap - a) return kCounterCap;
  return a + b;
}

// 等价于 count * 100 >= total * percent，非负整数且不溢出。
inline bool AtLeastPercent(long long count, long long total, long long percent) {
  if (total <= 0 || count < 0) return false;
  const long long whole = total / 100;
  const long long rem = total % 100;
  const long long q = whole * percent + (rem * percent) / 100;
  const long long r = (rem * percent) % 100;
  const long long needed = q + (r > 0 ? 1 : 0);
  return count >= needed;
}

inline void EvictOldestWord(Data& data) {
  if (data.words.empty()) return;
  auto oldest = data.words.begin();
  for (auto it = std::next(data.words.begin()); it != data.words.end(); ++it) {
    if (it->second.last_active < oldest->second.last_active ||
        (it->second.last_active == oldest->second.last_active && it->first < oldest->first)) {
      oldest = it;
    }
  }
  data.words.erase(oldest);
}

inline bool HasRecord(const WordEntry& entry, const std::string& emoji) {
  return std::any_of(entry.records.begin(), entry.records.end(),
                     [&](const Record& record) { return record.emoji == emoji; });
}

inline void MergeRecord(WordEntry* entry, const std::string& emoji, long long count, long long time) {
  const auto existing = std::find_if(entry->records.begin(), entry->records.end(),
                                     [&](const Record& record) { return record.emoji == emoji; });
  if (existing != entry->records.end()) {
    existing->count = std::max(existing->count, count);
    existing->last_time = std::max(existing->last_time, time);
    return;
  }
  entry->records.push_back({emoji, count, time});
}

inline void ParseLine(const std::string& raw, Data* data) {
  std::string line = raw;
  if (!line.empty() && line.back() == '\r') line.pop_back();
  if (line.empty() || line == kHeaderV1 || line == kHeaderV2) return;
  const auto unreadable = [&] { data->unreadable.push_back(line); };
  if (line.front() == '#') return unreadable();

  std::vector<std::string> fields;
  std::size_t start = 0;
  while (true) {
    const auto tab = line.find('\t', start);
    if (tab == std::string::npos) {
      fields.push_back(line.substr(start));
      break;
    }
    fields.push_back(line.substr(start, tab - start));
    start = tab + 1;
  }
  if (fields.size() != 4 && fields.size() != 6) return unreadable();
  const std::string& word = fields[0];
  const std::string& emoji = fields[1];
  if (!ValidWord(word)) return unreadable();

  const bool v2 = fields.size() == 6;
  long long count = 0;
  long long total = 0;
  long long time = 0;
  bool promoted = false;
  if (!v2) {
    if (!ValidEmoji(emoji) || !ParseNonNegative(fields[2], true, &count) ||
        !ParseNonNegative(fields[3], false, &time)) {
      return unreadable();
    }
  } else {
    long long promoted_value = 0;
    if (!ParseNonNegative(fields[2], false, &count) ||
        !ParseNonNegative(fields[3], true, &total) ||
        !ParseNonNegative(fields[4], false, &time) ||
        !ParseNonNegative(fields[5], false, &promoted_value) || promoted_value > 1) {
      return unreadable();
    }
    promoted = promoted_value == 1;
    if (emoji.empty()) {
      if (count != 0) return unreadable();
    } else if (!ValidEmoji(emoji) || count == 0) {
      return unreadable();
    }
  }

  auto found = data->words.find(word);
  if (found == data->words.end() && data->words.size() >= kMaxWords) return unreadable();
  if (!emoji.empty()) {
    const bool has_record = found != data->words.end() && HasRecord(found->second, emoji);
    if (!has_record && found != data->words.end() &&
        found->second.records.size() >= kMaxEmojisPerWord) {
      return unreadable();
    }
  }
  if (found == data->words.end()) found = data->words.emplace(word, WordEntry{}).first;
  auto& entry = found->second;
  entry.last_active = std::max(entry.last_active, time);
  if (!v2) {
    // 旧版四列行：total 累加各行 count 作为分母兜底，promoted 初始为 false。
    entry.total = SaturatingAdd(entry.total, count);
    MergeRecord(&entry, emoji, count, time);
    return;
  }
  entry.total = std::max(entry.total, total);
  entry.promoted = entry.promoted || promoted;
  if (!emoji.empty()) MergeRecord(&entry, emoji, count, time);
}

}  // namespace detail

// 解析整份文件内容；空行与表头跳过，坏行原样进 unreadable。
inline Data Parse(const std::string& text) {
  Data data;
  std::size_t start = 0;
  while (start < text.size()) {
    const auto newline = text.find('\n', start);
    const auto end = newline == std::string::npos ? text.size() : newline;
    detail::ParseLine(text.substr(start, end - start), &data);
    if (newline == std::string::npos) break;
    start = newline + 1;
  }
  return data;
}

inline std::string Serialize(const Data& data) {
  std::string out = kHeader;
  out += '\n';
  for (const auto& line : data.unreadable) {
    out += line;
    out += '\n';
  }
  for (const auto& [word, entry] : data.words) {
    if (entry.records.empty()) {
      if (entry.total <= 0) continue;
      out += word;
      out += "\t\t0\t";
      out += std::to_string(entry.total);
      out += '\t';
      out += std::to_string(entry.last_active);
      out += '\t';
      out += entry.promoted ? '1' : '0';
      out += '\n';
      continue;
    }
    for (const auto& record : entry.records) {
      out += word;
      out += '\t';
      out += record.emoji;
      out += '\t';
      out += std::to_string(record.count);
      out += '\t';
      out += std::to_string(entry.total);
      out += '\t';
      out += std::to_string(record.last_time);
      out += '\t';
      out += entry.promoted ? '1' : '0';
      out += '\n';
    }
  }
  return out;
}

// 该词当前最偏好的那条记录；没有就是 nullptr。并列保持记录原有先后。
inline const Record* PreferredRecord(const Data& data, const std::string& word) {
  const auto found = data.words.find(word);
  if (found == data.words.end()) return nullptr;
  const Record* best = nullptr;
  for (const auto& record : found->second.records) {
    if (!best || record.count > best->count ||
        (record.count == best->count && record.last_time > best->last_time)) {
      best = &record;
    }
  }
  return best;
}

// 记一次上屏：普通词只加 total（不新建空表情记录），表情同时给对应记录 count +1。
inline bool ObserveCommit(Data& data, const std::string& word, const std::string& emoji_or_empty,
                          long long now) {
  if (!ValidWord(word) || now < 0 ||
      (!emoji_or_empty.empty() && !ValidEmoji(emoji_or_empty))) {
    return false;
  }
  auto found = data.words.find(word);
  if (found == data.words.end()) {
    if (data.words.size() >= kMaxWords) detail::EvictOldestWord(data);
    found = data.words.emplace(word, WordEntry{}).first;
  }
  auto& entry = found->second;
  entry.last_active = now;
  entry.total = detail::SaturatingIncrement(entry.total);
  if (!emoji_or_empty.empty()) {
    const auto existing = std::find_if(entry.records.begin(), entry.records.end(),
                                       [&](const Record& record) { return record.emoji == emoji_or_empty; });
    if (existing != entry.records.end()) {
      existing->count = detail::SaturatingIncrement(existing->count);
      existing->last_time = std::max(existing->last_time, now);
    } else {
      if (entry.records.size() >= kMaxEmojisPerWord) {
        auto victim = entry.records.begin();
        for (auto it = std::next(entry.records.begin()); it != entry.records.end(); ++it) {
          if (it->count < victim->count ||
              (it->count == victim->count && it->last_time < victim->last_time)) {
            victim = it;
          }
        }
        entry.records.erase(victim);
      }
      entry.records.push_back({emoji_or_empty, 1, now});
    }
  }
  if (entry.total >= 100) {
    entry.total /= 2;
    for (auto& record : entry.records) record.count /= 2;
    entry.records.erase(
        std::remove_if(entry.records.begin(), entry.records.end(),
                       [](const Record& record) { return record.count == 0; }),
        entry.records.end());
  }
  const Record* best = PreferredRecord(data, word);
  if (!entry.promoted) {
    if (best && best->count >= 5 && entry.total > 0 &&
        detail::AtLeastPercent(best->count, entry.total, 70)) {
      entry.promoted = true;
    }
  } else {
    if (!best || entry.total == 0 || !detail::AtLeastPercent(best->count, entry.total, 40)) {
      entry.promoted = false;
    }
  }
  return true;
}

// 偏好表情在 `emojis` 里的下标；词没有偏好或偏好表情不在列表里时返回 emojis.size()。
inline std::size_t PreferredEmojiIndex(const Data& data, const std::string& word,
                                       const std::vector<std::string>& emojis) {
  const Record* best = PreferredRecord(data, word);
  if (!best) return emojis.size();
  for (std::size_t i = 0; i < emojis.size(); ++i) {
    if (emojis[i] == best->emoji) return i;
  }
  return emojis.size();
}

// 仅当该词处于首位晋升状态，且当前偏好表情正好是 `emoji` 时为真。
inline bool IsPromotedEmoji(const Data& data, const std::string& word, const std::string& emoji) {
  const auto found = data.words.find(word);
  if (found == data.words.end() || !found->second.promoted) return false;
  const Record* best = PreferredRecord(data, word);
  return best != nullptr && best->emoji == emoji;
}

// 若 `word` 有偏好 emoji 且它在 `emojis` 里，把它移到第 1 位、其余保持相对顺序；否则原样返回。
inline std::vector<std::string> ReorderByPreference(const Data& data, const std::string& word,
                                                    const std::vector<std::string>& emojis) {
  std::vector<std::string> reordered = emojis;
  const auto index = PreferredEmojiIndex(data, word, emojis);
  if (index < reordered.size() && index != 0) {
    const auto preferred = reordered[index];
    reordered.erase(reordered.begin() + static_cast<std::ptrdiff_t>(index));
    reordered.insert(reordered.begin(), preferred);
  }
  return reordered;
}

}  // namespace cyime::emoji_pref
