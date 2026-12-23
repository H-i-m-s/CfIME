#include "t9_sentence_rescore.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <functional>
#include <limits>
#include <mutex>
#include <set>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include <learned_evidence.h>
#include <rime/dict/user_dictionary.h>
#include <sys/stat.h>

#include <rime/gear/poet.h>
#include <rime/gear/script_translator.h>
#include <rime/gear/translator_commons.h>
#include <t9_ngram_model.h>
#include <t9_sentence_scorer.h>
#include <t9_string_utils.h>
#include <utf8.h>

namespace rime {

namespace {
// Personal bilateral-context word-pair learning, written by Kotlin into `<user_data_dir>/cyime_context_pairs.tsv`
// after confirmed sentence-edit commits. One row is one swap the user made inside a sentence: `word_a` and `word_b`
// (kept in byte order, so the same swap is one row) with up to three Han characters of context on each side, one
// side allowed to be empty. `score_a` / `score_b` weigh the two sides, growing with every confirmed session and
// shrinking with age; `sessions_a` / `sessions_b` count the sessions that confirmed each side.
constexpr double kContextPairHalfLifeMs = 45.0 * 86400.0 * 1000.0;
constexpr double kContextPairBiasCapBoth = 2.0;
constexpr double kContextPairBiasCapSingle = 0.6;
constexpr double kContextPairTier1MinScore = 0.8;
constexpr double kContextPairTier1MaxDeficit = -3.0;
constexpr double kContextPairTier2MinScore = 2.5;
constexpr int kContextPairTier2MinSessions = 2;
constexpr double kContextPairTier2MinBias = 1.0;
// Selection evidence (t9/selection_bias): the `:sel` rows, written when the user picked a word other than the first
// candidate in the same context. Both readers take a row only while its word's decayed score beats the other side's
// (n_word > n_other), and the bias is strength * ln((smooth + n_word) / (smooth + n_other)).
//   sentence path (EvalSelectionBias, T9RescoreSentences): a row needs kSelectionMinSessions confirmations (the same
//     two Tier 2 asks for, so one pick is not yet a habit), smoothing 1.0, strength 1 and cap kSelectionBiasCap (0.6,
//     the single-side cap), so one context's preference never outweighs a clear word-model difference of a sentence.
//   whole-word path (T9WordSelectionBiases, candidate_policy.cc PreferHomophone): the click was the user passing over
//     the first homophone himself, a deliberate choice rather than taking the menu head, so one confirmation counts
//     (kWordSelectionMinSessions); the smoothing base is 0.5 and the strength is 1.5. The strength makes repeated
//     picks reach a clear dictionary gap in a handful of turns (3 picks are about 2.92 ln, 9 about 4.42) while one
//     pick stays modest (about 1.65 ln). There is no cap: a personal choice the user keeps making must eventually
//     beat a common dictionary word. A later pick of the other word in the same context raises that side's score;
//     once that side is the higher one n_word > n_other fails here and the bias moves to it, so a reverse pick
//     overrules the first. Both paths age rows with the same 45-day half-life (ContextPairDecay).
constexpr double kSelectionBiasCap = kContextPairBiasCapSingle;
constexpr int kSelectionMinSessions = kContextPairTier2MinSessions;
constexpr double kSelectionSmooth = 1.0;
constexpr int kWordSelectionMinSessions = 1;
constexpr double kWordSelectionSmooth = 0.5;
constexpr double kWordSelectionStrength = 1.5;
// Zero means no cap in EvalSelectionBiasWith (the whole-word path), negative values are not used.
constexpr double kWordSelectionBiasCap = 0.0;

struct ContextPairRecord {
  string schema_group;  // "dp" for double pinyin, "full" for full pinyin; the two never share scores.
  string left_ctx;
  string right_ctx;
  string word_a;
  string word_b;
  double score_a = 0.0;
  double score_b = 0.0;
  int sessions_a = 0;
  int sessions_b = 0;
  int64_t updated_at_ms = 0;
};

struct PairBiasInfo {
  double bias = 0.0;
  double cand_score = 0.0;
  double base_score = 0.0;
  int cand_sessions = 0;
  bool both_sides = false;
};

inline int64_t NowEpochMs() {
  using namespace std::chrono;
  return duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count();
}

// Byte order of the two words: it decides which of them the A column of a row holds (the smaller one).
inline int CompareUtf8Bytes(const string& a, const string& b) {
  const size_t n = std::min(a.size(), b.size());
  const int cmp = n > 0 ? std::memcmp(a.data(), b.data(), n) : 0;
  if (cmp != 0) return cmp;
  return a.size() < b.size() ? -1 : (a.size() > b.size() ? 1 : 0);
}

// Whether `text` is exactly one Han character: three UTF-8 bytes of one codepoint inside the CJK blocks (a
// two-character word, a letter, a digit or a 4-byte codepoint all say no).
bool IsSingleHanChar(const string& text) {
  if (text.size() != 3) return false;
  const auto b0 = static_cast<unsigned char>(text[0]);
  const auto b1 = static_cast<unsigned char>(text[1]);
  const auto b2 = static_cast<unsigned char>(text[2]);
  if ((b0 & 0xF0) != 0xE0 || (b1 & 0xC0) != 0x80 || (b2 & 0xC0) != 0x80) return false;
  const uint32_t cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F);
  return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF);
}

// A row loses half its weight every `kContextPairHalfLifeMs` (45 days) of age; an unreadable timestamp counts as new.
inline double ContextPairDecay(int64_t age_ms) {
  if (age_ms <= 0) return 1.0;
  static const double kLn2 = std::log(2.0);
  return std::exp(-kLn2 * (static_cast<double>(age_ms) / kContextPairHalfLifeMs));
}

// What the table says about swapping `base_word` for `cand_word` in this context: the decayed score of both sides,
// how many sessions confirmed the candidate, and a bias capped at 2.0 when both sides of a row matched, 0.6 when
// only one did. Rows carrying a right context never answer a left-only query, and the row with the most context
// characters wins within each kind.
//
// Its caller is EvalVariantPairBias below, which asks it once per changed word of a typed variant, off the snapshot
// T9RescoreSentences takes at its top.
PairBiasInfo EvalPairBias(const vector<ContextPairRecord>& records,
                          const string& schema_group,
                          const string& query_left,
                          const string& query_right,
                          const string& cand_word,
                          const string& base_word,
                          int64_t now_ms) {
  PairBiasInfo empty;
  if (records.empty() || cand_word.empty() || base_word.empty() || cand_word == base_word) return empty;
  const bool cand_is_a = CompareUtf8Bytes(cand_word, base_word) < 0;
  const string& word_a = cand_is_a ? cand_word : base_word;
  const string& word_b = cand_is_a ? base_word : cand_word;

  bool has_both = false;
  PairBiasInfo best_both;
  size_t best_both_len = 0;

  bool has_single = false;
  PairBiasInfo best_single;
  size_t best_single_len = 0;

  for (const auto& rec : records) {
    if (rec.schema_group != schema_group || rec.word_a != word_a || rec.word_b != word_b) continue;
    const bool rec_left = !rec.left_ctx.empty();
    const bool rec_right = !rec.right_ctx.empty();
    if (!rec_left && !rec_right) continue;
    if (rec_left && !EndsWith(query_left, rec.left_ctx)) continue;
    if (rec_right && !StartsWith(query_right, rec.right_ctx)) continue;

    const double decay = ContextPairDecay(now_ms - rec.updated_at_ms);
    const double n_a = rec.score_a * decay;
    const double n_b = rec.score_b * decay;
    const double n_cand = cand_is_a ? n_a : n_b;
    const double n_base = cand_is_a ? n_b : n_a;
    const int sess_cand = cand_is_a ? rec.sessions_a : rec.sessions_b;
    const double raw_bias = std::log((1.0 + n_cand) / (1.0 + n_base));
    const size_t ctx_len = rec.left_ctx.size() + rec.right_ctx.size();

    if (rec_left && rec_right) {
      const double capped = std::max(-kContextPairBiasCapBoth, std::min(kContextPairBiasCapBoth, raw_bias));
      if (!has_both || ctx_len > best_both_len) {
        has_both = true;
        best_both_len = ctx_len;
        best_both = {capped, n_cand, n_base, sess_cand, true};
      }
    } else {
      const double capped = std::max(-kContextPairBiasCapSingle, std::min(kContextPairBiasCapSingle, raw_bias));
      if (!has_single || ctx_len > best_single_len) {
        has_single = true;
        best_single_len = ctx_len;
        best_single = {capped, n_cand, n_base, sess_cand, false};
      }
    }
  }
  if (has_both) return best_both;
  if (has_single) return best_single;
  return empty;
}

// What the selection rows say about `word` after `left`: the app writes a row when the user picked a word over the
// one the menu put first, with the text before that word as its left side and nothing on the right. A row answers when
// this text ends with its left side, this word is the side with the higher decayed score and at least `min_sessions`
// sessions confirmed it; the answer is ln((smooth + n_word) / (smooth + n_other)), capped at `cap`. The longest
// matching left side wins, as in EvalPairBias above, and rows of the other pinyin scheme never answer (the caller
// passes one group's rows). The thresholds differ between the sentence path and the whole-word path; see the
// constants above.
//
// Only the rows selected from a snapshot by the caller are looked at (see SelectionRowsOf): every word of every
// sentence asks, so the group is filtered once per pass instead of per word.
double EvalSelectionBiasWith(const vector<const ContextPairRecord*>& rows, const string& left, const string& word,
                             int64_t now_ms, int min_sessions, double smooth, double strength, double cap) {
  double best_bias = 0.0;
  size_t best_len = 0;
  bool found = false;
  for (const ContextPairRecord* rec : rows) {
    const bool word_is_a = rec->word_a == word;
    if (!word_is_a && rec->word_b != word) continue;
    if (!EndsWith(left, rec->left_ctx)) continue;
    const int sessions = word_is_a ? rec->sessions_a : rec->sessions_b;
    if (sessions < min_sessions) continue;
    const double decay = ContextPairDecay(now_ms - rec->updated_at_ms);
    const double n_word = (word_is_a ? rec->score_a : rec->score_b) * decay;
    const double n_other = (word_is_a ? rec->score_b : rec->score_a) * decay;
    if (!(n_word > n_other)) continue;
    double bias = strength * std::log((smooth + n_word) / (smooth + n_other));
    if (cap > 0) bias = std::min(cap, bias);
    if (!found || rec->left_ctx.size() > best_len) {
      found = true;
      best_len = rec->left_ctx.size();
      best_bias = bias;
    }
  }
  return found ? best_bias : 0.0;
}

// The sentence path's reading of the selection rows: kSelectionMinSessions, smoothing kSelectionSmooth and
// kSelectionBiasCap (the numbers the sentence scoring had before the whole-word path existed).
double EvalSelectionBias(const vector<const ContextPairRecord*>& rows, const string& left, const string& word,
                         int64_t now_ms) {
  return EvalSelectionBiasWith(rows, left, word, now_ms, kSelectionMinSessions, kSelectionSmooth, 1.0,
                               kSelectionBiasCap);
}

// The rows both selection paths read: one scheme's selection group (`full:sel` / `dp:sel`) with a left side. A
// selection row never carries a right side (the pick happened with nothing after it).
vector<const ContextPairRecord*> SelectionRowsOf(const vector<ContextPairRecord>& records,
                                                 const string& schema_group) {
  const string selection_group = schema_group + ":sel";
  vector<const ContextPairRecord*> rows;
  for (const auto& rec : records)
    if (!rec.left_ctx.empty() && rec.schema_group == selection_group) rows.push_back(&rec);
  return rows;
}

