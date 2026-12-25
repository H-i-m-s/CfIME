// Link with the host replay's rime-static and dependencies (or compile with
// librime_jni/candidate_pins.cc, librime/src/rime/gear/uniquifier.cc, menu.cc, translation.cc).
// Verifies that cyime_pins (EmojiLimitTranslation, SentenceBlockTranslation, PinTranslation)
// appended after uniquifier never causes the last candidate (or buffered candidates) to repeat.
#include "../candidate_pins.h"
#include "../emoji_limit.h"
#include <algorithm>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>
#include <utility>
#include <vector>
#include <rime/candidate.h>
#include <rime/filter.h>
#include <rime/gear/uniquifier.h>
#include <rime/menu.h>
#include <rime/registry.h>
#include <rime/ticket.h>
#include <rime/translation.h>

using namespace rime;

namespace {

int failures = 0;

void Expect(bool ok, const std::string& what) {
  if (!ok) {
    std::cerr << "FAIL: " << what << '\n';
    ++failures;
  }
}

std::string Join(const std::vector<std::string>& items) {
  std::string out;
  for (size_t i = 0; i < items.size(); ++i) {
    if (i) out += " ";
    out += items[i];
  }
  return out;
}

// Simulates a lookahead filter appended after uniquifier (PinTranslation, SentenceBlockTranslation,
// or a schema's post-uniquifier Lua filter) that drains up to kLookahead candidates before
// Menu::Prepare has pushed any candidate into Menu::candidates_.
class LookaheadFilter : public Filter {
 public:
  explicit LookaheadFilter(size_t lookahead) : Filter(Ticket{}), lookahead_(lookahead) {}
  an<Translation> Apply(an<Translation> translation, CandidateList*) override {
    if (!translation) return translation;
    auto out = New<FifoTranslation>();
    for (size_t i = 0; i < lookahead_ && !translation->exhausted(); ++i) {
      if (auto c = translation->Peek()) out->Append(c);
      translation->Next();
    }
    if (translation->exhausted()) return out;
    return out + translation;
  }

 private:
  size_t lookahead_;
};

struct MenuResult {
  std::vector<std::string> texts;
  std::vector<size_t> genuine_counts;
  std::vector<bool> expanded_only;
};

MenuResult RunWithPins(const std::vector<std::pair<std::string, std::string>>& items,
                       size_t extra_lookahead = 0) {
  Menu menu;
  auto fifo = New<FifoTranslation>();
  for (const auto& [text, type] : items) {
    fifo->Append(New<SimpleCandidate>(type, 0, 2, text));
  }
  menu.AddTranslation(fifo);
  Uniquifier uniq(Ticket{});
  menu.AddFilter(&uniq);
  auto* comp = Filter::Require("cyime_pins");
  the<Filter> pins(comp->Create(Ticket{}));
  menu.AddFilter(pins.get());
  LookaheadFilter lookahead(extra_lookahead);
  if (extra_lookahead > 0) menu.AddFilter(&lookahead);
  menu.Prepare(50);
  MenuResult result;
  for (size_t i = 0; i < menu.candidate_count(); ++i) {
    auto c = menu.GetCandidateAt(i);
    result.texts.push_back(c->text());
    result.genuine_counts.push_back(Candidate::GetGenuineCandidates(c).size());
    result.expanded_only.push_back(cyime::emoji_limit::IsExpandedExtraType(c->type()));
  }
  return result;
}

}  // namespace

