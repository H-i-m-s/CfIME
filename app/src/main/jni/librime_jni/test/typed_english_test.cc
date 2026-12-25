// 原样英文统一排位与学习门槛（typed_english.h）。No librime:
// g++ -std=c++17 -I.. typed_english_test.cc && ./a.out
#include "../typed_english.h"
#include <cstdio>
#include <string>
#include <vector>

using namespace cyime::typed_english;

static int failures = 0;
static void Expect(bool ok, const char* what) {
  if (!ok) {
    std::printf("FAIL: %s\n", what);
    ++failures;
  }
}

int main() {
  // An exact English match: whole pure-letter segment, candidate covers it, same letters in any case.
  Expect(Matches("gboard", "Gboard", true), "lowercase typed, capitalized candidate");
  Expect(Matches("Gboard", "gboard", true), "capitalized typed, lowercase candidate");
  Expect(Matches("GBOARD", "gboard", true), "all caps typed");
  Expect(!Matches("gboard", "Gboard", false), "candidate must cover the whole segment");
  Expect(!Matches("gboard", "Gboarder", true), "longer text is not the typed word");
  Expect(!Matches("gboard", "gboar", true), "shorter text is not the typed word");
  Expect(!Matches("gboard", "Gboard ", true), "space is not a letter");
  Expect(!Matches("gboard", "G-board", true), "hyphen is not a letter");
  Expect(!Matches("gboard", "gboard1", true), "digits are not letters");
  Expect(!Matches("gboard", "宫爆肉丁", true), "Chinese text never matches");
  Expect(!Matches("", "gboard", true), "empty code never matches");
  Expect(!Matches("gboard", "", true), "empty text never matches");
  Expect(!Matches("gboard", "obsidian", true), "another word never matches");

  std::string code;
  Expect(TypedCode("xxgboardyy", 2, 8, &code) && code == "gboard", "segment slice is the typed code");
  Expect(!TypedCode("ni'hao", 0, 6, &code), "delimiter is not a pure-letter segment");
  Expect(!TypedCode("abc", 0, 0, &code), "empty span is rejected");
  Expect(!TypedCode("abc", 2, 5, &code), "span past the input is rejected");

  // Evidence: only a whole-string pure-letter commit of 2..40 letters equal to the input ignoring case counts.
  Expect(CountableCommit("gboard", "Gboard"), "space-picked Gboard counts once");
  Expect(CountableCommit("Gboard", "gboard"), "picked lowercase candidate counts once");
  Expect(CountableCommit("OBSIDIAN", "Obsidian"), "case-insensitive whole commit counts");
  Expect(!CountableCommit("gboard", "Gboard "), "trailing space is not a word commit");
  Expect(!CountableCommit("gboard", "gboard1"), "digits do not count");
  Expect(!CountableCommit("gboard", "gboar"), "part of the input does not count");
  Expect(!CountableCommit("gboard", "Gboardx"), "longer than the input does not count");
  Expect(!CountableCommit("gboard", "宫爆肉丁"), "Chinese commit does not count");
  Expect(!CountableCommit("", "gboard"), "empty input does not count");
  Expect(!CountableCommit("gboard", ""), "empty commit does not count");
  Expect(!CountableCommit("a", "a"), "single letter does not count");
  Expect(!CountableCommit("gboard", "g board"), "space inside commit does not count");
  Expect(!CountableCommit(std::string(41, 'a'), std::string(41, 'a')), "over-long input does not count");
  Expect(CountKey("Gboard") == "gboard" && CountKey("gboard") == "gboard", "ledger key lowercases");

  // Threshold: default 3; 0/1/2 picks stay put, 3 picks may lead; a configured threshold overrides.
  Expect(kLeadPicks == 3 && LeadThreshold(0) == 3 && LeadThreshold(-2) == 3, "default threshold is 3");
  Expect(LeadThreshold(5) == 5 && LeadThreshold(1) == 1, "configured threshold overrides");
  Expect(!AllowedToLead(0, kLeadPicks, false, false), "0 picks below threshold");
  Expect(!AllowedToLead(1, kLeadPicks, false, false), "1 pick below threshold");
  Expect(!AllowedToLead(2, kLeadPicks, false, false), "2 picks below threshold");
  Expect(AllowedToLead(3, kLeadPicks, false, false), "3 picks reaches default threshold");
  Expect(AllowedToLead(7, kLeadPicks, false, false), "more picks still allowed");
  Expect(!AllowedToLead(3, 5, false, false), "custom threshold 5 not reached at 3");
  Expect(AllowedToLead(5, 5, false, false), "custom threshold 5 reached");
  Expect(AllowedToLead(1, 1, false, false), "custom threshold 1 reached at 1");
  Expect(!AllowedToLead(3, kLeadPicks, true, false), "demoted word never leads");
  Expect(!AllowedToLead(3, kLeadPicks, false, true), "explicit aux / chosen reading never leads");
  Expect(!AllowedToLead(9, 1, true, false) && !AllowedToLead(9, 1, false, true),
         "no amount of evidence overrides demoted or blocked context");

  // Case variants: exact typed case first, then a genuine non-cyime_en candidate, then the earliest.
  Expect(ChooseLead("gboard", {{"Gboard", false, 0}, {"gboard", false, 4}}) == 4,
         "exact typed case wins over earlier capitalized variant");
  Expect(ChooseLead("Gboard", {{"gboard", false, 1}, {"Gboard", false, 6}}) == 6,
         "exact typed case wins when typed capitalized");
  Expect(ChooseLead("gboard", {{"Gboard", true, 0}, {"Gboard", false, 3}}) == 3,
         "genuine candidate wins over cyime_en synthetic");
  Expect(ChooseLead("GBOARD", {{"Gboard", true, 0}, {"GBOARD", true, 2}}) == 2,
         "exact typed case wins even among synthetics");
  Expect(ChooseLead("gboard", {{"Gboard", false, 1}, {"GBOARD", false, 5}}) == 1,
         "same priority falls back to earliest");
  Expect(ChooseLead("gboard", {{"Gboard", true, 2}, {"GBOARD", true, 7}}) == 2,
         "earliest synthetic wins when no exact or genuine");
  Expect(ChooseLead("gboard", {}) == kNoLead, "no variants: no lead");

  // Only the selected candidate moves to the front; every other candidate keeps its relative order, once.
  Expect(OrderWithLead(5, 2) == std::vector<std::size_t>({2, 0, 1, 3, 4}),
         "lead moves to front, others stay in order");
  Expect(OrderWithLead(4, kNoLead) == std::vector<std::size_t>({0, 1, 2, 3}),
         "no lead leaves the order unchanged");
  Expect(OrderWithLead(3, 3) == std::vector<std::size_t>({0, 1, 2}), "out-of-range lead leaves order unchanged");
  Expect(OrderWithLead(0, kNoLead).empty(), "empty stream stays empty");

  // Repeated texts in the scanned head are grouped so the menu shows one entry, never two identical candidates.
  {
    const auto order = OrderWithLead(4, ChooseLead("gboard", {{"Gboard", false, 2}, {"Gboard", false, 3}}));
    Expect(order == std::vector<std::size_t>({2, 0, 1, 3}), "first matching duplicate may lead, all indexes kept once");
    const std::vector<std::string> texts{"Gboard", "宫爆肉丁", "Gboard", "gboard"};
    const auto groups = GroupByText(texts);
    Expect(groups.size() == 3, "duplicate text forms one shown group");
    Expect(groups[0].first == 0 && groups[0].extra == std::vector<std::size_t>({2}),
           "later Gboard attaches to the first Gboard");
    Expect(groups[1].first == 1 && groups[1].extra.empty(), "unique word stays alone");
    Expect(groups[2].first == 3 && groups[2].extra.empty(), "different case is a different text variant");
  }

  // Ledger parsing and compaction.
  {
    Expect(CountedWord("  Gboard\r\n") == "gboard", "line trims and lowercases");
    Expect(CountedWord("gboard").size() == 6 && CountedWord("Gboard").size() == 6, "plain word accepted");
    Expect(CountedWord("").empty() && CountedWord("gboard1").empty() &&
               CountedWord("g board").empty() && CountedWord("你好").empty(),
           "non-word lines are skipped");
    const auto counts = CountWords({"Gboard\r", "gboard", "obsidian", "", "# comment", "not a word", "OBSIDIAN"});
    Expect(counts.size() == 2 && counts.at("gboard") == 2 && counts.at("obsidian") == 2,
           "counts count every line of each lowercase word");
    const auto kept = KeepNewest({"a", "b", "c", "d", "e"}, 3);
    Expect(kept == std::vector<std::string>({"c", "d", "e"}), "compaction keeps the newest lines");
    Expect(KeepNewest({"a", "b"}, 3) == std::vector<std::string>({"a", "b"}), "short ledger is unchanged");
    Expect(kMaxCountLines == 20000 && kCompactAtCountLines == 40000, "ledger limits");
  }

  if (failures) return 1;
  std::printf("typed_english_test: all passed\n");
  return 0;
}