// What the table lends a typed variant against the corrected sentence it was built from. Both sentences spell one
// and the same code range from the same start, so a word of the variant lines up with the original's words by code
// offset: the original's word, or the several words whose texts are joined, cover the same stretch of codes and are
// the base side of the swap. The three Han characters at most before and after that stretch in the variant are the
// context. Two kinds of row move the score, and neither is counted twice into the same word:
//   strong: matched on both sides, 2.5 of decayed candidate score over two sessions, bias of at least 1.0 -> all of it
//   weak:   0.8 of decayed candidate score that already outweighs the base side -> half of the (capped) bias
// Everything else, an empty table, or a table of the other pinyin scheme adds nothing, and a variant that adds
// nothing scores exactly as it did before this existed.
double EvalVariantPairBias(const Sentence& variant, const Sentence& base,
                           const vector<ContextPairRecord>& records, const string& schema_group, int64_t now_ms) {
  if (records.empty() || schema_group.empty()) return 0.0;
  if (variant.start() != base.start() || variant.end() != base.end()) return 0.0;
  const auto& v_words = variant.components();
  const auto& v_lens = variant.word_lengths();
  const auto& b_words = base.components();
  const auto& b_lens = base.word_lengths();
  if (v_words.empty() || v_lens.size() != v_words.size()) return 0.0;
  if (b_words.empty() || b_lens.size() != b_words.size()) return 0.0;
  // Where each word sits on the codes: word i runs from at[i] to at[i + 1], the same numbers on both sides.
  vector<size_t> v_at{0};
  for (size_t length : v_lens) v_at.push_back(v_at.back() + length);
  vector<size_t> b_at{0};
  for (size_t length : b_lens) b_at.push_back(b_at.back() + length);
  if (v_at.back() != b_at.back()) return 0.0;
  // The variant's characters, one string each, and the character each word starts at.
  const string text = variant.text();
  vector<string> chars;
  for (size_t i = 0; i < text.size();) {
    const unsigned char c = static_cast<unsigned char>(text[i]);
    const size_t n = std::min<size_t>(c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4, text.size() - i);
    chars.push_back(text.substr(i, n));
    i += n;
  }
  vector<size_t> v_char_at{0};
  for (const auto& word : v_words) {
    size_t count = 0;
    for (size_t i = 0; i < word.text.size();) {
      const unsigned char c = static_cast<unsigned char>(word.text[i]);
      i += std::min<size_t>(c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4, word.text.size() - i);
      ++count;
    }
    v_char_at.push_back(v_char_at.back() + count);
  }
  if (v_char_at.back() != chars.size()) return 0.0;

  double bias_sum = 0.0;
  size_t b_word = 0;  // the original's word the current variant word starts in
  for (size_t i = 0; i < v_words.size(); ++i) {
    const size_t from = v_at[i], to = v_at[i + 1];
    while (b_word < b_words.size() && b_at[b_word + 1] <= from) ++b_word;
    if (b_word >= b_words.size() || b_at[b_word] != from) continue;
    string base_text;
    size_t end_word = b_word;
    while (end_word < b_words.size() && b_at[end_word] < to) base_text += b_words[end_word++].text;
    if (b_at[end_word] != to) continue;
    const string& cand_text = v_words[i].text;
    if (base_text == cand_text) continue;
    // At most three Han characters each side, the windows the table itself was written from. The window stops at the
    // first character that is not Han: Kotlin takes the context the same way when it writes a row, so a window that
    // stepped over a letter (我站 beside 我上|B|站) would name characters no row was ever written from.
    string left;
    for (size_t k = v_char_at[i]; k > 0 && left.size() < 9;) {
      const string& ch = chars[--k];
      if (!IsSingleHanChar(ch)) break;
      left.insert(0, ch);
    }
    string right;
    for (size_t k = v_char_at[i + 1]; k < chars.size() && right.size() < 9; ++k) {
      if (!IsSingleHanChar(chars[k])) break;
      right += chars[k];
    }
    if (left.empty() && right.empty()) continue;
    const PairBiasInfo info =
        EvalPairBias(records, schema_group, left, right, cand_text, base_text, now_ms);
    if (info.both_sides && info.cand_score >= kContextPairTier2MinScore &&
        info.cand_sessions >= kContextPairTier2MinSessions && info.bias >= kContextPairTier2MinBias) {
      bias_sum += info.bias;
    } else if (info.cand_score >= kContextPairTier1MinScore && info.cand_score > info.base_score) {
      bias_sum += 0.5 * info.bias;
    }
  }
  return bias_sum;
}

// One-character words this context has replaced: every single Han character a confirmed row put in place of
// `base_char` beside a matching context, once its decayed score reached kContextPairTier1MinScore and beat the
// original word's. Read, not applied.
[[maybe_unused]] std::unordered_set<string> CollectSingleCharPairTargets(const vector<ContextPairRecord>& records,
                                                                        const string& schema_group,
                                                                        const string& query_left,
                                                                        const string& query_right,
                                                                        const string& base_char,
                                                                        int64_t now_ms) {
  std::unordered_set<string> targets;
  if (records.empty() || base_char.empty()) return targets;
  for (const auto& rec : records) {
    if (rec.schema_group != schema_group) continue;
    const bool base_is_a = (rec.word_a == base_char);
    const bool base_is_b = (!base_is_a && rec.word_b == base_char);
    if (!base_is_a && !base_is_b) continue;
    const string& other = base_is_a ? rec.word_b : rec.word_a;
    if (!IsSingleHanChar(other)) continue;
    const bool rec_left = !rec.left_ctx.empty();
    const bool rec_right = !rec.right_ctx.empty();
    if (!rec_left && !rec_right) continue;
    if (rec_left && !EndsWith(query_left, rec.left_ctx)) continue;
    if (rec_right && !StartsWith(query_right, rec.right_ctx)) continue;
    const double decay = ContextPairDecay(now_ms - rec.updated_at_ms);
    const double n_other = (base_is_a ? rec.score_b : rec.score_a) * decay;
    const double n_base = (base_is_a ? rec.score_a : rec.score_b) * decay;
    if (n_other >= kContextPairTier1MinScore && n_other > n_base) {
      targets.insert(other);
    }
  }
  return targets;
}

// The one reader of the table. Each caller keeps a thread-local copy of the rows plus the generation they came
// from; SyncSnapshot re-reads the file only when its stat changed (or after MarkDirty), then hands over the rows
// once, so a menu that builds many sentences does not parse the file again.
class PersonalContextPairStore {
 public:
  static PersonalContextPairStore& Instance() {
    static PersonalContextPairStore instance;
    return instance;
  }

  void SetDir(const string& dir) {
    std::lock_guard<std::mutex> lock(mu_);
    if (dir_ == dir) return;
    dir_ = dir;
    last_mtime_ = 0;
    last_mtime_nsec_ = 0;
    last_ino_ = 0;
    last_size_ = -1;
    last_stat_ms_.store(0, std::memory_order_release);
    records_.clear();
    generation_.fetch_add(1, std::memory_order_release);
  }

  // The file was written beside us (a new session, a forgotten word): re-stat it on the next snapshot.
  void MarkDirty() {
    last_stat_ms_.store(0, std::memory_order_release);
  }

  void SyncSnapshot(vector<ContextPairRecord>& local_records, uint64_t& local_gen) {
    const int64_t now_ms = NowEpochMs();
    const int64_t prev_stat = last_stat_ms_.load(std::memory_order_acquire);
    if (prev_stat == 0 || now_ms - prev_stat >= 400) {
      CheckReload(now_ms);
    }
    const uint64_t cur = generation_.load(std::memory_order_acquire);
    if (local_gen == cur) return;
    std::lock_guard<std::mutex> lock(mu_);
    local_records = records_;
    local_gen = generation_.load(std::memory_order_acquire);
  }

 private:
  void CheckReload(int64_t now_ms) {
    std::lock_guard<std::mutex> lock(mu_);
    last_stat_ms_.store(now_ms, std::memory_order_release);
    if (dir_.empty()) return;
    const string path = dir_ + "/cyime_context_pairs.tsv";
    struct stat st;
    if (stat(path.c_str(), &st) != 0) {
      if (!records_.empty() || last_size_ != -1) {
        records_.clear();
        last_mtime_ = 0;
        last_mtime_nsec_ = 0;
        last_ino_ = 0;
        last_size_ = -1;
        generation_.fetch_add(1, std::memory_order_release);
      }
      return;
    }
    const int64_t mtime = static_cast<int64_t>(st.st_mtime);
#if defined(__ANDROID__) || defined(__linux__)
    const int64_t mtime_nsec = static_cast<int64_t>(st.st_mtim.tv_nsec);
#elif defined(__APPLE__)
    const int64_t mtime_nsec = static_cast<int64_t>(st.st_mtimespec.tv_nsec);
#else
    const int64_t mtime_nsec = 0;
#endif
    const uint64_t ino = static_cast<uint64_t>(st.st_ino);
    const int64_t size = static_cast<int64_t>(st.st_size);
    if (mtime == last_mtime_ && mtime_nsec == last_mtime_nsec_ && ino == last_ino_ && size == last_size_) return;
    last_mtime_ = mtime;
    last_mtime_nsec_ = mtime_nsec;
    last_ino_ = ino;
    last_size_ = size;
    vector<ContextPairRecord> parsed;
    std::ifstream in(path);
    if (in.is_open()) {
      string line;
      while (std::getline(in, line)) {
        while (!line.empty() && (line.back() == '\r' || line.back() == '\n')) line.pop_back();
        if (line.empty() || line[0] == '#') continue;
        vector<string> cols;
        size_t start = 0;
        while (start <= line.size()) {
          const size_t tab = line.find('\t', start);
          if (tab == string::npos) {
            cols.push_back(line.substr(start));
            break;
          }
          cols.push_back(line.substr(start, tab - start));
          start = tab + 1;
        }
        if (cols.size() < 10) continue;
        if (cols[3].empty() || cols[4].empty() || cols[3] == cols[4]) continue;
        ContextPairRecord rec;
        rec.schema_group = std::move(cols[0]);
        rec.left_ctx = std::move(cols[1]);
        rec.right_ctx = std::move(cols[2]);
        rec.word_a = std::move(cols[3]);
        rec.word_b = std::move(cols[4]);
        rec.score_a = std::strtod(cols[5].c_str(), nullptr);
        rec.score_b = std::strtod(cols[6].c_str(), nullptr);
        rec.sessions_a = static_cast<int>(std::strtol(cols[7].c_str(), nullptr, 10));
        rec.sessions_b = static_cast<int>(std::strtol(cols[8].c_str(), nullptr, 10));
        rec.updated_at_ms = static_cast<int64_t>(std::strtoll(cols[9].c_str(), nullptr, 10));
        if (!std::isfinite(rec.score_a) || !std::isfinite(rec.score_b)) continue;
        parsed.push_back(std::move(rec));
      }
    }
    records_.swap(parsed);
    generation_.fetch_add(1, std::memory_order_release);
  }

  std::mutex mu_;
  string dir_;
  int64_t last_mtime_ = 0;
  int64_t last_mtime_nsec_ = 0;
  uint64_t last_ino_ = 0;
  int64_t last_size_ = -1;
  std::atomic<int64_t> last_stat_ms_{0};
  std::atomic<uint64_t> generation_{1};
  vector<ContextPairRecord> records_;
};

// Personal Chinese word frequency, learned from what the user commits and kept in
// `<user_data_dir>/cyime_zh_word_freq.txt`: the two-to-four-character Han words of every commit gain a count, and
// T9RescoreSentences adds a measured part of it to a candidate's split, so a word the user picks again and again
// (额度 against 恶毒) leads on his own keyboard. The same file is the third source of the online speech hotword list.
constexpr size_t kMaxPersonalZhWords = 4000;
constexpr uint32_t kMaxPersonalZhCount = 100;
constexpr double kPersonalZhBonusScale = 0.65;
constexpr double kPersonalZhBonusCap = 2.0;

// A character of the two Han blocks the dictionaries' Han text lives in (a 4-byte codepoint says no).
inline bool IsHanCodepoint(uint32_t cp) {
  return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF);
}

// `i` moves past one codepoint of `s`, which is returned; an invalid byte gives 0 and moves one byte.
uint32_t DecodeUtf8Codepoint(const string& s, size_t& i) {
  const unsigned char c0 = static_cast<unsigned char>(s[i]);
  if (c0 < 0x80) {
    ++i;
    return c0;
  }
  if ((c0 & 0xE0) == 0xC0 && i + 1 < s.size()) {
    const uint32_t cp = ((c0 & 0x1F) << 6) | (static_cast<unsigned char>(s[i + 1]) & 0x3F);
    i += 2;
    return cp;
  }
  if ((c0 & 0xF0) == 0xE0 && i + 2 < s.size()) {
    const uint32_t cp = ((c0 & 0x0F) << 12) |
                        ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(s[i + 2]) & 0x3F);
    i += 3;
    return cp;
  }
  if ((c0 & 0xF8) == 0xF0 && i + 3 < s.size()) {
    const uint32_t cp = ((c0 & 0x07) << 18) |
                        ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 12) |
                        ((static_cast<unsigned char>(s[i + 2]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(s[i + 3]) & 0x3F);
    i += 4;
    return cp;
  }
  ++i;
  return 0;
}

// How many Han characters `text` is, or 0 when it holds anything else (a letter, a digit, punctuation).
size_t CountHanCharsIfPureHan(const string& text) {
  if (text.empty()) return 0;
  size_t count = 0;
  for (size_t i = 0; i < text.size();) {
    if (!IsHanCodepoint(DecodeUtf8Codepoint(text, i))) return 0;
    ++count;
  }
  return count;
}

