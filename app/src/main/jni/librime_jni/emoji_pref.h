#pragma once
// 本地个人偏好（「这个词你总选哪个 emoji」）：word → 各候选 emoji 的 {count, last_time}。
// 只重排候选表里已经有的表情，绝不把词表外的表情插进来，也不碰任何设置项。
// 纯 C++17、不依赖 librime，方便独立测试（test/emoji_limit_test.cc）。
// 存储格式（cyime_emoji_prefs.txt，UTF-8，一行一条）：
//   # CyIME emoji word preference 1: word<TAB>emoji<TAB>count<TAB>time
//   word<TAB>emoji<TAB>count<TAB>time
// 解析不了的行原样留在 unreadable 里，写盘时照抄回去，不丢未知行。
// 规则：count 最大者优先；并列时 last_time 新者优先；再并列保持原有先后。最多 8000 个词
// （超出时淘汰最后选中时间最旧的词；并列淘汰字典序靠前的），每词最多 8 个不同表情
// （超出时淘汰次数最少、其次最久未选中的那条）。
#include <algorithm>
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
inline constexpr char kHeader[] =
    "# CyIME emoji word preference 1: word<TAB>emoji<TAB>count<TAB>time";

struct Record {
  std::string emoji;
  long long count = 0;
  long long last_time = 0;
};

struct Data {
  std::map<std::string, std::vector<Record>> words;
  std::vector<std::string> unreadable;
};

inline bool ValidWord(const std::string& word) {
  return !word.empty() && word.size() <= kMaxWordBytes &&
         word.find_first_of("\t\r\n") == std::string::npos;
}

inline bool ValidEmoji(const std::string& emoji) {
  return !emoji.empty() && emoji.find_first_of("\t\r\n") == std::string::npos;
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

inline long long WordLastTime(const std::vector<Record>& records) {
  long long latest = 0;
  for (const auto& record : records) latest = std::max(latest, record.last_time);
  return latest;
}

inline void EvictOldestWord(Data& data) {
  if (data.words.empty()) return;
  auto oldest = data.words.begin();
  long long oldest_time = WordLastTime(oldest->second);
  for (auto it = std::next(data.words.begin()); it != data.words.end(); ++it) {
    const long long time = WordLastTime(it->second);
    if (time < oldest_time || (time == oldest_time && it->first < oldest->first)) {
      oldest = it;
      oldest_time = time;
    }
  }
  data.words.erase(oldest);
}

inline void ParseLine(const std::string& raw, Data* data) {
  std::string line = raw;
  if (!line.empty() && line.back() == '\r') line.pop_back();
  if (line.empty() || line == kHeader) return;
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
  if (fields.size() != 4) return unreadable();
  const std::string& word = fields[0];
  const std::string& emoji = fields[1];
  long long count = 0;
  long long time = 0;
  if (!ValidWord(word) || !ValidEmoji(emoji) ||
      !ParseNonNegative(fields[2], true, &count) || !ParseNonNegative(fields[3], false, &time)) {
    return unreadable();
  }
  auto found = data->words.find(word);
  if (found == data->words.end()) {
    if (data->words.size() >= kMaxWords) return unreadable();
    found = data->words.emplace(word, std::vector<Record>{}).first;
  }
  auto& list = found->second;
  const auto existing = std::find_if(list.begin(), list.end(),
                                     [&](const Record& record) { return record.emoji == emoji; });
  if (existing != list.end()) {
    // 同一 (word, emoji) 重复：取较大的次数与较新的时间。
    existing->count = std::max(existing->count, count);
    existing->last_time = std::max(existing->last_time, time);
    return;
  }
  if (list.size() >= kMaxEmojisPerWord) return unreadable();
  list.push_back({emoji, count, time});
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
  for (const auto& [word, records] : data.words) {
    for (const auto& record : records) {
      out += word;
      out += '\t';
      out += record.emoji;
      out += '\t';
      out += std::to_string(record.count);
      out += '\t';
      out += std::to_string(record.last_time);
      out += '\n';
    }
  }
  return out;
}

// 记一次用户点选：同词同表情次数 +1 并更新最后选中时间。
inline bool Learn(Data& data, const std::string& word, const std::string& emoji, long long time) {
  if (!ValidWord(word) || !ValidEmoji(emoji) || time < 0) return false;
  auto found = data.words.find(word);
  if (found == data.words.end()) {
    if (data.words.size() >= kMaxWords) detail::EvictOldestWord(data);
    found = data.words.emplace(word, std::vector<Record>{}).first;
  }
  auto& list = found->second;
  const auto existing = std::find_if(list.begin(), list.end(),
                                     [&](const Record& record) { return record.emoji == emoji; });
  if (existing != list.end()) {
    ++existing->count;
    existing->last_time = std::max(existing->last_time, time);
    return true;
  }
  if (list.size() >= kMaxEmojisPerWord) {
    auto victim = list.begin();
    for (auto it = std::next(list.begin()); it != list.end(); ++it) {
      if (it->count < victim->count ||
          (it->count == victim->count && it->last_time < victim->last_time)) {
        victim = it;
      }
    }
    list.erase(victim);
  }
  list.push_back({emoji, 1, time});
  return true;
}

// 该词当前最偏好的那条记录；没有就是 nullptr。并列保持记录原有先后。
inline const Record* PreferredRecord(const Data& data, const std::string& word) {
  const auto found = data.words.find(word);
  if (found == data.words.end()) return nullptr;
  const Record* best = nullptr;
  for (const auto& record : found->second) {
    if (!best || record.count > best->count ||
        (record.count == best->count && record.last_time > best->last_time)) {
      best = &record;
    }
  }
  return best;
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
