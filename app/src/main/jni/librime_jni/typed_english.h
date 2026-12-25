#pragma once
// 原样英文统一排位与学习门槛（2026-12-25）：打 gboard/Gboard 想要词库里的 Gboard，不再靠各阶段各写一份
// 「原样英文放第一/第五」的规则，也不依赖 melt_eng 的词条学习（它 enable_user_dict: false，选多少次都不涨）：
// - 原样英文匹配：整段输入是纯字母，候选覆盖该整段、文本非空且纯字母，忽略大小写相等；
// - 有效选择记在自己的一份小账本 cyime_typed_english.txt（小写一行一个，见 candidate_pins.cc 的记账）：
//   提交文本纯字母、长度 2..40、与当时整串输入忽略大小写相等才记一次（整句/分段上屏不会误记）；
// - 次数达到门槛（默认 3 次，方案配置 translator/cyime_typed_english_lead_picks 覆盖）、未降权、不是显式辅助码
//   或左栏已选读音时，才把原样英文提到普通候选最前；未达门槛原样放行，保留中文常用候选与现有默认优先；
// - 多个大小写变体都在时：优先与本次输入大小写完全一致者，其次非 cyime_en 合成候选，再其次流中最先出现的。
// 这里只有规则，不依赖 librime 类型，便于单独用 g++ 测试（test/typed_english_test.cc）。
#include <cstddef>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace cyime::typed_english {

// Effective picks needed before an exact English candidate may be moved to the front (default 3).
constexpr int kLeadPicks = 3;
// Schema config key: translator/cyime_typed_english_lead_picks (a value <= 0 falls back to kLeadPicks).
constexpr char kLeadPicksConfig[] = "translator/cyime_typed_english_lead_picks";
// Both files live in the Rime user directory.
constexpr char kCountFileName[] = "cyime_typed_english.txt";
constexpr char kDemotedFileName[] = "cyime_en_demoted.txt";
// The count ledger keeps the newest kMaxCountLines lines after compaction; it compacts past 2x that.
constexpr std::size_t kMaxCountLines = 20000;
constexpr std::size_t kCompactAtCountLines = kMaxCountLines * 2;
// Only a whole-string pure-letter commit of 2..40 letters counts as one pick of that English word.
constexpr std::size_t kCommitMinLength = 2;
constexpr std::size_t kCommitMaxLength = 40;
// Bounded lookahead for finding the candidate to lead; the rest of the stream is passed through lazily.
constexpr std::size_t kScanLimit = 64;
constexpr std::size_t kNoLead = static_cast<std::size_t>(-1);

inline bool IsAsciiLetter(char ch) {
  return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
}

inline bool IsAsciiLetters(const std::string& text) {
  if (text.empty()) return false;
  for (const char ch : text)
    if (!IsAsciiLetter(ch)) return false;
  return true;
}

inline std::string Lower(const std::string& text) {
  std::string lower;
  lower.reserve(text.size());
  for (const char ch : text) {
    if (ch >= 'A' && ch <= 'Z') lower.push_back(static_cast<char>(ch - 'A' + 'a'));
    else lower.push_back(ch);
  }
  return lower;
}