// What a word's count adds to the score of a split that is exactly that word: 0.65 * ln(1 + count), at most 2.0
// (reached at about 21 commits, so the words of a few days of chat already count for a lot).
inline double PersonalWordBonus(uint32_t commits) {
  if (commits == 0) return 0.0;
  return std::min(kPersonalZhBonusCap, kPersonalZhBonusScale * std::log1p(static_cast<double>(commits)));
}

// The one reader and writer of the table. A commit only queues its text: the queue is drained, and the file
// written, by a menu taking a snapshot (SyncSnapshot), so no key waits for a disk write. Each caller keeps a
// thread-local copy of the counts plus the generation they came from, so a menu that builds many sentences parses
// the file once.
class PersonalZhWordFreq {
 public:
  static PersonalZhWordFreq& Instance() {
    static PersonalZhWordFreq instance;
    return instance;
  }

  // The Rime user directory the table lives in. Not set: everything below does nothing.
  void SetDir(const string& dir) {
    std::lock_guard<std::mutex> lock(mu_);
    if (dir_ == dir) return;
    dir_ = dir;
    loaded_.store(false, std::memory_order_release);
    counts_.clear();
    generation_.fetch_add(1, std::memory_order_release);
  }

  // One commit, queued only: the text stays as it was committed, so the drain can split it into words.
  void NoteCommitted(const string& text) {
    if (text.size() < 6) return;  // At least two 3-byte UTF-8 Han characters.
    std::lock_guard<std::mutex> lock(mu_);
    if (pending_.size() >= 64) pending_.erase(pending_.begin());
    pending_.push_back(text);
    has_pending_.store(true, std::memory_order_release);
  }

  // Long-press delete on a word: the newest queued commit of it is cancelled before it is drained (so the count is
  // given back without a write), otherwise one count is taken off the table.
  bool Decrement(const string& text) {
    if (text.empty()) return false;
    std::lock_guard<std::mutex> lock(mu_);
    for (size_t i = pending_.size(); i > 0; --i) {
      if (pending_[i - 1] != text) continue;
      pending_.erase(pending_.begin() + (i - 1));
      has_pending_.store(!pending_.empty(), std::memory_order_release);
      return true;
    }
    EnsureLoadedLocked();
    auto it = counts_.find(text);
    if (it == counts_.end() || it->second == 0) return false;
    if (it->second > 1) {
      --it->second;
    } else {
      counts_.erase(it);
    }
    generation_.fetch_add(1, std::memory_order_release);
    SaveLocked();
    return true;
  }

  // Long-press forget: the word leaves the table, queued commits of it too (a drained one would bring it back).
  bool Forget(const string& text) {
    if (text.empty()) return false;
    std::lock_guard<std::mutex> lock(mu_);
    bool removed_pending = false;
    if (!pending_.empty()) {
      const size_t before = pending_.size();
      pending_.erase(std::remove(pending_.begin(), pending_.end(), text), pending_.end());
      removed_pending = pending_.size() != before;
      has_pending_.store(!pending_.empty(), std::memory_order_release);
    }
    EnsureLoadedLocked();
    const bool erased = counts_.erase(text) > 0;
    if (erased) {
      generation_.fetch_add(1, std::memory_order_release);
      SaveLocked();
    }
    return erased || removed_pending;
  }

  // Taken at the top of a rescoring pass: the queue is drained (the only place the disk is written) and the counts
  // are copied into the caller's thread-local map when their generation moved.
  void SyncSnapshot(const T9NgramModel* ngram, uint64_t& local_gen,
                    std::unordered_map<string, uint32_t>& local_counts) {
    if (has_pending_.load(std::memory_order_acquire) && ngram) DrainPending(ngram);
    const uint64_t cur = generation_.load(std::memory_order_acquire);
    if (local_gen == cur && loaded_.load(std::memory_order_acquire)) return;
    std::lock_guard<std::mutex> lock(mu_);
    EnsureLoadedLocked();
    local_counts = counts_;
    local_gen = generation_.load(std::memory_order_acquire);
  }

 private:
  // One row per word: `word` and its count, a tab between them. A word of anything but two to four Han characters,
  // or a count of 0, is left out; a count above the cap comes in at the cap.
  void EnsureLoadedLocked() {
    if (loaded_.load(std::memory_order_relaxed)) return;
    loaded_.store(true, std::memory_order_release);
    if (dir_.empty()) return;
    std::ifstream in(dir_ + "/cyime_zh_word_freq.txt");
    if (!in.is_open()) return;
    string line;
    while (std::getline(in, line)) {
      while (!line.empty() && (line.back() == '\r' || line.back() == '\n')) line.pop_back();
      const size_t tab = line.find('\t');
      if (tab == string::npos || tab == 0) continue;
      const string word = line.substr(0, tab);
      const unsigned long c = std::strtoul(line.c_str() + tab + 1, nullptr, 10);
      if (c == 0) continue;
      const size_t han = CountHanCharsIfPureHan(word);
      if (han < 2 || han > 4) continue;
      counts_[word] = static_cast<uint32_t>(std::min<unsigned long>(kMaxPersonalZhCount, c));
    }
    if (!counts_.empty()) generation_.fetch_add(1, std::memory_order_release);
  }

  // Past the cap the least committed words go. Written to a temporary file that then takes the name of the table,
  // so a reader never sees half a file; a rename that fails over an existing file is retried after removing it.
  void SaveLocked() {
    if (dir_.empty()) return;
    vector<std::pair<uint32_t, string>> items;
    items.reserve(counts_.size());
    for (const auto& kv : counts_)
      if (kv.second > 0) items.emplace_back(kv.second, kv.first);
    std::sort(items.begin(), items.end(), [](const std::pair<uint32_t, string>& a, const std::pair<uint32_t, string>& b) {
      if (a.first != b.first) return a.first > b.first;
      return a.second < b.second;
    });
    if (items.size() > kMaxPersonalZhWords) {
      for (size_t i = kMaxPersonalZhWords; i < items.size(); ++i) counts_.erase(items[i].second);
      items.resize(kMaxPersonalZhWords);
    }
    const string path = dir_ + "/cyime_zh_word_freq.txt";
    const string tmp = path + ".tmp";
    std::ofstream out(tmp, std::ios::trunc);
    if (!out.is_open()) return;
    for (const auto& item : items) out << item.second << '\t' << item.first << '\n';
    out.close();
    if (!out) return;
    if (std::rename(tmp.c_str(), path.c_str()) != 0) {
      std::remove(path.c_str());
      std::rename(tmp.c_str(), path.c_str());
    }
  }

  // The words one run of Han characters adds: the run itself at two to four characters; longer runs by the word
  // model's best split into its words, the pieces of two to four characters among them. A run kept whole at five or
  // more characters would be a key no candidate matches and the next load drops, and a sentence-length commit (the
  // usual one) would teach nothing at all.
  //
  // `whole_commit` says the run is the whole commit, which is the only case a two-to-four-character run counts on its
  // own merit. A run cut out of a longer commit is a fragment of what was written (我上 of 我上B站看了), and counting
  // it teaches a word the person never picked; it goes in only when the word model knows it as a word.
  void CollectRunWords(const string& run, bool whole_commit, const T9NgramModel* ngram,
                       std::unordered_set<string>& out) const {
    vector<size_t> at{0};
    for (size_t i = 0; i < run.size();) {
      DecodeUtf8Codepoint(run, i);
      at.push_back(i);
    }
    const size_t n = at.size() - 1;
    if (n < 2) return;
    if (n <= 4) {
      if (whole_commit || (ngram && ngram->Id(run) != ::T9NgramModel::kUnseen)) out.insert(run);
      return;
    }
    if (!ngram) return;
    // Best split of the run into model words of up to four characters (the same bigram chain the sentence scorer
    // uses), its two-to-four-character words counted. What the model does not know as a word is left to its pieces.
    vector<double> dp(n + 1, -std::numeric_limits<double>::infinity());
    vector<size_t> back(n + 1, 0);
    vector<int32_t> prev_id(n + 1, ::T9NgramModel::kUnseen);
    dp[0] = 0.0;
    for (size_t end = 1; end <= n; ++end) {
      const size_t min_start = end > 4 ? end - 4 : 0;
      for (size_t start = min_start; start < end; ++start) {
        if (!std::isfinite(dp[start])) continue;
        const size_t len = end - start;
        const string sub = run.substr(at[start], at[end] - at[start]);
        const int32_t id = ngram->Id(sub);
        if (len > 1 && id == ::T9NgramModel::kUnseen) continue;
        const double step = start == 0 ? ngram->Start(id, false) : ngram->LogProb(prev_id[start], id);
        const double cand = dp[start] + step;
        if (cand > dp[end]) {
          dp[end] = cand;
          back[end] = start;
          prev_id[end] = id;
        }
      }
    }
    if (!std::isfinite(dp[n])) return;
    for (size_t end = n; end > 0;) {
      const size_t start = back[end];
      const size_t len = end - start;
      if (len >= 2 && len <= 4) out.insert(run.substr(at[start], at[end] - at[start]));
      end = start;
    }
  }

  // The queued commits, made into words. One commit counts a word once, however often it says it. A commit that is
  // nothing but a short word (额度, 谢谢) is that word; any other commit is cut into its runs of Han characters, and
  // each run stands on its own only if the model knows it as a word (see CollectRunWords).
  void DrainPending(const T9NgramModel* ngram) {
    std::lock_guard<std::mutex> lock(mu_);
    EnsureLoadedLocked();
    if (pending_.empty()) {
      has_pending_.store(false, std::memory_order_release);
      return;
    }
    vector<string> batch;
    batch.swap(pending_);
    has_pending_.store(false, std::memory_order_release);
    bool changed = false;
    for (const string& text : batch) {
      std::unordered_set<string> words;
      // Nothing but Han characters, two to four of them: the commit is one word, and the whole of it.
      const size_t whole_han = CountHanCharsIfPureHan(text);
      if (whole_han >= 2 && whole_han <= 4) {
        CollectRunWords(text, true, ngram, words);
      } else {
        size_t run_start = string::npos;
        for (size_t i = 0; i < text.size();) {
          const size_t pos = i;
          const uint32_t cp = DecodeUtf8Codepoint(text, i);
          if (IsHanCodepoint(cp)) {
            if (run_start == string::npos) run_start = pos;
          } else if (run_start != string::npos) {
            CollectRunWords(text.substr(run_start, pos - run_start), false, ngram, words);
            run_start = string::npos;
          }
        }
        if (run_start != string::npos) CollectRunWords(text.substr(run_start), false, ngram, words);
      }
      for (const string& word : words) {
        uint32_t& c = counts_[word];
        if (c < kMaxPersonalZhCount) ++c;
        changed = true;
      }
    }
    if (changed) {
      generation_.fetch_add(1, std::memory_order_release);
      SaveLocked();
    }
  }

  std::mutex mu_;
  string dir_;
  std::atomic<bool> loaded_{false};
  std::atomic<bool> has_pending_{false};
  std::atomic<uint64_t> generation_{1};
  vector<string> pending_;
  std::unordered_map<string, uint32_t> counts_;
};

// Whether the typed letters read in full syllables without any correction, the last syllable included
// (aniu reads a'niu, so the corrected 按钮 never leads 阿牛). Abbreviated or unreadable letters do not count,
// except a mixed word's syllable typed whole (bzhan for B站), which is spelled as an abbreviation.
bool TypedReadsInFull(const SyllableGraph& graph) {
  const size_t end = graph.interpreted_length;
  if (end == 0) return false;
  std::set<size_t> reached{0};
  for (const auto& from : graph.edges) {
    if (!reached.count(from.first)) continue;
    for (const auto& to : from.second)
      for (const auto& spelling : to.second)
        if (!spelling.second.is_correction &&
            (spelling.second.type <= kFuzzySpelling ||
             spelling.second.cyime_whole_mixed)) {
          reached.insert(to.first);
          break;
        }
  }
  return reached.count(end) > 0;
}

// Whether code[depth..] reads over the graph from pos to target without a fuzzy spelling (模糊音), corrections
// allowed (2026-11-29). A corrected sentence that also needs a fuzzy syllable (aoxianle: 我想了, a for w and xian
// for xiang) deviates from the letters twice, and the rules below charge it for both.
bool ReadsWithoutFuzzy(const SyllableGraph& graph, const Code& code, size_t depth, size_t pos, size_t target) {
  if (depth == code.size()) return pos == target;
  const auto from = graph.edges.find(pos);
  if (from == graph.edges.end()) return false;
  for (const auto& to : from->second) {
    if (to.first > target) continue;
    const auto spelling = to.second.find(code[depth]);
    if (spelling != to.second.end() && spelling->second.type != kFuzzySpelling &&
        ReadsWithoutFuzzy(graph, code, depth + 1, to.first, target))
      return true;
  }
  return false;
}

