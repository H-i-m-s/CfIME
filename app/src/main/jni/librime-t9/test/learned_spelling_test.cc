// The learned-phrase priority rule (learned_spelling.h) and that the Rime patch uses it.
#include <gtest/gtest.h>
#include <fstream>
#include <sstream>
#include <string>
#include "learned_spelling.h"

using cyime::IsPureInitialsLearnedWord;
using cyime::LearnedPhraseYields;
using cyime::SpeltInFull;

// 9474 on nine keys: 意思 yi si spells all four keys; 一说 yi sh(uo) credits only yi.
TEST(LearnedSpelling, AbbreviatedLearnedYieldsToFullWord) {
  EXPECT_TRUE(LearnedPhraseYields(false, 2.0, false, 4.0, 4));   // learned 一说 vs 意思
}

TEST(LearnedSpelling, FullySpeltLearnedKeepsPriority) {
  EXPECT_FALSE(LearnedPhraseYields(false, 4.0, false, 4.0, 4));  // learned 疑似 vs 一起: learning decides
}

TEST(LearnedSpelling, CompletionLearnedYields) {
  EXPECT_TRUE(LearnedPhraseYields(true, 4.0, false, 4.0, 4));
}

// Nothing typed in full to give way to (26 keys yish: 一说 vs 一身, both abbreviated): learning decides as before.
TEST(LearnedSpelling, NoFullWordNoChange) {
  EXPECT_FALSE(LearnedPhraseYields(false, 2.0, false, 2.0, 4));
  EXPECT_FALSE(LearnedPhraseYields(false, 2.0, true, 4.0, 4));
}

TEST(LearnedSpelling, SpeltInFull) {
  EXPECT_TRUE(SpeltInFull(false, 4.0, 4));
  EXPECT_FALSE(SpeltInFull(false, 3.0, 4));
  EXPECT_FALSE(SpeltInFull(true, 4.0, 4));
}

// Pure-initials learned words: one initial key per syllable over the whole input (yyy -> 嘤嘤嘤, www -> 呜呜呜),
// picked at least twice.
TEST(LearnedSpelling, PureInitialsLearnedWordAcceptsLearnTwice) {
  EXPECT_TRUE(IsPureInitialsLearnedWord(false, 3, 0.0, 3, 2.0));
  EXPECT_TRUE(IsPureInitialsLearnedWord(false, 4, 0.0, 4, 5.0));
}

TEST(LearnedSpelling, PureInitialsLearnedWordRejects) {
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 2, 0.0, 2, 2.0));   // fewer than 3 syllables
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 3, 0.0, 3, 1.9));   // picked once, short of the second pick
  EXPECT_FALSE(IsPureInitialsLearnedWord(true, 3, 0.0, 3, 5.0));    // a prediction, not typed in full
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 3, 1.0, 3, 5.0));   // not pure initials: quality_len is not 0
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 3, 0.0, 4, 5.0));   // syllable count differs from input length
}

#ifdef CYIME_RIME_PATCH
// The rule is only worth its test while the user-phrase priority in Rime calls it, in both copies of the patch.
TEST(LearnedSpelling, RimePatchUsesTheRule) {
  for (const char* path : {CYIME_RIME_PATCH, CYIME_RIME_PATCH_TWIN}) {
    std::ifstream in(path);
    ASSERT_TRUE(in.good()) << path;
    std::stringstream text;
    text << in.rdbuf();
    const std::string patch = text.str();
    const auto tie = patch.find("bool user_is_correction = ");
    ASSERT_NE(tie, std::string::npos) << path;
    const auto use = patch.find("cyime::LearnedPhraseYields(", tie);
    EXPECT_NE(use, std::string::npos) << path << ": ScriptTranslation::PrepareCandidate no longer applies LearnedPhraseYields";
    EXPECT_LT(use, patch.find("kNumExactMatchOnTop", tie)) << path;
  }
}

// The pure-initials learned word floor lives in the Rime patch too, in both copies of it.
TEST(LearnedSpelling, RimePatchUsesPureInitialsLearnedWord) {
  for (const char* path : {CYIME_RIME_PATCH, CYIME_RIME_PATCH_TWIN}) {
    std::ifstream in(path);
    ASSERT_TRUE(in.good()) << path;
    std::stringstream text;
    text << in.rdbuf();
    const std::string patch = text.str();
    EXPECT_NE(patch.find("cyime::IsPureInitialsLearnedWord("), std::string::npos) << path;
    EXPECT_NE(patch.find("if (uter_pure_initials && candidate_index_ == 1) return true;"), std::string::npos) << path;
    EXPECT_NE(patch.find("has_full_syllable"), std::string::npos) << path;
    EXPECT_NE(patch.find("!uter_pure_initials && syllabifier_->IsCorrection("), std::string::npos) << path;
    // Within PrepareCandidate's own compare lambda: the pure-initials floor is checked before LearnedPhraseYields.
    const auto pure = patch.find("const bool uter_pure_initials");
    ASSERT_NE(pure, std::string::npos) << path;
    const auto floor = patch.find("if (uter_pure_initials && candidate_index_ == 1) return true;", pure);
    const auto yields = patch.find("cyime::LearnedPhraseYields(", pure);
    ASSERT_NE(floor, std::string::npos) << path;
    ASSERT_NE(yields, std::string::npos) << path;
    EXPECT_LT(floor, yields) << path;
  }
}

// The menu policy keeps a pure-initials learned word in the top two of the whole menu (head_[0] when it won among the
// Chinese words, head_[1] otherwise), after the English and K14 rules and only by rotating entries already listed.
TEST(LearnedSpelling, CandidatePolicyKeepsPureInitialsLearnedWordInTheTopTwo) {
  const std::string jni = std::string(CYIME_RIME_PATCH).substr(0, std::string(CYIME_RIME_PATCH).rfind("/cmake/"));
  const std::string path = jni + "/librime_jni/candidate_policy.cc";
  std::ifstream in(path);
  ASSERT_TRUE(in.good()) << path;
  std::stringstream text;
  text << in.rdbuf();
  const std::string policy = text.str();
  ASSERT_FALSE(policy.empty()) << path;
  EXPECT_NE(policy.find("#include <learned_spelling.h>"), std::string::npos) << path;
  EXPECT_NE(policy.find("IsPureInitialsLearnedCandidate"), std::string::npos) << path;
  EXPECT_NE(policy.find("cyime::IsPureInitialsLearnedWord("), std::string::npos) << path;
  // The helper (which calls cyime::IsPureInitialsLearnedWord) is used and moved only after the last K14EnglishNotFirst().
  const auto last_k14 = policy.rfind("K14EnglishNotFirst();");
  ASSERT_NE(last_k14, std::string::npos) << path;
  const auto use = policy.find("IsPureInitialsLearnedCandidate(c, end_)", last_k14);
  ASSERT_NE(use, std::string::npos) << path << ": candidate_policy.cc no longer applies the pure-initials learned rule after K14EnglishNotFirst()";
  const auto top = policy.find("std::rotate(head_.begin(), pi, pi + 1)", use);
  const auto second = policy.find("std::rotate(head_.begin() + 1, pi, pi + 1)", use);
  ASSERT_NE(top, std::string::npos) << path << ": no move of the learned word to the first place of the menu";
  ASSERT_NE(second, std::string::npos) << path << ": no move of the learned word to the second place of the menu";
  EXPECT_LT(use, top) << path;
  EXPECT_LT(use, second) << path;
}
#endif