// ASCII whitespace trimmed from both ends (`\r` of CRLF files included).
inline std::string Trim(const std::string& text) {
  auto space = [](char ch) { return ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n'; };
  std::size_t begin = 0, end = text.size();
  while (begin < end && space(text[begin])) ++begin;
  while (end > begin && space(text[end - 1])) --end;
  return text.substr(begin, end - begin);
}

// The typed code of a segment: a nonempty pure-letter slice of the composition input.
inline bool TypedCode(const std::string& input, std::size_t start, std::size_t end, std::string* code) {
  if (!code || start >= end || end > input.size()) return false;
  std::string slice = input.substr(start, end - start);
  if (!IsAsciiLetters(slice)) return false;
  *code = std::move(slice);
  return true;
}

// A candidate is the typed English word itself: it covers the whole segment and spells the same letters in any case.
inline bool Matches(const std::string& code, const std::string& text, bool covers_span) {
  return covers_span && IsAsciiLetters(code) && IsAsciiLetters(text) && Lower(code) == Lower(text);
}

// One whole-string pure-letter commit that spells the typed input counts as one effective pick.
inline bool CountableCommit(const std::string& input, const std::string& commit) {
  if (input.size() < kCommitMinLength || input.size() > kCommitMaxLength) return false;
  if (!IsAsciiLetters(input) || !IsAsciiLetters(commit)) return false;
  return Lower(input) == Lower(commit);
}

inline std::string CountKey(const std::string& commit) {
  return Lower(commit);
}

// A validated lowercase word from a count-ledger line; empty when the line is not a plain word.
inline std::string CountedWord(const std::string& line) {
  const std::string word = Trim(line);
  if (!IsAsciiLetters(word)) return {};
  return Lower(word);
}

inline std::map<std::string, int> CountWords(const std::vector<std::string>& lines) {
  std::map<std::string, int> counts;
  for (const auto& line : lines) {
    const auto word = CountedWord(line);
    if (!word.empty()) ++counts[word];
  }
  return counts;
}

// The newest `limit` words of a ledger (compaction keeps the latest lines).
inline std::vector<std::string> KeepNewest(const std::vector<std::string>& words, std::size_t limit) {
  if (words.size() <= limit) return words;
  return std::vector<std::string>(words.end() - static_cast<std::ptrdiff_t>(limit), words.end());
}

// A configured threshold of 0 or less is the default.
inline int LeadThreshold(int configured) {
  return configured > 0 ? configured : kLeadPicks;
}

// Evidence may raise an exact English candidate only when it reached the threshold and nothing forbids English here
// (not demoted, no explicit auxiliary code, no reading chosen on the left rail).
inline bool AllowedToLead(int picks, int threshold, bool demoted, bool blocked_by_context) {
  return !blocked_by_context && !demoted && picks >= LeadThreshold(threshold);
}

// A candidate matching the typed code, as the stream provides it.
struct Variant {
  std::string text;
  bool synthetic = false;  // wrapped by Lua as Candidate("cyime_en", ...), not a dictionary/user candidate
  std::size_t index = 0;   // position in the stream head
};

// Which matching candidate leads: exact typed case first, then a genuine (non-cyime_en) candidate, then the earliest.
// Returns kNoLead when no variant matches.
inline std::size_t ChooseLead(const std::string& code, const std::vector<Variant>& variants) {
  if (variants.empty()) return kNoLead;
  auto better = [&](const Variant& a, const Variant& b) {
    const bool a_exact = a.text == code;
    const bool b_exact = b.text == code;
    if (a_exact != b_exact) return a_exact;
    if (a.synthetic != b.synthetic) return !a.synthetic;
    return a.index < b.index;
  };
  std::size_t best = 0;
  for (std::size_t i = 1; i < variants.size(); ++i)
    if (better(variants[i], variants[best])) best = i;
  return variants[best].index;
}

// Moves one candidate to the front; every other index keeps its order. kNoLead (or out of range) leaves it as is.
inline std::vector<std::size_t> OrderWithLead(std::size_t count, std::size_t lead) {
  std::vector<std::size_t> order;
  order.reserve(count);
  if (lead < count) order.push_back(lead);
  for (std::size_t i = 0; i < count; ++i)
    if (i != lead) order.push_back(i);
  return order;
}

// Groups equal texts in output order: the first occurrence is shown, later ones attach to it instead of repeating.
struct TextGroup {
  std::size_t first = 0;
  std::vector<std::size_t> extra;
};

inline std::vector<TextGroup> GroupByText(const std::vector<std::string>& texts) {
  std::vector<TextGroup> groups;
  std::map<std::string, std::size_t> at;
  for (std::size_t i = 0; i < texts.size(); ++i) {
    const auto inserted = at.emplace(texts[i], groups.size());
    if (inserted.second) groups.push_back(TextGroup{i, {}});
    else groups[inserted.first->second].extra.push_back(i);
  }
  return groups;
}

}  // namespace cyime::typed_english