// The typed sentences nearest to a corrected one (2026-11-29): each run of corrected words is replaced by words the
// letters spell as typed over the same span (up to three words, the dictionary's first few over each part). One
// sentence takes the replacement of highest dictionary weight in every run; the others change one run to another
// of its replacements. The caller lets the word model choose among them. Empty when a run has no typed reading.
vector<an<Sentence>> TypedCounterparts(const T9ScriptQuery& q, const Sentence& fixed, const WordGraph* graph) {
  vector<an<Sentence>> result;
  if (!graph || !q.translator || fixed.start() != q.start) return result;
  const auto& words = fixed.components();
  const auto& lengths = fixed.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return result;
  vector<size_t> at{0};
  for (size_t length : lengths) at.push_back(at.back() + length);
  auto typed_words = [&](size_t from, size_t to, size_t most) {
    vector<const DictEntry*> found;
    const auto a = graph->find(static_cast<int>(from));
    if (a == graph->end()) return found;
    const auto b = a->second.find(static_cast<int>(to));
    if (b == a->second.end()) return found;
    for (const auto& entry : b->second) {
      if (q.IsCorrection(entry->code, to, from)) continue;
      found.push_back(entry.get());
      if (found.size() >= most) break;
    }
    return found;
  };
  // Grammar::Evaluate without a grammar: every word of a line costs this beside its own weight.
  constexpr double kWordCost = -13.815510557964274;
  using Words = vector<std::pair<const DictEntry*, size_t>>;
  struct Option { Words words; double weight; };
  struct Run { size_t first, last; double weight; vector<Option> options; };
  // Runs of corrected words, each with the word before and after it: a typed word may cross the corrected word's
  // edge (woxiawumaibei: 去买杯 for wumaibei corrects wu to qu, and 下午 spans the word before it, 我下).
  vector<std::pair<size_t, size_t>> spans;
  for (size_t i = 0; i < words.size(); ++i) {
    if (!q.IsCorrection(words[i].code, at[i + 1], at[i])) continue;
    const size_t first = i > 0 ? i - 1 : i, last = std::min(words.size(), i + 2);
    if (!spans.empty() && first <= spans.back().second) spans.back().second = std::max(spans.back().second, last);
    else spans.emplace_back(first, last);
  }
  vector<Run> runs;
  for (const auto& span : spans) {
    Run run{span.first, span.second, 0, {}};
    for (size_t k = run.first; k < run.last; ++k) run.weight += words[k].weight + kWordCost;
    const size_t from = at[run.first], to = at[run.last];
    // Paths of up to five typed words from `from` to `to`.
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { run.options.push_back({path, weight}); return; }
      if (path.size() == 5 || run.options.size() >= 64) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        for (const DictEntry* entry : typed_words(pos, next.first, path.empty() && next.first == static_cast<int>(to) ? 4 : 2)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    if (run.options.empty()) continue;
    std::stable_sort(run.options.begin(), run.options.end(),
                     [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (run.options.size() > 8) run.options.resize(8);
    runs.push_back(std::move(run));
  }
  auto make = [&](size_t changed_run, size_t option) {
    auto sentence = New<Sentence>(q.translator->language());
    double weight = fixed.weight();
    for (size_t r = 0; r < runs.size(); ++r)
      weight += runs[r].options[r == changed_run ? option : 0].weight - runs[r].weight;
    size_t r = 0;
    for (size_t i = 0; i < words.size();) {
      if (r < runs.size() && i == runs[r].first) {
        for (const auto& word : runs[r].options[r == changed_run ? option : 0].words)
          sentence->Extend(*word.first, word.second, weight);
        i = runs[r].last;
        ++r;
        continue;
      }
      sentence->Extend(words[i], at[i + 1], weight);
      ++i;
    }
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  if (!runs.empty()) result.push_back(make(runs.size(), 0));
  for (size_t r = 0; r < runs.size(); ++r)
    for (size_t o = 1; o < runs[r].options.size(); ++o) result.push_back(make(r, o));
  // Closest of all: only the characters of the corrected syllables change, every other character stays
  // (woxiawumaibei: 我下去买杯凉茶给你 -> 我下午买杯凉茶给你; 杯 is no word of its own in the sentence graph).
  // The syllables are found on the syllable graph as Rime marks a correction (ScriptSyllabifier::CorrectionMarks).
  struct Step { size_t from, to; bool corrected; };
  vector<Step> steps;
  const Code& code = fixed.code();
  const auto chars = [&] {
    vector<string> out;
    const string& text = fixed.text();
    for (size_t i = 0; i < text.size();) {
      const unsigned char c = static_cast<unsigned char>(text[i]);
      const size_t n = c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
      out.push_back(text.substr(i, n));
      i += n;
    }
    return out;
  }();
  const size_t whole = fixed.end() - q.start;
  std::function<bool(size_t, size_t)> align = [&](size_t depth, size_t pos) -> bool {
    if (depth == code.size()) return pos == whole;
    const auto from = q.syllables.edges.find(pos);
    if (from == q.syllables.edges.end()) return false;
    for (const auto& to : from->second) {
      if (to.first > whole) continue;
      const auto spelling = to.second.find(code[depth]);
      if (spelling == to.second.end()) continue;
      steps.push_back({pos, to.first, spelling->second.is_correction});
      if (align(depth + 1, to.first)) return true;
      steps.pop_back();
    }
    return false;
  };
  if (chars.size() != code.size() || !align(0, 0)) return result;
  // Which word each syllable belongs to.
  vector<size_t> word_of;
  for (size_t w = 0; w < words.size(); ++w) word_of.insert(word_of.end(), words[w].code.size(), w);
  if (word_of.size() != steps.size()) return result;
  // Each run of corrected syllables, alone and with the syllable before and/or after it re-read as typed (下午 spans
  // the kept 下 of 我下去: 去 alone only finds 无 五 物 屋 for wu).
  struct Edit { size_t first, last; vector<Option> options; };
  vector<Edit> edits;
  auto options_over = [&](size_t from, size_t to) {
    vector<Option> options;
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { options.push_back({path, weight}); return; }
      if (path.size() == 3 || options.size() >= 24) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        for (const DictEntry* entry : typed_words(pos, next.first, 4)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    std::stable_sort(options.begin(), options.end(), [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (options.size() > 4) options.resize(4);
    return options;
  };
  vector<std::pair<size_t, size_t>> bare;
  for (size_t i = 0; i < steps.size();) {
    if (!steps[i].corrected) { ++i; continue; }
    size_t j = i;
    while (j < steps.size() && steps[j].corrected) ++j;
    bare.emplace_back(i, j);
    i = j;
  }
  for (size_t b = 0; b < bare.size(); ++b) {
    const size_t lo = b > 0 ? bare[b - 1].second : 0, hi = b + 1 < bare.size() ? bare[b + 1].first : steps.size();
    for (int grow = 0; grow < 4; ++grow) {
      const size_t first = bare[b].first - ((grow & 1) && bare[b].first > lo ? 1 : 0);
      const size_t last = bare[b].second + ((grow & 2) && bare[b].second < hi ? 1 : 0);
      if (grow && first == bare[b].first && last == bare[b].second) continue;
      Edit edit{first, last, options_over(steps[first].from, steps[last - 1].to)};
      if (!edit.options.empty()) edits.push_back(std::move(edit));
    }
  }
  if (edits.empty()) return result;
  // The kept characters of a word go in as they were: the whole word with its own entry, a part of it with the
  // typed entry of those characters over the same letters when the graph has one, else the word's weight.
  auto kept_piece = [&](size_t first, size_t last) {
    auto entry = New<DictEntry>();
    const size_t w = word_of[first];
    for (size_t k = first; k < last; ++k) { entry->text += chars[k]; entry->code.push_back(code[k]); }
    entry->weight = words[w].weight;
    for (const DictEntry* typed : typed_words(steps[first].from, steps[last - 1].to, 16))
      if (typed->text == entry->text) { entry->weight = typed->weight; break; }
    return entry;
  };
  vector<an<DictEntry>> owned;
  // One sentence for each option of each edit; the other runs take their own first edit's first option.
  vector<size_t> base_of(bare.size(), edits.size());
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t b = 0; b < bare.size(); ++b)
      if (base_of[b] == edits.size() && edits[e].first == bare[b].first && edits[e].last == bare[b].second) base_of[b] = e;
  auto make_edit = [&](size_t changed, size_t option) -> an<Sentence> {
    vector<std::pair<size_t, size_t>> chosen;  // (edit, option), ordered by position
    for (size_t b = 0; b < bare.size(); ++b) {
      if (edits[changed].first <= bare[b].first && bare[b].second <= edits[changed].last) {
        if (chosen.empty() || chosen.back().first != changed) chosen.emplace_back(changed, option);
        continue;
      }
      if (base_of[b] == edits.size()) return nullptr;
      chosen.emplace_back(base_of[b], 0);
    }
    for (size_t k = 1; k < chosen.size(); ++k)
      if (edits[chosen[k].first].first < edits[chosen[k - 1].first].last) return nullptr;
    auto sentence = New<Sentence>(q.translator->language());
    vector<std::pair<const DictEntry*, size_t>> pieces;
    size_t c = 0;
    for (size_t i = 0; i < steps.size();) {
      if (c < chosen.size() && i == edits[chosen[c].first].first) {
        for (const auto& word : edits[chosen[c].first].options[chosen[c].second].words) pieces.push_back(word);
        i = edits[chosen[c].first].last;
        ++c;
        continue;
      }
      // A run of kept syllables within one word, up to the next edit.
      const size_t stop = c < chosen.size() ? edits[chosen[c].first].first : steps.size();
      size_t j = i;
      while (j < stop && word_of[j] == word_of[i]) ++j;
      const size_t w = word_of[i];
      const bool whole_word = (i == 0 || word_of[i - 1] != w) && (j == steps.size() || word_of[j] != w);
      if (whole_word) {
        pieces.emplace_back(&words[w], steps[j - 1].to);
      } else {
        owned.push_back(kept_piece(i, j));
        pieces.emplace_back(owned.back().get(), steps[j - 1].to);
      }
      i = j;
    }
    double weight = 0;
    for (const auto& piece : pieces) weight += piece.first->weight + kWordCost;
    for (const auto& piece : pieces) sentence->Extend(*piece.first, piece.second, weight);
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t o = 0; o < edits[e].options.size(); ++o)
      if (auto sentence = make_edit(e, o)) result.push_back(sentence);
  return result;
}

// Whether the sentence's only corrections lie in its last word and that word spans at least three letters
// (nihso: 你好 through hso -> hao; jintisn: 今天; xiexir: 谢谢). A one- or two-letter tail is still being typed
// and a correction there only makes particles (henhaok -> 很好哦), so it never counts.
bool CorrectedOnlyAtTail(const T9ScriptQuery& q, const Sentence& sentence) {
  const auto& words = sentence.components();
  const auto& lengths = sentence.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return false;
  const size_t end = sentence.end() - q.start;
  const size_t last_length = lengths.back();
  if (last_length < 3 || last_length > end) return false;
  const size_t last_start = end - last_length;
  if (!q.IsCorrection(words.back().code, end, last_start)) return false;
  if (last_start == 0) return true;
  const Code& code = sentence.code();
  const size_t last_syllables = words.back().code.size();
  if (last_syllables > code.size()) return false;
  Code prefix;
  prefix.assign(code.begin(), code.end() - static_cast<std::ptrdiff_t>(last_syllables));
  return !q.IsCorrection(prefix, last_start);
}
}  // namespace

// The directory the reader takes the table from, and a note that it was just written. Neither decides anything
// about a menu yet: the snapshot they feed is taken in T9RescoreSentences and only read there.
void T9SetContextPairDir(const string& dir) {
  PersonalContextPairStore::Instance().SetDir(dir);
}

void T9MarkContextPairDirty() {
  PersonalContextPairStore::Instance().MarkDirty();
}

// The Rime user directory the personal word frequency lives in, and the commit that feeds it. Neither touches the
// scoring here: the count a word carries is read by the snapshot T9RescoreSentences takes at its top.
void T9SetPersonalWordFreqDir(const string& dir) {
  PersonalZhWordFreq::Instance().SetDir(dir);
}

void T9NoteCommittedText(const string& text) {
  PersonalZhWordFreq::Instance().NoteCommitted(text);
}

bool T9DecrementPersonalWord(const string& text) {
  return PersonalZhWordFreq::Instance().Decrement(text);
}

bool T9ForgetPersonalWord(const string& text) {
  return PersonalZhWordFreq::Instance().Forget(text);
}

// The same snapshot T9RescoreSentences takes at its top, for the nine-key decoder: it never runs a rescoring pass, so
// without this the queue of commits of a nine-key-only keyboard would fill to its bound of 64 and never reach the
// file. The counts copied into the thread-local map are dropped; the drain, its write and the generation step are
// what this call is after. Without a queued commit it costs two atomic loads: has_pending_ answers no and neither the
// mutex nor the file is touched, so no key pays a disk read.
void T9DrainPersonalWordFreq(const T9NgramModel* ngram) {
  thread_local uint64_t personal_gen = 0;
  thread_local std::unordered_map<string, uint32_t> personal_counts;
  PersonalZhWordFreq::Instance().SyncSnapshot(ngram, personal_gen, personal_counts);
}

bool T9InitialsOnly(const string& input) {
  if (input.size() < 2) return false;
  for (char ch : input)
    if (ch < 'a' || ch > 'z' || std::strchr("aeiouv", ch)) return false;
  return true;
}

namespace {

// What the word model's chain starts from: the two words committed before the composition and whether there are any.
// started = false is a sentence start, the only state there was before the history existed.
struct T9StartState {
  int32_t prev2;
  int32_t prev1;
  bool started;
};

// The two words before the composition, read the way the nine-key decoder reads them (t9_joint_decoder.cc): the text
// after the "\x1e" the app puts in front of what it took from the host, walked back at most 16 Han characters and
// stopped by the first character that is not one, split into model words. Nothing usable (no "\x1e", no Han
// character, a last word the model does not know) is no history at all: the first word is then scored as a sentence
// start, exactly as before. The rule is copied rather than shared: the decoder keeps its root state in its own node
// type, and this pass leaves the nine-key path untouched.
T9StartState T9LeftContextStart(const T9NgramModel* ngram, const string& context, bool sentence_start) {
  const int32_t root = sentence_start && ngram ? ngram->Bos() : ::T9NgramModel::kUnseen;
  const T9StartState none{root, root, false};
  if (!ngram || context.empty() || context[0] != '\x1e') return none;
  const string text = context.substr(1);
  auto run = text.end();
  size_t chars = 0;
  bool bounded = false;
  while (chars < 16) {
    if (run == text.begin()) break;
    auto at = run;
    const uint32_t c = utf8::unchecked::prior(at);
    if (!((c >= 0x3400 && c <= 0x4DBF) || (c >= 0x4E00 && c <= 0x9FFF) || c == 0x3007)) {
      bounded = true;
      break;
    }
    run = at;
    ++chars;
  }
  if (!chars) return none;
  vector<int32_t> parts;
  ngram->Decompose(string(run, text.end()), &parts);
  if (parts.empty()) return none;
  const int32_t prev1 = parts.back();
  if (prev1 == ::T9NgramModel::kUnseen) return none;
  // Right after a sentence end (a non-Han character bounded the walk) the word before the last one is not known; use
  // the start token, as the nine-key decoder does.
  const int32_t prev2 = parts.size() >= 2 ? parts[parts.size() - 2]
                                          : bounded ? ngram->Bos() : ::T9NgramModel::kUnseen;
  return {prev2, prev1, true};
}

// The left context a sentence is read with, in the form T9LeftContextStart asks for ("\x1e" + text). At the beginning
// of the input (q.start == 0) it is the host's left context as it stands. After any of the input (q.start > 0) the
// words already committed in this composition are the sentence's real immediate preceding text, so they follow the
// host's text in order: the host's text without its "\x1e" marker (taken whole when it carries none) is followed by
// the preceding text, and the combined text gets the marker in front. The 16-character walk, the stop at a non-Han
// character and the split into words are left to T9LeftContextStart; nothing on either side is no history at all.
string T9SentenceLeftContext(const T9ScriptQuery& q, const string& left_context) {
  if (q.start == 0) return left_context;
  string body = !left_context.empty() && left_context[0] == '\x1e' ? left_context.substr(1) : left_context;
  if (q.translator) {
    const string preceding = q.translator->GetPrecedingText(q.start);
    if (!preceding.empty()) body += preceding;
  }
  return body.empty() ? string() : string("\x1e") + body;
}

// The last three Han characters of what the app put on the engine ("\x1e" + the text before the cursor), stopping at
// the first character that is not one; nothing usable is empty. The window a selection row is written from on the
// Kotlin side (three characters, same stop rule).
string T9LeftContextTail(const string& context) {
  if (context.empty() || context[0] != '\x1e') return string();
  const string text = context.substr(1);
  auto run = text.end();
  size_t chars = 0;
  while (chars < 3) {
    if (run == text.begin()) break;
    auto at = run;
    const uint32_t c = utf8::unchecked::prior(at);
    if (!((c >= 0x3400 && c <= 0x4DBF) || (c >= 0x4E00 && c <= 0x9FFF) || c == 0x3007)) break;
    run = at;
    ++chars;
  }
  return string(run, text.end());
}

// The choice among `sentences`: every sentence scored once with `begin` as the chain's start and (when `history` is
// usable and `context_weight` is positive) again with `history` as its start. The two language model scores are
// fused per candidate, S = S0 + context_weight * (S1 - S0), so every sentence is ranked on the same weighted scale
// instead of comparing two rankings; weight 1 is S1 alone, 0 or no history S0 alone. `selection_bias_on`
// (t9/selection_bias) and `host_left` (the three Han characters before the composition, empty when unknown) are the
// pair the selection rows are matched with; with either missing the bias is never computed and the scoring is the
// one there was before it existed.
void T9RescoreSentencesWith(const T9ScriptQuery& q, const T9NgramModel* ngram, bool ngram_sentence_start,
                            const T9StartState& begin, const T9StartState& history, double context_weight,
                            bool selection_bias_on, const string& host_left,
                            size_t keys_per_syllable, double rime_weight,
                            double tail_correction_margin, double slip_margin, int initials_choices,
                            double initials_margin, const string& initials_first, double near_penalty, Poet* poet,
                            const WordGraph* sentence_graph, int max_sentences, double cutoff,
                            const an<Sentence>& exact_sentence, const an<Sentence>& rime_best,
                            deque<an<Sentence>>* sentences, bool slip_only,
                            vector<std::pair<double, an<Sentence>>>* runners_up,
                            const deque<an<Sentence>>* built, double built_rime_weight, bool* stray_decided,
                            const vector<int>* built_fuzzy, double fuzzy_penalty,
                            const string& left_context, const T9KvRescoreOptions* kv_opts,
                            double eos_weight) {
  // translator/max_sentences gave the n-best to choose from; the menu keeps one sentence, as with
  // max_sentences: 1 (followed by Rime's best when that one is a correction).
  // The personal edit pairs are read here and applied to the typed variants of the slip branch below, from this
  // snapshot rather than by parsing the table again. "dp" and "full" keep the two pinyin schemes' scores apart,
  // as Kotlin does.
  thread_local vector<ContextPairRecord> pair_records;
  thread_local uint64_t pair_gen = 0;
  PersonalContextPairStore::Instance().SyncSnapshot(pair_records, pair_gen);
  const string pair_schema_group = keys_per_syllable > 0 ? "dp" : "full";
  // The personal word frequency, taken beside it and applied below: a split that is exactly one of the user's own
  // words gains a part of its count. This pass is also where the queued commits are drained and written, so no key
  // waits for that write.
  thread_local uint64_t personal_gen = 0;
  thread_local std::unordered_map<string, uint32_t> personal_counts;
  PersonalZhWordFreq::Instance().SyncSnapshot(ngram, personal_gen, personal_counts);
  auto corrected = [&](const an<Sentence>& sentence) {
    return q.enable_correction && q.IsCorrection(sentence->code(), sentence->end() - q.start);
  };
  an<Sentence> chosen = sentences->front();
  auto needs_fuzzy = [&](const an<Sentence>& sentence) {
    return !ReadsWithoutFuzzy(q.syllables, sentence->code(), 0, sentence->start() - q.start, sentence->end() - q.start);
  };
  // The best sentence read through a fuzzy spelling when a typed one was chosen instead (see below).
  an<Sentence> fuzzy_choice;
  double fuzzy_score = -std::numeric_limits<double>::infinity();
  // The best corrected sentence when none leads (see the slip rule below); it follows the typed choice.
  an<Sentence> kept_fix;
  if (runners_up) {
    runners_up->clear();
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) runners_up->emplace_back(sentences->front()->weight() - sentence->weight(), sentence);
  }
  const string& in = q.input;
  size_t groups = 0;
  bool vowel = false, consonants_only = !in.empty();
  for (char ch : in) {
    // 14-key merged keys are capitals; E/U/O/A carry the vowels (er, ui, op, as).
    const bool v = ch && std::strchr("aeiouvEUOA", ch);
    if (v && !vowel) ++groups;
    vowel = v;
    if (ch < 'a' || ch > 'z' || v) consonants_only = false;
  }
  if (keys_per_syllable) {
    // Double pinyin: every key pair is a whole syllable (tkgjxp is ting gan xie), and the vowels sit on
    // any key, so 挺感谢 never reached the word model. Syllables are counted by keys instead.
    const size_t keys = static_cast<size_t>(std::count_if(in.begin(), in.end(), [](char ch) { return ch != '\''; }));
    groups = keys / keys_per_syllable;
    consonants_only = false;
  }
  // Initials and short abbreviations (zjqa, zdky) keep Rime's dictionary order, unless t9/initials_choices asks for
  // the computed score there too.
  const bool initials = consonants_only && !keys_per_syllable && initials_choices > 0 && T9InitialsOnly(in);
  if (ngram && (initials || (!consonants_only && groups >= 2))) {
    // Substring -> model word id, kept across keys (consecutive n-bests share most substrings).
    thread_local std::unordered_map<string, int32_t> ids;
    thread_local const T9NgramModel* ids_model = nullptr;
    if (ids_model != ngram || ids.size() > 65536) { ids.clear(); ids_model = ngram; }
    auto word_id = [&](const string& word) {
      auto found = ids.find(word);
      if (found != ids.end()) return found->second;
      const int32_t id = ngram->Id(word);
      ids.emplace(word, id);
      return id;
    };
    // ln P(text): summed over its splits into model words (words up to 8 characters) under the
    // bigram/trigram chain, so 被嫌弃了 and 被掀起了 compare as text whatever words Rime used; plus the
    // sentence-position rules Rime applied while making it (吧 not first, 被 not last). A small beam of
    // last-word states per position carries the chain. A single unigram-chosen split read 他也会来的 as
    // 他也|会|来|的 (-26.4) against 他也|回来|的 (-25.4); its best split 他|也会|来|的 (-20.75) still trails
    // 他也|回来的 (-20.69), but the text's other readings add up (-20.56 against -20.67).
    auto score_with = [&](const Sentence& sentence, const T9StartState& begin) {
      const string& text = sentence.text();
      vector<size_t> at{0};
      for (size_t i = 0; i < text.size();) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
        at.push_back(std::min(i, text.size()));
      }
      const size_t n = at.size() - 1;
      // The word model has no Latin letters, so a mixed word (B站, C盘, AI) would be scored as an unseen
      // letter and the sentence lose to any Han reading (不站上面的视频). Such a word is scored once whole, by
      // its dictionary weight (ln of its frequency, as Rime weighs it) brought to the model's scale, besides the
      // splits of its text. The two scales differ by about this much: over the 305,851 base.dict words (weight
      // ≥ 20) the model has, ln P(word) − Rime's ln(weight / 1e8) has median −3.75 (p25 −4.67, p75 −2.41).
      // That is a word's frequency alone; the Han words around it are scored after the words before them, which
      // in chat raises a word by about kInContext over its frequency (ln P(word | the two words before) − ln P(word)
      // over the fixture chat texts and sentences, 393 words: median 2.10, mean 2.25). Without it a mixed word lost
      // to readings the model knows only as pieces (我上班站看了 over 我上B站看了, 帮我拍一下这张图 over 帮我P一下这张图).
      constexpr double kInContext = 2.1;
      constexpr double kDictionaryToModel = -3.75 + kInContext;
      struct Whole { size_t start, end; double weight; };
      vector<Whole> wholes;
      {
        size_t byte = 0;
        for (const auto& word : sentence.components()) {
          const size_t from = byte;
          byte += word.text.size();
          const bool has_latin = std::any_of(word.text.begin(), word.text.end(),
                                             [](char ch) { return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z'); });
          const auto first = std::lower_bound(at.begin(), at.end(), from);
          const auto last = std::lower_bound(at.begin(), at.end(), byte);
          if (first == at.end() || last == at.end() || *first != from || *last != byte) continue;
          const size_t char_start = static_cast<size_t>(first - at.begin());
          const size_t char_end = static_cast<size_t>(last - at.begin());
          if (!has_latin) {
            if (char_end - char_start < 2 || word_id(word.text) != ::T9NgramModel::kUnseen) continue;
            if (word.commit_count <= 0 && word.weight < -13.5) continue;
          }
          wholes.push_back({char_start, char_end, word.weight + kDictionaryToModel});
        }
      }
      struct State { double value; int32_t prev2, prev1; bool started; };
      constexpr size_t kStates = 4;
      auto log_add = [](double a, double b) {
        if (!std::isfinite(a)) return b;
        if (!std::isfinite(b)) return a;
        return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
      };
      // Where the chain begins (see T9StartState): a sentence start, or the two words before the composition.
      // The states after a character depend only on the text up to it (and on the model, the start rule and the two
      // words the chain begins with), and the sentences of one n-best, and of the next key's, mostly begin alike.
      // They are kept by prefix and a sentence starts from its longest prefix kept: the same states and the same sum,
      // without working them out again for every sentence. A sentence with a mixed word scored whole is worked out on
      // its own. The two beginnings are scored one after the other when the history is weighed, and one's states do
      // not serve the other, so each keeps its own table; the table of a history belongs to that history alone (the
      // words before the composition are others next time), the one without it to the model and the start rule, as
      // before.
      thread_local std::unordered_map<string, vector<State>> kept[2];
      thread_local const T9NgramModel* kept_model = nullptr;
      thread_local bool kept_start = false;
      thread_local uint64_t kept_personal_gen = 0;
      thread_local T9StartState kept_begin{-1, -1, false};
      auto& cache = kept[begin.started ? 1 : 0];
      if (kept_model != ngram || kept_start != ngram_sentence_start || kept_personal_gen != personal_gen) {
        kept[0].clear();
        kept[1].clear();
        kept_model = ngram;
        kept_start = ngram_sentence_start;
        kept_personal_gen = personal_gen;
        kept_begin = begin;
      } else if (begin.started && (kept_begin.prev2 != begin.prev2 || kept_begin.prev1 != begin.prev1)) {
        kept[1].clear();
        kept_begin = begin;
      }
      if (cache.size() > 2048) cache.clear();
      const bool keep = wholes.empty();
      vector<vector<State>> states(n + 1);
      states[0].push_back({0, begin.prev2, begin.prev1, begin.started});
      size_t first = 1;
      string prefix;
      for (; keep && first <= n; ++first) {
        prefix.assign(text, 0, at[first]);
        const auto known = cache.find(prefix);
        if (known == cache.end()) break;
        states[first] = known->second;
      }
      for (size_t end = first; end <= n; ++end) {
        auto& here = states[end];
        for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
          if (states[start].empty()) continue;
          const string sub = text.substr(at[start], at[end] - at[start]);
          const int32_t id = word_id(sub);
          const auto whole = id == ::T9NgramModel::kUnseen
              ? std::find_if(wholes.begin(), wholes.end(), [&](const Whole& w) { return w.start == start && w.end == end; })
              : wholes.end();
          if (id == ::T9NgramModel::kUnseen && end - start > 1 && whole == wholes.end()) continue;
          // A split that is exactly one of the words the user commits often gains a part of its count
          // (0.65 * ln(1 + count), at most 2.0): 额度 over 恶毒 for someone who keeps typing 额度. The bonus belongs to
          // the split, not to the state, so it is added to each transition that takes it.
          double personal_word_boost = 0.0;
          if (!personal_counts.empty() && end - start >= 2 && end - start <= 4) {
            const auto found = personal_counts.find(sub);
            if (found != personal_counts.end()) personal_word_boost = PersonalWordBonus(found->second);
          }
          for (const State& from : states[start]) {
            const double value = from.value + personal_word_boost + (whole != wholes.end() ? whole->weight : from.started
                ? ngram->LogProb3(from.prev2, from.prev1, id) : ngram->Start(id, ngram_sentence_start));
            const State next{value, from.started ? from.prev1 : begin.prev2, id, true};
            // One state per last word (it decides the next transition), the best kStates kept.
            auto same = std::find_if(here.begin(), here.end(), [&](const State& s) { return s.prev1 == id; });
            if (same != here.end()) {
              const double sum = log_add(same->value, value);
              if (value > same->value) *same = next;
              same->value = sum;
              continue;
            }
            if (here.size() < kStates) { here.push_back(next); continue; }
            auto worst = std::min_element(here.begin(), here.end(),
                                          [](const State& a, const State& b) { return a.value < b.value; });
            if (value > worst->value) *worst = next;
          }
        }
        if (keep) {
          prefix.assign(text, 0, at[end]);
          cache.emplace(prefix, here);
        }
      }
      double total = -std::numeric_limits<double>::infinity();
      for (const State& s : states[n])
        total = log_add(total, s.value + (eos_weight > 0 && s.started
                                              ? eos_weight * ngram->LogProb3(s.prev2, s.prev1, ngram->Eos()) : 0.0));
      const auto& words = sentence.components();
      if (!words.empty() && poet) {
        total += poet->PositionAdjust(words.front().text, true, words.size() == 1);
        if (words.size() > 1) total += poet->PositionAdjust(words.back().text, false, true);
      }
      return total;
    };
    // The language model score: S0 starts the chain as a sentence does, S1 after `history`. The history weighs in
    // continuously on every candidate, S0 + context_weight * (S1 - S0), so a sentence that is second under both
    // beginnings can still lead once they are blended. Weight 1 is S1 alone (skipping S0, whose fused value is the
    // same without the rounding); 0 or no usable history is S0 alone, byte for byte the scoring there was before.
    auto score = [&](const Sentence& sentence) {
      if (!history.started || context_weight <= 0.0) return score_with(sentence, begin);
      if (context_weight == 1.0) return score_with(sentence, history);
      const double s0 = score_with(sentence, begin);
      const double s1 = score_with(sentence, history);
      return s0 + context_weight * (s1 - s0);
    };
    if (initials) {
      // Initials only (2026-11-13): whole dictionary words and sentences made of words are ordered by the same
      // computed score as full input, so a common combination (wmjs 我们就是, xydj 需要多久) leads a rarer dictionary
      // word (文明建设, 需要大家) by its frequency and nothing else. The translator added the leading whole words as
      // one-word sentences. Corrected readings stay out, as for full input.
      deque<an<Sentence>> pool;
      std::set<string> seen;
      for (const auto& sentence : *sentences)
        if (!corrected(sentence) && seen.insert(sentence->text()).second) pool.push_back(sentence);
      vector<std::pair<double, an<Sentence>>> ranked;
      for (const auto& sentence : pool)
        ranked.emplace_back(score(*sentence) + rime_weight * sentence->weight(), sentence);
      if (ranked.empty()) { sentences->clear(); sentences->push_back(chosen); return; }
      // The first choice of the old order (the dictionary's first word, or Rime's first sentence when no word has
      // these initials) keeps its place unless another candidate's score is higher by the margin: near a tie the
      // dictionary count and the word model disagree both ways (jyb 进一步 / 加油吧), and a word that was right
      // must not move for that.
      const string kept = initials_first.empty() ? ranked.front().second->text() : initials_first;
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      if (initials_margin > 0 && ranked.front().second->text() != kept) {
        const auto first = std::find_if(ranked.begin(), ranked.end(),
                                        [&](const auto& item) { return item.second->text() == kept; });
        if (first != ranked.end() && ranked.front().first - first->first < initials_margin)
          std::rotate(ranked.begin(), first, first + 1);
      }
      sentences->clear();
      for (const auto& item : ranked) {
        if (sentences->size() >= static_cast<size_t>(initials_choices)) break;
        sentences->push_back(item.second);
      }
      return;
    }
    // A typo correction never wins on the word model alone. Corrected sentences would also take
    // n-best places from typed readings (qunawanle lost 你去哪玩了 to 你去哪完了 once swapped letters
    // were corrections), so the choice is among sentences made from the same graph without
    // corrected words: the typed n-best, made again when corrections left two typed sentences or
    // fewer (rebuilding whenever one place was taken cost a per-key p95 of +3.5%, this +1.6%).
    // A sentence pays `near_penalty` for each word that is only the second dictionary word of its letters
    // (translator/sentence_near_homophone_margin lets those into the sentence graph: 充了 beside 冲了, 我妈 beside
    // 我吗). The dictionary's first word keeps its place unless the word model prefers the other by more than that.
    auto near_words = [](const Sentence& sentence) {
      const auto& words = sentence.components();
      return std::count_if(words.begin(), words.end(), [](const DictEntry& word) { return word.near_homophone; });
    };
    // The penalty is a guard against a clearly rarer second word. When the graph shows the two dictionary
    // weights nearly tied (ln gap below 1.5; e.g. 眼瞎 43977 and 眼下 39779 differ by only 0.10), the dictionary
    // leaves the choice to the word model, so the penalty tapers down to a fifth at a zero gap instead of
    // overriding the model with the full 3.0. A gap of 1.5 or more keeps the full penalty. Without the graph
    // the plain count stands, as before.
    auto effective_near_penalty = [&](const Sentence& sentence) -> double {
      if (!(near_penalty > 0)) return 0.0;
      if (!sentence_graph) return near_penalty * near_words(sentence);
      const auto& words = sentence.components();
      const auto& lengths = sentence.word_lengths();
      if (words.size() != lengths.size()) return near_penalty * near_words(sentence);
      double penalty = 0.0;
      size_t from = 0;
      for (size_t i = 0; i < words.size(); ++i) {
        const size_t to = from + lengths[i];
        if (words[i].near_homophone) {
          double base = near_penalty;
          const auto row = sentence_graph->find(static_cast<int>(from));
          if (row != sentence_graph->end()) {
            const auto bucket = row->second.find(static_cast<int>(to));
            if (bucket != row->second.end()) {
              double top_weight = -std::numeric_limits<double>::infinity();
              for (const auto& entry : bucket->second) {
                if (entry->near_homophone) continue;
                if (q.enable_correction && q.IsCorrection(entry->code, to, from)) continue;
                if (entry->weight > top_weight) top_weight = entry->weight;
              }
              if (std::isfinite(top_weight)) {
                const double gap = std::max(0.0, top_weight - words[i].weight);
                if (gap < 1.5) base = near_penalty * (0.20 + 0.80 * (gap / 1.5));
              }
            }
          }
          penalty += base;
        }
        from = to;
      }
      return penalty;
    };
    // Selection evidence (t9/selection_bias): the words the user picked over the first candidate in the same context.
    // The rows of this scheme's selection group are gathered once (every word of every sentence asks), and each word of
    // a sentence asks about the three Han characters right before it: inside the sentence, or for the first word the
    // text the host held before the composition. The sum is capped at the single-side bias, so a sentence full of such
    // words still cannot outweigh a clear difference of the word model. It is part of `total`, so the typed choice, the
    // built sentences and the correction margins all read one and the same number.
    const vector<const ContextPairRecord*> selection_rows =
        selection_bias_on ? SelectionRowsOf(pair_records, pair_schema_group) : vector<const ContextPairRecord*>();
    const int64_t selection_now_ms = selection_rows.empty() ? 0 : NowEpochMs();
    auto selection_bias = [&](const Sentence& sentence) {
      if (selection_rows.empty()) return 0.0;
      const string& text = sentence.text();
      double sum = 0.0;
      size_t byte = 0;
      bool first = true;
      for (const auto& word : sentence.components()) {
        const size_t from = byte;
        byte += word.text.size();
        const bool at_start = first;
        first = false;
        if (word.text.empty()) continue;
        string left;
        if (at_start) {
          left = host_left;
        } else {
          for (size_t i = from; i > 0 && left.size() < 9;) {
            auto at = text.begin() + static_cast<std::ptrdiff_t>(i);
            utf8::unchecked::prior(at);
            const size_t begin = static_cast<size_t>(at - text.begin());
            const string ch = text.substr(begin, i - begin);
            // The window stops at the first character that is not a single Han character, as the row was written.
            if (!IsSingleHanChar(ch)) break;
            left.insert(0, ch);
            i = begin;
          }
        }
        if (left.empty()) continue;
        sum += EvalSelectionBias(selection_rows, left, word.text, selection_now_ms);
        if (sum >= kSelectionBiasCap) return kSelectionBiasCap;
      }
      return sum;
    };
    // CyIME (learned_evidence.h): a learned word's picks raised its dictionary weight by evidence_bonus. The word
    // model scores the text by its own estimate and knows nothing of the picks, so a share of the bonus is added for
    // every learned word the model has (t9/learned_evidence_share; a word the model lacks is scored by its dictionary
    // weight above, picks included). That is all a learned word gets in the choice of the sentence. The model scores
    // the text whatever its reading, so the bonus is measured from the likelier of the dictionary's weight for this
    // reading and the model's own ln P of the text (LearnedTextBonus).
    const double learned_share = q.translator ? q.translator->learned_evidence_share() : 0.0;
    const double learned_prior = q.translator && q.translator->user_dict()
        ? q.translator->user_dict()->evidence_prior() : 0.0;
    auto learned_bonus = [&](const Sentence& sentence) {
      double bonus = 0;
      if (learned_share > 0 && learned_prior > 0)
        for (const auto& word : sentence.components()) {
          if (!(word.evidence_bonus > 0)) continue;
          const int32_t id = word_id(word.text);
          if (id == ::T9NgramModel::kUnseen) continue;
          bonus += cyime::LearnedTextBonus(word.evidence_bonus, word.evidence / learned_prior,
                                           ngram->LogProb(::T9NgramModel::kUnseen, id));
        }
      return bonus;
    };
    auto total = [&](const Sentence& sentence) {
      return score(sentence) + rime_weight * sentence.weight() - effective_near_penalty(sentence) +
             selection_bias(sentence) + learned_share * learned_bonus(sentence);
    };
    deque<an<Sentence>> pool;
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) pool.push_back(sentence);
    // Sentences through a second dictionary word come on top of the n-best, so they do not count here.
    const auto typed = std::count_if(pool.begin(), pool.end(), [&](const auto& s) { return !near_words(*s); });
    if (typed <= 2 && pool.size() < sentences->size() && sentence_graph && poet) {
      // Spans holding no corrected syllable keep all their words without looking at each one.
      vector<std::pair<size_t, size_t>> corrected_edges;
      for (const auto& from : q.syllables.edges)
        for (const auto& to : from.second)
          for (const auto& spelling : to.second)
            if (spelling.second.is_correction) { corrected_edges.emplace_back(from.first, to.first); break; }
      WordGraph typed;
      for (const auto& from : *sentence_graph)
        for (const auto& to : from.second) {
          const bool clean = std::none_of(corrected_edges.begin(), corrected_edges.end(), [&](const auto& edge) {
            return edge.first >= from.first && edge.second <= to.first;
          });
          auto& bucket = typed[from.first][to.first];
          if (clean) { bucket = to.second; continue; }
          for (const auto& entry : to.second)
            if (!q.IsCorrection(entry->code, to.first, from.first)) bucket.push_back(entry);
        }
      auto remade = poet->MakeSentences(typed, q.syllables.interpreted_length,
                                        q.translator->GetPrecedingText(q.start), max_sentences, cutoff);
      for (auto& sentence : remade) {
        sentence->Offset(q.start);
        sentence->set_syllabifier(q.syllabifier);
      }
      if (exact_sentence && !corrected(exact_sentence)) remade.push_front(exact_sentence);
      if (!remade.empty()) pool = std::move(remade);
    }
    double chosen_score = -std::numeric_limits<double>::infinity();
    // The typed choice is made without the sentences through a second dictionary word, and the corrections below
    // are judged against it as before; the best of those sentences takes the first place only at the end, when
    // no correction did and its score, penalty paid, is still the higher one.
    an<Sentence> near_choice;
    double near_score = -std::numeric_limits<double>::infinity();
    vector<std::pair<double, an<Sentence>>> ranked;
    // 2026-11-29: a sentence read through a fuzzy spelling (模糊音) is chosen only when no sentence reads the letters as
    // typed; otherwise the typed choice leads and the best fuzzy one follows it when it scored higher
    // (xianglingyun: 向凌云, then 像林允). A person who typed the letters right gets what they typed first.
    const bool plain = std::any_of(pool.begin(), pool.end(), [](const auto& s) { return !s->fuzzy_spelling(); });
    for (const auto& sentence : pool) {
      const double value = total(*sentence);
      if (runners_up) ranked.emplace_back(value, sentence);
      if (plain && sentence->fuzzy_spelling()) {
        if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
        continue;
      }
      if (near_words(*sentence)) {
        if (value > near_score) { near_score = value; near_choice = sentence; }
        continue;
      }
      if (value > chosen_score) { chosen_score = value; chosen = sentence; }
    }
    // `built` (t9/model_sentences): whole sentences the caller built with the word model. They are not made from
    // this graph, so they stand beside the pool as the sentences through a second dictionary word do: each word the
    // caller marked pays `near_penalty`, and the best one leads only at the end, the typed choice after it.
    // `built_rime_weight` weighs Rime's own sentence weights into this comparison alone (the typed choice above is
    // made without it).
    // A sentence through a second dictionary word that led while keys arrived (it beats the typed choice) and loses
    // the first place to a built one follows it, before the typed choice: what was first before the pause stays in
    // the menu, second. Not when the built one (or the typed choice) is the same text in other words.
    an<Sentence> near_led;
    // `built_fuzzy` (beside `built`, t9/model_sentences_fuzzy_penalty): how many syllables of each built sentence are
    // read only through a fuzzy spelling (模糊音); each costs `fuzzy_penalty`. Such a sentence guesses that the letters
    // were spelt with an accent: when one leads, the sentence that leads without them (what the comparison chose before
    // they joined) follows it, so a sentence typed right stays in the menu.
    an<Sentence> typed_led;
    if (built) {
      if (near_choice && near_score > chosen_score) near_led = near_choice;
      an<Sentence> typed_choice = near_choice;
      double typed_score = near_score;
      for (size_t i = 0; i < built->size(); ++i) {
        const auto& sentence = (*built)[i];
        const int fuzzy = built_fuzzy && i < built_fuzzy->size() ? (*built_fuzzy)[i] : 0;
        const double value = total(*sentence) + built_rime_weight * (sentence->weight() - chosen->weight()) -
                             fuzzy * fuzzy_penalty;
        if (runners_up) ranked.emplace_back(value, sentence);
        // 2026-11-29: a built sentence read through a fuzzy spelling does not lead either when a sentence reads the
        // letters as typed; it may follow the typed choice, as the fuzzy ones of the pool do (biedianwoha: 别点我发
        // through h/f led).
        if (fuzzy && plain) {
          if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
          continue;
        }
        if (value > near_score) { near_score = value; near_choice = sentence; }
        if (!fuzzy && value > typed_score) { typed_score = value; typed_choice = sentence; }
      }
      if (typed_choice && typed_choice != near_choice && typed_score > chosen_score &&
          typed_choice->text() != near_choice->text() && typed_choice->text() != chosen->text())
        typed_led = typed_choice;
      if (near_led && (near_led == near_choice || near_led->text() == near_choice->text() ||
                       near_led->text() == chosen->text() || (typed_led && near_led->text() == typed_led->text())))
        near_led.reset();
    }
    // All-layout post-pause Neural KV Reranking over clean, exact-typed whole sentences (pool + built).
    // Preserves user-learned entries (commit_count > 0) and never lets fuzzy or typo-corrected readings jump exact ones.
    if (T9RefiningSentences() && kv_opts && !kv_opts->model.empty() && T9UsesKvScorer(kv_opts->model)) {
      const an<Sentence> incumbent = (near_choice && near_score > chosen_score) ? near_choice : chosen;
      const double incumbent_score = (near_choice && near_score > chosen_score) ? near_score : chosen_score;
      auto kv_ok = [&](const an<Sentence>& s) {
        if (!s || s->fuzzy_spelling()) return false;
        const auto nchars = utf8::distance(s->text().begin(), s->text().end());
        const int min_c = std::max(4, kv_opts->min_syllables);
        if (nchars < min_c || nchars > 36) return false;
        if (nchars == 4 && s->components().size() < 2) return false;
        // A sentence with a learned word was kept from the sentence model ("preserves user-learned entries"): with
        // his dictionary that was 106 of 545 sentences the model could have corrected, and most of the 37 first
        // choices lost. With t9/learned_evidence_prior the picks are in the score the model's gain is added to.
        const bool learned_out = !(q.translator && q.translator->learned_evidence());
        return std::none_of(s->components().begin(), s->components().end(), [&](const DictEntry& w) {
          return (learned_out && w.commit_count > 0) || w.IsPredictiveMatch();
        });
      };
      if (kv_ok(incumbent) && std::isfinite(incumbent_score)) {
        struct Cand { double eng_score; an<Sentence> sent; bool from_near; };
        vector<Cand> cands;
        std::set<string> seen_txt;
        cands.push_back({incumbent_score, incumbent, incumbent == near_choice});
        seen_txt.insert(incumbent->text());

        vector<Cand> others;
        for (const auto& s : pool) {
          if (plain && s->fuzzy_spelling()) continue;
          if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
          others.push_back({total(*s), s, near_words(*s) > 0});
        }
        if (built) {
          for (size_t i = 0; i < built->size(); ++i) {
            const int fz = (built_fuzzy && i < built_fuzzy->size()) ? (*built_fuzzy)[i] : 0;
            if (fz && plain) continue;
            const auto& s = (*built)[i];
            if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
            const double val = total(*s) + built_rime_weight * (s->weight() - chosen->weight()) - fz * fuzzy_penalty;
            others.push_back({val, s, true});
          }
        }
        std::stable_sort(others.begin(), others.end(), [](const Cand& a, const Cand& b) {
          return a.eng_score > b.eng_score;
        });
        const size_t cap = static_cast<size_t>(std::max(2, std::min(28, kv_opts->max_candidates)));
        for (size_t i = 0; i < others.size() && cands.size() < cap; ++i) {
          cands.push_back(std::move(others[i]));
        }
        if (cands.size() >= 2) {
          vector<string> texts;
          texts.reserve(cands.size());
          for (const auto& c : cands) texts.push_back(c.sent->text());
          vector<double> neural;
          const string kv_ctx = kv_opts->use_context ? left_context : string();
          if (T9ScoreSentencesSync(kv_opts->model, kv_ctx, texts, &neural) &&
              neural.size() == cands.size() && std::isfinite(neural[0])) {
            size_t win = 0;
            double best_gain = kv_opts->margin;
            for (size_t j = 1; j < cands.size(); ++j) {
              if (!std::isfinite(neural[j])) continue;
              const double gain = (cands[j].eng_score - cands[0].eng_score) +
                                  kv_opts->weight * (neural[j] - neural[0]);
              if (gain > best_gain) { best_gain = gain; win = j; }
            }
            if (win > 0) {
              // Promote KV winner into near_choice slot so existing incumbent remains runner-up behind it!
              near_choice = cands[win].sent;
              near_score = chosen_score + best_gain + 1e-3;
              if (incumbent != chosen && incumbent->text() != near_choice->text() && incumbent->text() != chosen->text()) {
                near_led = incumbent;
              }
            }
            if (runners_up) {
              for (auto& rk : ranked) {
                for (size_t j = 0; j < cands.size(); ++j) {
                  if (std::isfinite(neural[j]) && rk.second->text() == cands[j].sent->text()) {
                    rk.first = cands[j].eng_score + kv_opts->weight * (neural[j] - neural[0]) +
                               (j == win && win > 0 ? 50.0 : 0.0);
                    break;
                  }
                }
              }
            }
          }
        }
      }
    }
    if (fuzzy_choice && !(fuzzy_score > std::max(chosen_score, near_score))) fuzzy_choice.reset();
    if (runners_up) {
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      runners_up->clear();
      for (const auto& item : ranked) runners_up->emplace_back(ranked.front().first - item.first, item.second);
    }
    // With stray initials (Syllabifier::MarkStrayInitials) the typed reading stands only through initials weighed as
    // slips, so the corrected n-best is chosen by the word model too and leads (清晨 over 清真 in 是清晨的一杯).
    if (q.syllables.cyime_stray_initials && q.enable_correction && !slip_only) {
      // t9/extra_corrections_pay_margin: every correction after a sentence's first costs `slip_margin` here too.
      // Without it a sentence that also left out a letter pressed twice led for being a word shorter
      // (nizhdjia...butinghuaa: 不听话 over 不听话啊; burannixanle: 不然闲了 over 不然你惨了).
      const bool pay = slip_margin > 0 && q.translator && q.translator->extra_corrections_pay_margin();
      an<Sentence> fixed;
      double fixed_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        double value = total(*sentence);
        if (pay) {
          const string marks = sentence->correction_marks();
          value -= slip_margin * (std::max<std::ptrdiff_t>(0, std::count(marks.begin(), marks.end(), '=') - 1) +
                                  (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0));
        }
        if (value > fixed_score) { fixed_score = value; fixed = sentence; }
      }
      // t9/stray_correction_margin (ln units, on the scheme's own translator): the corrected sentence leads only when
      // its score beats the typed choice's by this much. A word typed by its initials inside a sentence of full pinyin
      // also leaves stray initials, and the corrected reading of them led it whatever the word model said. Unset: the
      // corrected sentence always leads, as before.
      const double margin = q.translator ? q.translator->stray_correction_margin()
                                         : -std::numeric_limits<double>::infinity();
      if (stray_decided && std::isfinite(margin)) *stray_decided = true;
      if (fixed && fixed_score > chosen_score + margin) {
        sentences->clear();
        sentences->push_back(fixed);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip in the last syllable (nihso, jintisn, xiexir, nihap): the typed letters only read as abbreviations
    // (你受, 近体是你, 歇息人), which MarkStrayInitials leaves alone because the last syllable may still be typed.
    // The corrected sentence leads when the typed letters cannot be read in full, its corrections are all in a
    // last word of three letters or more, and it beats the typed choice by `tail_correction_margin`
    // (t9/tail_correction_margin, ln units; 0 keeps the typed reading first as before). The typed choice follows.
    if (tail_correction_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen) &&
        !TypedReadsInFull(q.syllables)) {
      an<Sentence> tail;
      double tail_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || !CorrectedOnlyAtTail(q, *sentence)) continue;
        const double value = total(*sentence);
        if (value > tail_score) { tail_score = value; tail = sentence; }
      }
      if (tail && tail_score > chosen_score + tail_correction_margin) {
        sentences->clear();
        sentences->push_back(tail);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip anywhere in a sentence (2026-11-13, nichifanoema: 你吃饭哦饿吗 led 你吃饭了吗). Pinyin is dense, so the
    // letters of a slip nearly always still read as something and the typed reading kept the first place whatever it
    // said. A corrected sentence among Rime's n-best now leads when the word model finds it more likely than the
    // typed choice by `slip_margin` for every corrected syllable (t9/slip_correction_margin, ln units; 0: off).
    // The typed choice follows.
    // 2026-11-29: the correction is weighed against the typed sentence nearest to it, not only against the typed
    // choice of the n-best. The n-best is made from each span's first dictionary words, so the sentence the letters
    // spell as typed was often missing, and a correction then beat a typed choice that was nonsense (nageshunimaidaoleba:
    // 那个是你买到了吧 corrects shu to shi; the typed choice was 那个数你买倒了吧, 那个书你买到了吧 never made). Before a
    // correction leads, each of its runs of corrected words is replaced by typed words over the same letters (one
    // word or two); the best such sentence joins the typed choice, and the correction leads only if it still wins by
    // the margin. A correctly typed sentence keeps the first place and a slip is still corrected, without trading one
    // for the other.
    if (slip_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen)) {
      auto slips_of = [&](const an<Sentence>& sentence) {
        const string marks = sentence->correction_marks();
        return std::max<std::ptrdiff_t>(1, std::count(marks.begin(), marks.end(), '=')) +
               (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0);
      };
      const bool chosen_fuzzy = needs_fuzzy(chosen);
      const int64_t pair_now_ms = NowEpochMs();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || total(*sentence) - slip_margin * slips_of(sentence) <= chosen_score) continue;
        for (const auto& typed : TypedCounterparts(q, *sentence, sentence_graph)) {
          if (corrected(typed) || (!chosen_fuzzy && needs_fuzzy(typed))) continue;
          const double value =
              total(*typed) + EvalVariantPairBias(*typed, *sentence, pair_records, pair_schema_group, pair_now_ms);
          if (value > chosen_score) { chosen_score = value; chosen = typed; }
        }
      }
      // 2026-12-14 (14 keys, tablet gi7): a corrected sentence that does not lead by the margin was dropped from the
      // menu altogether, so a slip onto the key above, below or beside was lost even in the expanded candidates
      // (4,812 one-slip sentences of tune-1127 with the measured keys: the target nowhere in the first 30 for 44%).
      // The best of them now follows the typed choice instead; the typed choice still leads. Same sentences, same
      // scores, nothing more is built: one-slip target in the first 5 55.9% -> 62.7%, typed right unchanged
      // (first 74.5%, first 5 77.8%), cloud per key median 2.35 -> 2.40 ms, p90 13.9 -> 14.0 ms.
      // 14 keys only (slip_only): with 26 keys it put a wrong sentence second behind a correctly typed one
      // (今天晚上有空吗, then 今天晚上有龙马: 184 of 1,410 lexicon regression rows, none of them better for it).
      an<Sentence> fixed;
      double fixed_score = chosen_score;
      double kept_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        const double value = total(*sentence) - slip_margin * slips_of(sentence);
        if (value > fixed_score) { fixed_score = value; fixed = sentence; }
        if (slip_only && value > kept_score) { kept_score = value; kept_fix = sentence; }
      }
      if (fixed) {
        sentences->clear();
        sentences->push_back(fixed);
        sentences->push_back(chosen);
        return;
      }
    }
    if (near_choice && near_score > chosen_score) {
      sentences->clear();
      sentences->push_back(near_choice);
      if (typed_led) sentences->push_back(typed_led);
      if (near_led) sentences->push_back(near_led);
      sentences->push_back(chosen);
      if (fuzzy_choice && fuzzy_choice->text() != chosen->text() && fuzzy_choice->text() != near_choice->text())
        sentences->push_back(fuzzy_choice);
      if (kept_fix && kept_fix->text() != chosen->text() && kept_fix->text() != near_choice->text())
        sentences->push_back(kept_fix);
      return;
    }
  }
  sentences->clear();
  sentences->push_back(chosen);
  if (fuzzy_choice && fuzzy_choice->text() != chosen->text())
    sentences->push_back(fuzzy_choice);
  if (rime_best && rime_best != chosen && corrected(rime_best)) sentences->push_back(rime_best);
  if (kept_fix && kept_fix != rime_best && kept_fix->text() != chosen->text()) sentences->push_back(kept_fix);
}

}  // namespace