int main() {
  const auto dir = std::filesystem::temp_directory_path() / "cyime_uniquifier_pins_test";
  std::filesystem::remove_all(dir);
  std::filesystem::create_directories(dir / "opencc");
  {
    // 扩充模式下中文 simplifier 仍吐上游 cyime_emoji.txt 的表情，但过滤器会丢弃它们，
    // 改按 <user_dir>/opencc/cyime_emoji_expanded.txt 给普通词合成表情组。
    std::ofstream table(dir / "opencc" / "cyime_emoji_expanded.txt", std::ios::binary);
    table << "# 测试用扩充映射表\n"
          << "开心\t😄 😊\n"
          << "单赞\t👍\n"
          << "赞\t👍 🙌\n"
          << "四赞\t👍 🙌 👏 🎉 🙏\n"
          << "重复组\t😄 😄\n"
          << "组甲\t😄 😁\n"
          << "组丙\t😊\n"
          << "组戊\t😎 😲\n"
          << "重复甲\t🥳 😄\n"
          << "重复丙\t😄\n"
          << "时间\t⌚\n"
          << "晋升甲\t😄 😊\n";
  }
  cyime::pins::Initialize(dir.string());

  // Regression: ik -> 溃 澡 溃 澡 previously produced 溃 澡 澡 because EmojiLimitTranslation
  // called source_->Next() before Menu::Prepare pushed 澡 into Menu::candidates_.
  {
    auto r = RunWithPins({{"溃", "table"}, {"澡", "table"}, {"溃", "completion"}, {"澡", "completion"}});
    Expect(Join(r.texts) == "溃 澡", "ik repeated set -> got: " + Join(r.texts));
    Expect(r.genuine_counts.size() == 2 && r.genuine_counts[0] == 2 && r.genuine_counts[1] == 2,
           "ik candidates should preserve UniquifiedCandidate merge");
  }
  // Longer repeated list: last candidate must not repeat.
  {
    auto r = RunWithPins({{"甲", "table"}, {"乙", "table"}, {"丙", "table"},
                          {"甲", "table"}, {"乙", "table"}, {"丙", "table"}});
    Expect(Join(r.texts) == "甲 乙 丙", "abc repeated -> got: " + Join(r.texts));
  }
  // Adjacent duplicates at start and at end.
  {
    auto r1 = RunWithPins({{"溃", "table"}, {"澡", "table"}, {"澡", "user_table"}});
    Expect(Join(r1.texts) == "溃 澡", "tail adjacent duplicate -> got: " + Join(r1.texts));
    Expect(r1.genuine_counts.size() == 2 && r1.genuine_counts[1] == 2,
           "tail adjacent duplicate should merge into UniquifiedCandidate");

    auto r2 = RunWithPins({{"溃", "user_table"}, {"溃", "table"}, {"澡", "table"}});
    Expect(Join(r2.texts) == "溃 澡", "head adjacent duplicate -> got: " + Join(r2.texts));
  }
  // Emoji placement + duplicate immediately after 2nd candidate; the same word's second emoji is expanded-only
  // but remains in the menu list.
  {
    auto r = RunWithPins({{"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
                          {"凯欣", "phrase"}, {"凯欣", "phrase"}});
    Expect(Join(r.texts) == "开心 凯欣 😄 😊", "emoji held + duplicate -> got: " + Join(r.texts));
    Expect(r.expanded_only.size() == 4 && !r.expanded_only[0] && !r.expanded_only[1] &&
               !r.expanded_only[2] && r.expanded_only[3],
           "same-word second emoji is expanded-only");
  }
  // Held emoji flushed cleanly at end of 2-word list.
  {
    auto r = RunWithPins({{"单赞", "phrase"}, {"👍", "simplified"}, {"站", "phrase"}});
    Expect(Join(r.texts) == "单赞 站 👍", "held emoji at tail -> got: " + Join(r.texts));
  }
  // Fewer than 2 non-emoji candidates: held emoji kept as an expanded-only extra.
  {
    auto r = RunWithPins({{"单赞", "phrase"}, {"👍", "simplified"}});
    Expect(Join(r.texts) == "单赞 👍", "single word keeps held emoji expanded-only -> got: " + Join(r.texts));
  }
  // Expanded mode drops native Chinese simplifier emoji; only words present in the expanded table get emoji.
  {
    auto r = RunWithPins({{"🌚", "simplified"}, {"站", "phrase"}, {"沾", "phrase"}});
    Expect(Join(r.texts) == "站 沾", "orphan simplifier emoji dropped -> got: " + Join(r.texts));
  }
  // A word's first emoji from the expanded table takes the third slot; its second one goes to the expanded page.
  {
    auto r = RunWithPins({{"赞", "phrase"}, {"站", "phrase"}, {"👍", "simplified"},
                          {"🙌", "simplified"}, {"沾", "phrase"}});
    Expect(Join(r.texts) == "赞 站 👍 沾 🙌", "first emoji kept, second expanded -> got: " + Join(r.texts));
    Expect(r.expanded_only.size() == 5 && r.expanded_only.back(), "fourth item expanded-only");
  }
  // A word's expanded table is capped to 4 emoji: 1st in the bar (after 2 words), 2nd-4th expanded-only, 5th dropped.
  {
    auto r = RunWithPins({{"四赞", "phrase"}, {"👍", "simplified"}, {"🙌", "simplified"},
                          {"👏", "simplified"}, {"🎉", "simplified"}, {"🙏", "simplified"},
                          {"站", "phrase"}, {"沾", "phrase"}});
    Expect(Join(r.texts) == "四赞 站 👍 沾 🙌 👏 🎉", "same word 4 emojis -> got: " + Join(r.texts));
    int bar_emoji = 0;
    for (size_t i = 0; i < r.texts.size(); ++i) {
      if (cyime::emoji_limit::IsEmoji(r.texts[i]) && !r.expanded_only[i]) ++bar_emoji;
    }
    Expect(bar_emoji == 1, "one bar emoji for 4 emojis of a word");
  }
  // Only the first two emoji groups may contribute expanded-only items; later groups drop once the bar is taken.
  {
    auto r = RunWithPins({{"组甲", "phrase"}, {"😄", "simplified"}, {"😁", "simplified"},
                          {"组乙", "phrase"}, {"组丙", "phrase"}, {"😊", "simplified"},
                          {"组丁", "phrase"}, {"组戊", "phrase"}, {"😎", "simplified"},
                          {"😲", "simplified"}, {"组己", "phrase"}});
    Expect(Join(r.texts) == "组甲 组乙 😄 组丙 组丁 😁 😊 组戊 组己",
           "overflow group cap -> got: " + Join(r.texts));
  }
  // Duplicate emoji text inside one word's group is kept once, like the upstream uniquifier.
  {
    auto r = RunWithPins({{"重复组", "phrase"}, {"😄", "simplified"}, {"😄", "simplified"},
                          {"凯欣", "phrase"}});
    Expect(Join(r.texts) == "重复组 凯欣 😄", "duplicate emoji in group -> got: " + Join(r.texts));
  }
  // The same emoji text produced by two different word groups is placed once across the whole menu,
  // even when the first one is still deferred (not yet in Menu::candidates_).
  {
    auto r = RunWithPins({{"重复甲", "phrase"}, {"🥳", "simplified"}, {"😄", "simplified"},
                          {"重复乙", "phrase"}, {"重复丙", "phrase"}, {"😄", "simplified"},
                          {"重复丁", "phrase"}, {"重复戊", "phrase"}, {"重复己", "phrase"}});
    Expect(Join(r.texts) == "重复甲 重复乙 🥳 重复丙 重复丁 😄 重复戊 重复己",
           "duplicate emoji across word groups -> got: " + Join(r.texts));
    int occurrences = 0;
    for (const auto& text : r.texts) if (text == "😄") ++occurrences;
    Expect(occurrences == 1, "cross-group duplicate emoji placed once");
  }
  // Empty stream.
  {
    auto r = RunWithPins({});
    Expect(r.texts.empty(), "empty stream");
  }
  // Lookahead filter after uniquifier (same pattern as PinTranslation / SentenceBlockTranslation /
  // post-uniquifier Lua filters): Menu::candidates_ is empty during the scan, yet UniquifiedTranslation
  // must still deduplicate all yielded texts.
  {
    auto r = RunWithPins({{"溃", "table"}, {"澡", "table"}, {"溃", "completion"}, {"澡", "completion"},
                          {"丙", "table"}, {"丙", "completion"}}, /*extra_lookahead=*/8);
    Expect(Join(r.texts) == "溃 澡 丙", "lookahead filter dedup -> got: " + Join(r.texts));
  }
  // Datetime + emoji + overflow extras after uniquifier: ordinary 2nd word stays 2nd, 1st datetime 3rd,
  // 1st emoji 4th, 2nd datetime deferred past 4 ordinary words and tagged cyime_datetime_extra (same as before;
  // the emoji is its word's first and fits the bar here).
  {
    auto r = RunWithPins({{"时间", "phrase"}, {"⌚", "simplified"}, {"22:12", "cyime_datetime"},
                          {"22:12:56", "cyime_datetime"}, {"事件", "phrase"}, {"事件", "phrase"},
                          {"实践", "phrase"}, {"失恋", "phrase"}, {"世间", "phrase"}});
    Expect(Join(r.texts) == "时间 事件 22:12 ⌚ 实践 失恋 22:12:56 世间",
           "shijian datetime+emoji+dedup -> got: " + Join(r.texts));
  }
  // Local preference reorders a word's emoji group before placement. One commit is below the
  // promotion threshold (count=1, total=1), so it only wins the group's first slot for the third
  // candidate; it must not jump to index 0. Leaves `开心` stats in the process-global store.
  {
    Expect(cyime::pins::RecordWordCommit("开心", "😊"), "record emoji preference");
    Expect(!cyime::pins::IsPromotedForWord("开心", "😊"), "one commit does not promote");
    auto r = RunWithPins({{"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
                          {"凯欣", "phrase"}, {"开", "phrase"}});
    Expect(Join(r.texts) == "开心 凯欣 😊 开 😄",
           "preference reorders emoji group -> got: " + Join(r.texts));
  }
  // Strong preference promotes the selected emoji to candidate index 0 (the slot space commits),
  // keeps the candidate type plain simplified (not expanded-only), and still limits the bar to one emoji.
  {
    for (int i = 0; i < 5; ++i) {
      Expect(cyime::pins::RecordWordCommit("晋升甲", "😄"), "record promoted emoji commits");
    }
    Expect(cyime::pins::IsPromotedForWord("晋升甲", "😄"), "five same-emoji commits promote");
    auto r = RunWithPins({{"晋升甲", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
                          {"下一个词", "phrase"}, {"再一个", "phrase"}});
    Expect(Join(r.texts) == "😄 晋升甲 下一个词 再一个 😊",
           "promoted emoji moved to index 0 -> got: " + Join(r.texts));
    Expect(!r.texts.empty() && r.texts.front() == "😄", "menu candidate 0 is the promoted emoji");
    Expect(!r.expanded_only.empty() && !r.expanded_only[0], "promoted emoji is not expanded-only");
    int bar_emoji = 0;
    for (size_t i = 0; i < r.texts.size(); ++i) {
      if (cyime::emoji_limit::IsEmoji(r.texts[i]) && !r.expanded_only[i]) ++bar_emoji;
    }
    Expect(bar_emoji == 1, "promotion keeps at most one bar emoji");
    auto has_word = [&](const char* word) {
      return std::find(r.texts.begin(), r.texts.end(), word) != r.texts.end();
    };
    Expect(has_word("晋升甲") && has_word("下一个词") && has_word("再一个"),
           "ordinary words remain after promoted emoji");
  }
  // PinTranslation still arranges front/upper-place pins before an already-promoted emoji at index 0.
  {
    const std::vector<cyime::pins::detail::Placed> pins{{"手动词", 0}};
    const auto order = cyime::pins::detail::Arrange(
        std::vector<std::string>{"😄", "手动词", "别的"}, pins);
    Expect(order == std::vector<size_t>({1, 0, 2}),
           "manual front pin precedes promoted emoji");
  }
  cyime::pins::FlushEmojiPrefs();

  std::filesystem::remove_all(dir);
  if (failures) return 1;
  std::printf("uniquifier_pins_test: all passed\n");
  return 0;
}
