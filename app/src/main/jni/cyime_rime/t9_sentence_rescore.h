// 26-key sentence choice (t9/sentence_rescore): Rime makes translator/max_sentences sentences as usual
// and the word model only picks which one comes first (pinyin26-word-model-20261018.md).
#ifndef CYIME_T9_SENTENCE_RESCORE_H_
#define CYIME_T9_SENTENCE_RESCORE_H_

#include <rime/common.h>
#include <rime/gear/poet.h>

#include "t9_script_query.h"

class T9NgramModel;

namespace rime {

class Sentence;

// Leaves one sentence in `sentences`: the word model's choice among Rime's n-best made without
// corrected words, followed by Rime's best when that one is a correction. `sentence_graph` is the
// word graph the n-best came from; without it no second n-best is made. `keys_per_syllable`
// (t9/rescore_keys_per_syllable) counts syllables by keys for double pinyin, whose keys say nothing
// about vowels; 0 counts the vowel groups of pinyin letters. `rime_weight` (t9/rescore_rime_weight) adds that
// share of Rime's own sentence weight to the word model's score, so the model overrules Rime's order only by a
// clear margin (youfaxyigewenti: Rime ranks 又发现一个问题 first, the model alone took 有发现一个问题).
// `tail_correction_margin` (t9/tail_correction_margin): a sentence corrected only in its last word of three letters
// or more leads when the typed letters do not read in full and it beats the typed choice by this margin (0: off).
// `slip_margin` (t9/slip_correction_margin): a corrected sentence leads a typed one that reads in full when it
// beats it by this margin for every corrected syllable (0: off).
// `slip_only` (t9/slip_whole_words, 14 keys): a corrected sentence leads only by `slip_margin`; the stray-initials
// rule below, which lets the best corrected sentence lead without any margin, is off (a key covers two letters, so
// nearly every key sequence has stray initials: 刚准确 led by 当众侮辱).
// `initials_choices` (t9/initials_choices): input typed as initials only (wmjs) used to keep the dictionary's order and
// made no sentence when a dictionary word had those initials, so a common combination the dictionary lacks or counts
// low (我们就是, 需要多久) never led. With a count above 0 the n-best (whole words and sentences alike) is ordered by
// the same score as full sentences and that many lead the menu.
// `initials_margin` (t9/initials_lead_margin): the first choice of the old order (`initials_first`, the dictionary's
// first word with these initials; Rime's first sentence when empty) stays first unless another candidate beats it by
// this margin (0: the highest score always leads).
// `runners_up` (t9/menu_sentences): the typed sentences in the order of the computed score, best first (Rime's own
// order and weights without the word model), each with how far its score is below the best one (ln units), for a
// menu that lists more than one. The caller leaves out what it already lists.
// `built` (t9/model_sentences): whole sentences the caller built with the word model, typed out in full. The best
// of them leads when its score beats the typed choice's, and the typed choice follows it. `built_rime_weight`
// (t9/model_sentences_rime_weight) adds that share of Rime's own sentence weight to both sides of this comparison
// only.
// `stray_decided`: set when the typed letters hold stray initials and the corrected sentence was weighed against the
// typed choice by t9/stray_correction_margin (whichever leads), so the caller does not put Rime's best first again.
// `built_fuzzy` (beside `built`, t9/model_sentences_fuzzy_penalty): the syllables of each built sentence read only
// through a fuzzy spelling; each costs `fuzzy_penalty`. When such a sentence leads, the one that leads without them
// follows it, before the typed choice.
// `left_context` (t9/left_context, default on): the text the host held before the composition, as the app set it on the
// engine ("\x1e" + the Han text before the cursor). Its last two model words are the first word's history: the first
// word is scored after them (LogProb3) instead of as a sentence start (Start), as the nine-key decoder already does.
// Nothing usable (no "\x1e", no Han character, no model word) leaves every sentence scored as before. The history is
// weighted continuously: every candidate gets a language model score without it (S0) and one with it (S1), and the
// fused score S = S0 + context_weight * (S1 - S0) decides the order, so all sentences are compared on one scale.
// `context_weight` (t9/context_weight, ln-free weight, default 1.0): 1 keeps the history's own score, 0.5 takes half
// of the gain it gives, 0 or a negative value scores without the history, as `left_context_on` false does.
// `selection_bias_on` (t9/selection_bias, default on, and only when the history above is used): the words the user
// picked over the first candidate in this context (the `:sel` rows) add to a sentence's score, each word matched by
// the three Han characters before it and the sum capped at 0.6 (ln units). It moves only the order of words: the
// correction rules below and t9/context_weight are untouched. Off: the score is the one without it. Whole words read
// the same rows through T9WordSelectionBiases below, on their own thresholds.
// T9InitialsOnly: every letter of `input` is a consonant (no key of it can be a whole syllable of pinyin letters).
struct T9KvRescoreOptions {
  string model;
  double weight = 1.45;
  double margin = 4.605170185988091;
  int min_syllables = 5;
  int max_candidates = 16;
  bool use_context = false;
};

bool T9InitialsOnly(const string& input);

void T9RescoreSentences(const T9ScriptQuery& q, const T9NgramModel* ngram, bool ngram_sentence_start,
                        const string& left_context, bool left_context_on, bool selection_bias_on,
                        double context_weight,
                        size_t keys_per_syllable, double rime_weight, double tail_correction_margin,
                        double slip_margin, int initials_choices, double initials_margin,
                        const string& initials_first, double near_penalty, Poet* poet,
                        const WordGraph* sentence_graph, int max_sentences, double cutoff,
                        const an<Sentence>& exact_sentence, const an<Sentence>& rime_best,
                        deque<an<Sentence>>* sentences, bool slip_only = false,
                        vector<std::pair<double, an<Sentence>>>* runners_up = nullptr,
                        const deque<an<Sentence>>* built = nullptr, double built_rime_weight = 0.0,
                        bool* stray_decided = nullptr, const vector<int>* built_fuzzy = nullptr,
                        double fuzzy_penalty = 0.0,
                        const T9KvRescoreOptions* kv_opts = nullptr, double eos_weight = 0.0);
// `eos_weight` (t9/pause_eos_weight, given only after a pause): every sentence's score also gets that weight of
// ln P(</s> | its last two words), the input being most likely typed to its end then.

// Whole-word selection evidence (t9/selection_bias, the same `:sel` rows T9RescoreSentences reads): what the user's
// own picks in the same context lend each of `words` in the whole-word menu (candidate_policy.cc, PreferHomophone), in
// ln units, in the order of `words` (`biases[i]` for `words[i]`, 0 when nothing matches). `left_context` is the
// engine's raw left context ("\x1e" + the Han text before the cursor) and `schema_group` is "dp" for double pinyin
// or "full" for full pinyin (t9/rescore_keys_per_syllable > 0 is "dp"). Matched on the last three Han characters
// before the composition, as the rows are written. The batch takes the table snapshot, filters the `:sel` rows of
// the group and extracts the context tail once per call, then lets every word ask the same rows, so a menu pays
// that once per key instead of once per candidate. The whole-word thresholds are stronger than the sentence's
// (see t9_sentence_rescore.cc): one confirmation counts, smoothing 0.5, strength 1.5, no cap, and the word must be
// the row's higher-scoring side. Without a usable context or matching rows every bias is 0.
vector<double> T9WordSelectionBiases(const string& left_context, const vector<string>& words,
                                     const string& schema_group);

// 14-key: a whole-input word read through the initial of the final merged key (都是 for DOUA, the A key read
// as s) normally follows the sentence of the typed letters (都啊). With the word model it goes first when its
// text is more likely than that sentence's by more than `margin` (ln units; t9/merged_tail_word_margin), and
// the sentence follows it. `word` is the best such whole-input word.
void T9PreferMergedTailWord(const T9ScriptQuery& q, const T9NgramModel* ngram, double margin,
                            const an<DictEntry>& word, deque<an<Sentence>>* sentences);

// Personal bilateral-context word-pair learning, kept by Kotlin in `<user_data_dir>/cyime_context_pairs.tsv` after
// confirmed sentence-edit commits: what the user changed a word into inside a sentence, with the characters around
// it. The file is UTF-8, tab separated, one row per swap, headed by a line starting with `#` (other `#` lines are
// skipped too):
//   schema  left  right  word_a  word_b  score_a  score_b  sess_a  sess_b  updated_ms  last_sess_a  last_sess_b
// `schema` is "dp" for double pinyin and "full" for full pinyin, and scores never cross the two. `left` / `right`
// hold up to three Han characters of context before and after the swap, one side may be empty. `word_a` / `word_b`
// are the two words in byte order (so the same swap is one row), whatever order the edit made them in; `score_a` /
// `score_b` weigh each side's confirmations with age, `sess_a` / `sess_b` count the sessions that confirmed them,
// `updated_ms` is epoch milliseconds of the last write. The last three columns may be missing: the reader takes the
// first ten and ignores them.
//
// The rows are read through one shared snapshot (PersonalContextPairStore in t9_sentence_rescore.cc): T9RescoreSentences
// takes it for the sentence scoring (EvalSelectionBias for `:sel` rows, EvalVariantPairBias for edit rows), and
// T9WordSelectionBiases for the whole-word menu. CollectSingleCharPairTargets still sits beside them unused. `dir` is the
// Rime user directory the table lives in; T9MarkContextPairDirty asks the next snapshot to re-read it after a write
// (without it a change is still noticed within half a second by the file's own timestamp).
void T9SetContextPairDir(const string& dir);
void T9MarkContextPairDirty();

// Personal Chinese word frequency, kept in `<user_data_dir>/cyime_zh_word_freq.txt` and written by this file itself:
// every commit adds the two-to-four-character Han words it holds, one count per word, and T9RescoreSentences adds
// 0.65 * ln(1 + count), at most 2.0, to a candidate split that is one of them, so the words the user keeps picking
// lead on his own keyboard (额度 over 恶毒). One row per word, UTF-8, the word and its count separated by a tab:
//   额度\t12
// Rows are written with the highest count first. The reader keeps words of two to four Han characters only, skips a
// count of 0 and cuts one above 100; the file holds at most 4000 words, past which the least committed go. The same
// file is the third source of the online speech hotword list, so the shape of a row stays as it is.
// `dir` is the Rime user directory the file lives in: until it is set nothing is read or written, and a commit is only
// queued, drained (and written) by the next pass of T9RescoreSentences, so no key waits for the disk.
void T9SetPersonalWordFreqDir(const string& dir);
// One commit (the text the user put in), queued for the next snapshot.
void T9NoteCommittedText(const string& text);
// Takes one count back from `text` (长按删词); the word goes at 0. False when it was not there.
bool T9DecrementPersonalWord(const string& text);
// Drops `text` from the table for good (长按忘记), queued commits of it included.
bool T9ForgetPersonalWord(const string& text);

}  // namespace rime

#endif  // CYIME_T9_SENTENCE_RESCORE_H_