void T9RescoreSentences(const T9ScriptQuery& q, const T9NgramModel* ngram, bool ngram_sentence_start,
                        const string& left_context, bool left_context_on, bool selection_bias_on,
                        double context_weight,
                        size_t keys_per_syllable, double rime_weight, double tail_correction_margin,
                        double slip_margin, int initials_choices, double initials_margin,
                        const string& initials_first, double near_penalty, Poet* poet,
                        const WordGraph* sentence_graph, int max_sentences, double cutoff,
                        const an<Sentence>& exact_sentence, const an<Sentence>& rime_best,
                        deque<an<Sentence>>* sentences, bool slip_only,
                        vector<std::pair<double, an<Sentence>>>* runners_up,
                        const deque<an<Sentence>>* built, double built_rime_weight, bool* stray_decided,
                        const vector<int>* built_fuzzy, double fuzzy_penalty,
                        const T9KvRescoreOptions* kv_opts, double eos_weight) {
  // A sentence start is where every sentence began before the history existed: the same root state the chain used to
  // put at position 0 (last word of the run built as sent, or unknown when the schema does not ask for it).
  const int32_t first_word_start = ngram_sentence_start ? (ngram ? ngram->Bos() : ::T9NgramModel::kUnseen)
                                                       : ::T9NgramModel::kUnseen;
  const T9StartState none{first_word_start, first_word_start, false};
  // At the beginning of the input the host's left context alone. After any of the input (q.start > 0) the composition
  // already has words committed before the sentence, its real immediate preceding text: T9SentenceLeftContext puts
  // them after the host's text, in order, before the last 16 Han characters are read; q.start == 0 adds nothing, so
  // text already on screen is never counted twice.
  const T9StartState start =
      left_context_on ? T9LeftContextStart(ngram, T9SentenceLeftContext(q, left_context), ngram_sentence_start) : none;
  // Selection evidence (t9/selection_bias) is matched against the text before the composition, so it needs the same
  // history this function is already given: with either switch off, or a sentence that does not start at the beginning
  // of the input, it is never looked at.
  const bool selection_bias = selection_bias_on && left_context_on && q.start == 0;
  const string host_left = selection_bias ? T9LeftContextTail(left_context) : string();
  // One pass scores every candidate under both beginnings (see T9RescoreSentencesWith). Without a usable history
  // or with the weight at 0, `start` is the sentence-start state and `none` is used alone, so every exit below runs
  // the same code on the same numbers as before.
  T9RescoreSentencesWith(q, ngram, ngram_sentence_start, none, start, context_weight, selection_bias, host_left,
                         keys_per_syllable, rime_weight, tail_correction_margin, slip_margin, initials_choices,
                         initials_margin, initials_first, near_penalty, poet, sentence_graph, max_sentences, cutoff,
                         exact_sentence, rime_best, sentences, slip_only, runners_up, built, built_rime_weight,
                         stray_decided, built_fuzzy, fuzzy_penalty, left_context, kv_opts, eos_weight);
}

// Whole-word selection evidence (t9/selection_bias) for the whole-word menu (candidate_policy.cc PreferHomophone):
// `words` are the candidate words of one menu, `left_context` the engine's raw left context ("\x1e" + the Han text
// before the composition) and `schema_group` "dp" or "full". The result holds one bias per word in the order of
// `words`, 0 where nothing matches. The snapshot, the `:sel` row filter and the last three Han characters before the
// composition are taken once per call, and each row is then matched against every word, with the whole-word
// parameters (see the constants above): one confirmation counts, smoothing 0.5, strength 1.5, no cap. Nothing to read
// (no usable context, empty table, no row of the group) returns all zeros without scanning the words.
vector<double> T9WordSelectionBiases(const string& left_context, const vector<string>& words,
                                     const string& schema_group) {
  vector<double> biases(words.size(), 0.0);
  if (words.empty() || schema_group.empty()) return biases;
  thread_local vector<ContextPairRecord> pair_records;
  thread_local uint64_t pair_gen = 0;
  PersonalContextPairStore::Instance().SyncSnapshot(pair_records, pair_gen);
  if (pair_records.empty()) return biases;
  const string left = T9LeftContextTail(left_context);
  if (left.empty()) return biases;
  const vector<const ContextPairRecord*> rows = SelectionRowsOf(pair_records, schema_group);
  if (rows.empty()) return biases;
  const int64_t now_ms = NowEpochMs();
  for (size_t i = 0; i < words.size(); ++i) {
    if (words[i].empty()) continue;
    biases[i] = EvalSelectionBiasWith(rows, left, words[i], now_ms, kWordSelectionMinSessions, kWordSelectionSmooth,
                                      kWordSelectionStrength, kWordSelectionBiasCap);
  }
  return biases;
}

namespace {
// ln P(text) under the word model, over its best split into model words (up to 8 characters); the first word
// is not scored as a sentence start (the 14-key schema does not pass the committed text).
double T9TextLogProb(const T9NgramModel* ngram, const string& text) {
  vector<size_t> at{0};
  for (size_t i = 0; i < text.size();) {
    const unsigned char c = static_cast<unsigned char>(text[i]);
    i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
    at.push_back(std::min(i, text.size()));
  }
  const size_t n = at.size() - 1;
  struct State { double value; int32_t prev2, prev1; };
  vector<vector<State>> states(n + 1);
  constexpr size_t kStates = 4;
  for (size_t end = 1; end <= n; ++end) {
    auto& here = states[end];
    for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
      if (start && states[start].empty()) continue;
      const int32_t id = ngram->Id(text.substr(at[start], at[end] - at[start]));
      if (id == ::T9NgramModel::kUnseen && end - start > 1) continue;
      vector<State> from = start ? states[start] : vector<State>{{0, ::T9NgramModel::kUnseen, ::T9NgramModel::kUnseen}};
      for (const State& s : from) {
        const double value = s.value + (start ? ngram->LogProb3(s.prev2, s.prev1, id) : ngram->Start(id, false));
        const State next{value, s.prev1, id};
        auto same = std::find_if(here.begin(), here.end(), [&](const State& o) { return o.prev1 == id; });
        if (same != here.end()) { if (value > same->value) *same = next; continue; }
        if (here.size() < kStates) { here.push_back(next); continue; }
        auto worst = std::min_element(here.begin(), here.end(),
                                      [](const State& a, const State& b) { return a.value < b.value; });
        if (value > worst->value) *worst = next;
      }
    }
  }
  double best = -std::numeric_limits<double>::infinity();
  for (const State& s : states[n]) best = std::max(best, s.value);
  return best;
}
}  // namespace

void T9PreferMergedTailWord(const T9ScriptQuery& q, const T9NgramModel* ngram, double margin,
                            const an<DictEntry>& word, deque<an<Sentence>>* sentences) {
  if (!ngram || margin <= 0 || !word || sentences->empty()) return;
  const auto& sentence = sentences->front();
  if (sentence->text() == word->text) return;
  // 都是 -7.3 against 都啊 -15.5 goes first; 真的是 -8.2 against 真的啊 -9.6 does not (margin ln 20, the gate
  // used for other readings the letters only partly spell), nor 猪上树 against 智商啊.
  if (T9TextLogProb(ngram, word->text) <= T9TextLogProb(ngram, sentence->text()) + margin) return;
  auto first = New<Sentence>(q.translator->language());
  first->Extend(*word, q.end_of_input - q.start, word->weight);
  first->Offset(q.start);
  first->set_syllabifier(q.syllabifier);
  first->set_weight(sentence->weight());
  first->set_quality(sentence->quality());
  sentences->push_front(first);
}

}  // namespace rime
