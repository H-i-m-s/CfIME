// 候选栏里的表情最多一个、最早排第三；每个普通词的表情组按本地偏好重排（emoji_limit.h、emoji_pref.h、emoji_expanded.h）。
// No librime: g++ -std=c++17 -I.. emoji_limit_test.cc && ./a.out
// The menu loop below is the one ExtraLimitTranslation (candidate_pins.cc) runs over Rime's candidates,
// including buffering each contiguous emoji group and reordering it by the preceding word's preference,
// or the legacy per-candidate path when expansion is off.
#include "../emoji_expanded.h"
#include "../emoji_limit.h"
#include "../emoji_pref.h"
#include <algorithm>
#include <cstddef>
#include <cstdio>
#include <deque>
#include <set>
#include <string>
#include <utility>
#include <vector>

using cyime::emoji_limit::ExtraKind;
using cyime::emoji_limit::ExtraPlacement;
using cyime::emoji_limit::IsDatetimeType;
using cyime::emoji_limit::IsEmoji;
using cyime::emoji_limit::IsExpandedExtraType;
using cyime::emoji_limit::IsGreekType;
using cyime::emoji_limit::OverflowTypeFor;

struct TypedItem { std::string text; std::string type; };
struct OutItem { std::string text; bool expanded_only; };

static ExtraKind ClassifyItem(const TypedItem& item) {
  if (item.type == "simplified" && IsEmoji(item.text)) return ExtraKind::kEmoji;
  if (IsDatetimeType(item.type)) return ExtraKind::kDatetime;
  if (IsGreekType(item.type)) return ExtraKind::kGreek;
  return ExtraKind::kNormal;
}

static std::vector<OutItem> ExtraMenu(const std::vector<TypedItem>& source, bool pinned_emoji = false,
                                      const cyime::emoji_pref::Data& prefs = {}, bool legacy = false) {
  ExtraPlacement placement(pinned_emoji, legacy);
  std::vector<OutItem> shown;
  std::set<std::string> seen_extras;
  std::set<std::string> claimed_emojis;
  std::string held_datetime, held_greek, held_emoji;
  std::deque<OutItem> deferred;
  std::deque<TypedItem> emoji_buffer;
  std::string last_normal_word;
  size_t next = 0;
  while (true) {
    if (const auto due = placement.NextPrimaryDue(); due != ExtraKind::kNormal) {
      std::string& slot = due == ExtraKind::kDatetime ? held_datetime
                        : due == ExtraKind::kGreek ? held_greek : held_emoji;
      shown.push_back({std::move(slot), false});
      slot.clear();
      placement.MarkPrimaryShown(due);
      continue;
    }
    if (placement.OverflowDue() && !deferred.empty()) {
      shown.push_back(std::move(deferred.front()));
      deferred.pop_front();
      continue;
    }
    if (!emoji_buffer.empty()) {
      auto item = std::move(emoji_buffer.front());
      emoji_buffer.pop_front();
      if (!claimed_emojis.insert(item.text).second) continue;
      switch (placement.Offer(ExtraKind::kEmoji)) {
        case ExtraPlacement::Action::kShow:
          shown.push_back({item.text, false});
          break;
        case ExtraPlacement::Action::kShowOverflow:
          shown.push_back({item.text, true});
          break;
        case ExtraPlacement::Action::kHoldPrimary:
          held_emoji = item.text;
          break;
        case ExtraPlacement::Action::kHoldOverflow:
          deferred.push_back({item.text, true});
          break;
        case ExtraPlacement::Action::kDrop:
          break;
      }
      continue;
    }
    if (next == source.size()) {
      if (const auto end_due = placement.NextPrimaryAtEnd(); end_due != ExtraKind::kNormal) {
        if (end_due == ExtraKind::kEmoji) {
          shown.push_back({std::move(held_emoji), true});
          held_emoji.clear();
        } else {
          std::string& slot = end_due == ExtraKind::kDatetime ? held_datetime : held_greek;
          shown.push_back({std::move(slot), false});
          slot.clear();
        }
        placement.MarkPrimaryShown(end_due);
        continue;
      }
      if (!deferred.empty()) {
        shown.push_back(std::move(deferred.front()));
        deferred.pop_front();
        continue;
      }
      break;
    }
    const auto item = source[next++];
    const auto kind = ClassifyItem(item);
    if ((kind == ExtraKind::kDatetime || kind == ExtraKind::kGreek) &&
        !seen_extras.insert(item.text).second) {
      continue;
    }
    if (kind == ExtraKind::kEmoji && !legacy) {
      std::vector<TypedItem> group;
      std::set<std::string> seen;
      if (seen.insert(item.text).second) group.push_back(item);
      while (next < source.size() && ClassifyItem(source[next]) == ExtraKind::kEmoji) {
        const auto candidate = source[next++];
        if (seen.insert(candidate.text).second) group.push_back(candidate);
      }
      if (group.empty()) continue;
      std::vector<std::string> texts;
      for (const auto& member : group) texts.push_back(member.text);
      const auto reordered = cyime::emoji_pref::ReorderByPreference(prefs, last_normal_word, texts);
      if (reordered != texts) {
        for (size_t i = 0; i < texts.size(); ++i) {
          if (texts[i] == reordered.front()) {
            std::rotate(group.begin(), group.begin() + static_cast<std::ptrdiff_t>(i),
                        group.begin() + static_cast<std::ptrdiff_t>(i + 1));
            break;
          }
        }
      }
      for (auto& member : group) emoji_buffer.push_back(std::move(member));
      continue;
    }
    switch (placement.Offer(kind)) {
      case ExtraPlacement::Action::kShow:
        if (kind == ExtraKind::kNormal && !IsEmoji(item.text)) last_normal_word = item.text;
        shown.push_back({item.text, false});
        break;
      case ExtraPlacement::Action::kShowOverflow:
        shown.push_back({item.text, true});
        break;
      case ExtraPlacement::Action::kHoldPrimary:
        if (kind == ExtraKind::kDatetime) held_datetime = item.text;
        else if (kind == ExtraKind::kGreek) held_greek = item.text;
        else if (kind == ExtraKind::kEmoji) held_emoji = item.text;
        break;
      case ExtraPlacement::Action::kHoldOverflow:
        deferred.push_back({item.text, true});
        break;
      case ExtraPlacement::Action::kDrop:
        break;
    }
  }
  return shown;
}

static std::string JoinOut(const std::vector<OutItem>& items) {
  std::string out;
  for (const auto& item : items) {
    if (!out.empty()) out += " ";
    out += item.text;
    if (item.expanded_only) out += "[E]";
  }
  return out;
}

static int failures = 0;
static void Expect(bool ok, const char* what) {
  if (!ok) { std::printf("FAIL: %s\n", what); ++failures; }
}

int main() {
  // Emoji: pictographs, ZWJ sequences, flags, keycaps, BMP emoji shown as emoji, text-default symbols with FE0F.
  for (const char* e : {"😄", "👍", "🙆‍♀️", "👨‍👩‍👧", "🇨🇳", "1️⃣", "#️⃣", "⭐", "✨", "☕", "⚡", "❤️", "☀️", "👍🏽", "🏻"})
    Expect(IsEmoji(e), e);
  // Not emoji: words, the 打符号名出符号 symbols (text symbols), digits, mixed text.
  for (const char* t : {"开心", "ok", "1", "#", "★", "☆", "♥", "♀", "✓", "←", "①", "℃", "²", "+", "开心😄", "😄a", ""})
    Expect(!IsEmoji(t), t);
  Expect(!IsEmoji(std::string("\xF0\x9F\x98", 3)), "truncated UTF-8");

  // kaixin: 开心 😄 😊 凯欣 开 🥳 -> 😄 is 开心's first emoji and goes third in the bar; 😊 (same word)
  // and 🥳 are expanded-only (first two emoji groups may contribute overflow).
  {
    auto out = ExtraMenu({
        {"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
        {"凯欣", "phrase"}, {"开", "phrase"}, {"🥳", "simplified"},
    });
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 😄 开 😊[E] 🥳[E]", ("kaixin: " + got).c_str());
  }
  // An emoji already third or later keeps its place; the second emoji of the same word is expanded-only.
  {
    auto out = ExtraMenu({
        {"好的", "phrase"}, {"浩荡", "phrase"}, {"号的", "phrase"}, {"👌", "simplified"},
        {"🙆‍♂️", "simplified"}, {"好", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "好的 浩荡 号的 👌 好 🙆‍♂️[E]", ("hao de: " + got).c_str());
  }
  // Second place moves to third; the next word's first emoji goes to the expanded page.
  {
    auto out = ExtraMenu({
        {"赞", "phrase"}, {"👍", "simplified"}, {"站", "phrase"}, {"🙌", "simplified"},
        {"沾", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "赞 站 👍 沾 🙌[E]", ("zan: " + got).c_str());
  }
  // Only one ordinary candidate: the emoji cannot be third, so it is kept as expanded-only.
  {
    auto out = ExtraMenu({{"赞", "phrase"}, {"👍", "simplified"}});
    const auto got = JoinOut(out);
    Expect(got == "赞 👍[E]", ("single word + emoji: " + got).c_str());
  }
  // A word's 2nd–4th emoji go to expanded-only; its 1st one stays in the expanded page when held at end.
  {
    auto out = ExtraMenu({
        {"赞", "phrase"}, {"👍", "simplified"}, {"🙌", "simplified"}, {"站", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "赞 站 👍 🙌[E]", ("same word second emoji: " + got).c_str());
  }
  // Emoji that are not simplifier output (punct lists, user phrases) are left alone.
  {
    auto out = ExtraMenu({{"😀", "punct"}, {"😃", "punct"}, {"😄", "punct"}});
    const auto got = JoinOut(out);
    Expect(got == "😀 😃 😄", ("punct emoji: " + got).c_str());
  }
  // Symbols from 打符号名出符号 (also simplifier output) are not emoji.
  {
    auto out = ExtraMenu({
        {"星号", "phrase"}, {"★", "simplified"}, {"☆", "simplified"},
        {"⭐", "simplified"}, {"✨", "simplified"}, {"心", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "星号 ★ ☆ ⭐ 心 ✨[E]", ("symbols: " + got).c_str());
  }
  // A pinned emoji counts as the one in the bar: other words' first emoji are expanded-only.
  {
    auto out = ExtraMenu({
        {"开心", "phrase"}, {"😄", "simplified"}, {"凯欣", "phrase"}, {"开", "phrase"},
    }, true);
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 开 😄[E]", ("pinned emoji: " + got).c_str());
  }
  // zhu: only 猪's 🐷 enters the bar; 🐖 (same word) and 祝's ㊗️ stay expanded-only after 4 ordinary words.
  {
    auto out = ExtraMenu({
        {"住", "phrase"}, {"主", "phrase"}, {"猪", "phrase"}, {"🐷", "simplified"},
        {"🐖", "simplified"}, {"祝", "phrase"}, {"㊗️", "simplified"},
        {"注", "phrase"}, {"助", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "住 主 猪 🐷 祝 🐖[E] ㊗️[E] 注 助", ("zhu: " + got).c_str());
  }
  // Long menu: one emoji in the bar; only the first two emoji-bearing groups add expanded-only items.
  {
    std::vector<TypedItem> many;
    for (int i = 0; i < 40; ++i)
      many.push_back({i % 2 ? "😄" : "字", i % 2 == 1 ? "simplified" : "phrase"});
    int bar_emoji = 0, extra_emoji = 0;
    for (const auto& item : ExtraMenu(many)) {
      if (!IsEmoji(item.text)) continue;
      if (item.expanded_only) ++extra_emoji; else ++bar_emoji;
    }
    Expect(bar_emoji == 1, "one emoji in the bar of a long menu");
    Expect(extra_emoji == 1, "only the second emoji group contributes an expanded item");
  }

  // ExtraPlacement: shijian with both datetime and emoji on (2026-12-18 user screenshot regression).
  // 事件 must stay 2nd; 22:12 goes 3rd; ⌚ goes 4th (never ahead of 事件); 22:12:56 is deferred & expanded-only.
  {
    auto out = ExtraMenu({
        {"时间", "phrase"}, {"⌚", "simplified"}, {"22:12", "cyime_datetime"}, {"22:12:56", "cyime_datetime"},
        {"事件", "phrase"}, {"实践", "phrase"}, {"失恋", "phrase"}, {"世间", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "时间 事件 22:12 ⌚ 实践 失恋 22:12:56[E] 世间", ("shijian: " + got).c_str());
  }
  // ExtraPlacement: riqi with 3 date formats -> 日起 stays 2nd, only 1st format in bar, other 2 expanded-only.
  {
    auto out = ExtraMenu({
        {"日期", "phrase"}, {"2026-12-18", "cyime_datetime"}, {"2026年12月18日", "cyime_datetime"},
        {"12月18日 星期五", "cyime_datetime"}, {"日起", "phrase"}, {"日企", "phrase"},
        {"日妻", "phrase"}, {"日泣", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "日期 日起 2026-12-18 日企 日妻 2026年12月18日[E] 12月18日 星期五[E] 日泣",
           ("riqi: " + got).c_str());
  }
  // ExtraPlacement: xingqi with 2 weekday formats -> 兴起 stays 2nd, 周五 expanded-only.
  {
    auto out = ExtraMenu({
        {"星期", "phrase"}, {"星期五", "cyime_datetime"}, {"周五", "cyime_datetime"},
        {"兴起", "phrase"}, {"星琪", "phrase"}, {"行期", "phrase"}, {"星旗", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "星期 兴起 星期五 星琪 行期 周五[E] 星旗", ("xingqi: " + got).c_str());
  }
  // ExtraPlacement: sj shortcut with duplicate datetime from both date_translator and cyime_datetime.
  {
    auto out = ExtraMenu({
        {"手机", "phrase"}, {"时间", "phrase"}, {"22:12", "cyime_datetime"}, {"22:12", "cyime_datetime"},
        {"22:12:56", "cyime_datetime"}, {"世界", "phrase"}, {"司机", "phrase"},
        {"22:12:56", "cyime_datetime"}, {"晚上 10:12", "cyime_datetime"}, {"10:12 PM", "cyime_datetime"},
        {"设计", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "手机 时间 22:12 世界 司机 22:12:56[E] 晚上 10:12[E] 10:12 PM[E] 设计",
           ("sj: " + got).c_str());
  }
  // ExtraPlacement: pure shortcut (rqzh) with 0 ordinary words still emits 1st format in bar and rest expanded-only.
  {
    auto out = ExtraMenu({
        {"二〇二六年十二月十八日", "cyime_datetime"},
        {"二零二六年十二月十八日", "cyime_datetime"},
        {"2026年12月18日", "cyime_datetime"},
    });
    const auto got = JoinOut(out);
    Expect(got == "二〇二六年十二月十八日 二零二六年十二月十八日[E] 2026年12月18日[E]",
           ("rqzh: " + got).c_str());
  }
  // ExtraPlacement: 1 ordinary word + datetime + emoji -> datetime kept in the bar; the held emoji and the
  // deferred datetime format are expanded-only, in stream arrival order (⌚ arrived before 22:12:56).
  {
    auto out = ExtraMenu({
        {"时间", "phrase"}, {"⌚", "simplified"}, {"22:12", "cyime_datetime"}, {"22:12:56", "cyime_datetime"},
    });
    const auto got = JoinOut(out);
    Expect(got == "时间 22:12 ⌚[E] 22:12:56[E]", ("single word: " + got).c_str());
  }
  // ExtraPlacement: greek letters -> lowercase at 3rd, uppercase expanded-only.
  {
    auto out = ExtraMenu({
        {"批", "phrase"}, {"皮", "phrase"}, {"π", "greek"}, {"Π", "greek"},
        {"匹", "phrase"}, {"屁", "phrase"}, {"疲", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "批 皮 π 匹 屁 Π[E] 疲", ("greek: " + got).c_str());
  }
  // 两个不同词组产出同一个表情文字时，整个菜单只出现一个（压在 deferred 里的第一个也不被后面重复）。
  {
    auto out = ExtraMenu({
        {"甲", "phrase"}, {"🥳", "simplified"}, {"😄", "simplified"},
        {"乙", "phrase"}, {"丙", "phrase"}, {"😄", "simplified"},
        {"丁", "phrase"}, {"戊", "phrase"}, {"己", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "甲 乙 🥳 丙 丁 😄[E] 戊 己", ("duplicate emoji across groups: " + got).c_str());
    int occurrences = 0;
    for (const auto& item : out) if (item.text == "😄") ++occurrences;
    Expect(occurrences == 1, "duplicate emoji text placed once");
  }
  // 同一组里重复文字只留一个（与上游 uniquifier 去重一致）。
  {
    auto out = ExtraMenu({{"开心", "phrase"}, {"😄", "simplified"}, {"😄", "simplified"},
                          {"凯欣", "phrase"}});
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 😄", ("duplicate emoji in group: " + got).c_str());
  }
  // 同词第 2～4 个表情进展开页，第 5 个丢弃；折叠项里只留一个表情。
  {
    auto out = ExtraMenu({
        {"赞", "phrase"}, {"👍", "simplified"}, {"🙌", "simplified"}, {"👏", "simplified"},
        {"🎉", "simplified"}, {"🙏", "simplified"}, {"站", "phrase"}, {"沾", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "赞 站 👍 沾 🙌[E] 👏[E] 🎉[E]", ("same word 4 emojis / 5th dropped: " + got).c_str());
    int bar_emoji = 0;
    for (const auto& item : out) if (IsEmoji(item.text) && !item.expanded_only) ++bar_emoji;
    Expect(bar_emoji == 1, "one bar emoji when a word has 4 emojis");
  }
  // 只有前 2 个有表情的词组能给展开页溢出项，第 3 组起顶条已占就整组丢弃。
  {
    auto out = ExtraMenu({
        {"甲", "phrase"}, {"😄", "simplified"}, {"😁", "simplified"},
        {"乙", "phrase"},
        {"丙", "phrase"}, {"😊", "simplified"},
        {"丁", "phrase"},
        {"戊", "phrase"}, {"😎", "simplified"}, {"😲", "simplified"},
        {"己", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "甲 乙 😄 丙 丁 😁[E] 😊[E] 戊 己", ("overflow group limit: " + got).c_str());
  }
  // 时间日期主项优先于表情；同词多表情不破坏顶条优先级。
  {
    auto out = ExtraMenu({
        {"时间", "phrase"}, {"😄", "simplified"}, {"😁", "simplified"},
        {"22:12", "cyime_datetime"}, {"事件", "phrase"}, {"实践", "phrase"},
        {"失恋", "phrase"}, {"世间", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "时间 事件 22:12 😄 实践 失恋 😁[E] 世间", ("datetime beats emoji: " + got).c_str());
  }
  // 希腊字母主项也优先于表情；同词多表情不破坏顶条优先级。
  {
    auto out = ExtraMenu({
        {"时间", "phrase"}, {"😄", "simplified"}, {"😁", "simplified"},
        {"π", "greek"}, {"事件", "phrase"}, {"实践", "phrase"},
        {"失恋", "phrase"}, {"世间", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "时间 事件 π 😄 实践 失恋 😁[E] 世间", ("greek beats emoji: " + got).c_str());
  }
  // 流尽头仍压在 held 里的主表情包成 expanded-only；同词另一个表情排在后面。
  {
    auto out = ExtraMenu({{"赞", "phrase"}, {"👍", "simplified"}, {"🙌", "simplified"}});
    const auto got = JoinOut(out);
    Expect(got == "赞 👍[E] 🙌[E]", ("single word two emojis expanded: " + got).c_str());
  }
  // 扩充映射表解析（emoji_expanded.h）：注释与空行跳过，值按空格拆分、去重、剔除空串，每词最多 4 个。
  {
    using cyime::emoji_expanded::Parse;
    const auto table = Parse(
        "# comment\n"
        "开心\t😄  😊 😄\n"
        "空行后\t\n"
        "五个\t😄 😁 😂 😃 😎 😎\n"
        "\t无词\n"
        "无值\t   \n"
        "无制表符\n"
        "旧词\t🎉\r\n");
    Expect(table.size() == 3, "expanded table keeps only rows with a word and values");
    Expect(table.count("开心") && table.at("开心") == std::vector<std::string>({"😄", "😊"}),
           "expanded table dedups and drops empty tokens");
    Expect(table.count("五个") && table.at("五个") == std::vector<std::string>({"😄", "😁", "😂", "😃"}),
           "expanded table caps at 4 per word");
    Expect(table.count("旧词") && table.at("旧词") == std::vector<std::string>({"🎉"}),
           "expanded table handles CRLF");
    Expect(!table.count("空行后") && !table.count("无值") && !table.count(""),
           "expanded table skips rows with empty values");
    Expect(Parse("").empty(), "empty expanded table parses empty");
  }

  // 扩充关闭（legacy_emoji）：同词第 2 个表情丢弃，同词只留首个；落选的首表情包成展开页。
  {
    auto out = ExtraMenu({{ "开心", "phrase" }, { "😄", "simplified" }, { "😊", "simplified" },
                          { "凯欣", "phrase" }, { "开", "phrase" }}, false, {}, true);
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 😄 开", ("legacy drops same-word second emoji: " + got).c_str());
  }
  // 扩充关闭（legacy_emoji）：其它词落选的首表情在第 4 个普通词后进展开页，不受前 2 组上限限制；
  // 顶条最多一个表情且最早第 3。
  {
    auto out = ExtraMenu({
        {"甲", "phrase"}, {"😄", "simplified"}, {"😁", "simplified"},
        {"乙", "phrase"},
        {"丙", "phrase"}, {"😊", "simplified"},
        {"丁", "phrase"},
        {"戊", "phrase"}, {"😎", "simplified"}, {"😲", "simplified"},
        {"己", "phrase"},
    }, false, {}, true);
    const auto got = JoinOut(out);
    Expect(got == "甲 乙 😄 丙 丁 😊[E] 戊 😎[E] 己",
           ("legacy overflow has no group cap: " + got).c_str());
    int bar_emoji = 0;
    size_t first_bar_emoji = out.size();
    for (size_t i = 0; i < out.size(); ++i) {
      if (IsEmoji(out[i].text) && !out[i].expanded_only) {
        ++bar_emoji;
        if (first_bar_emoji == out.size()) first_bar_emoji = i;
      }
    }
    Expect(bar_emoji == 1 && first_bar_emoji == 2, "legacy: one bar emoji, earliest third");
  }
  // 扩充关闭（legacy_emoji）与扩充开启默认行为对照：同样输入，扩充模式保留同词第 2 个表情到展开页。
  {
    const std::vector<TypedItem> same = {
        {"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
        {"凯欣", "phrase"}, {"开", "phrase"},
    };
    Expect(JoinOut(ExtraMenu(same)) == "开心 凯欣 😄 开 😊[E]",
           "expanded keeps same-word second emoji for overflow");
    Expect(JoinOut(ExtraMenu(same, false, {}, true)) == "开心 凯欣 😄 开",
           "legacy drops same-word second emoji (contrast)");
  }

  // 本地偏好：已存在于词的表情组里就提前到第 1 个并争顶条；不在组里不插入。
  {
    using namespace cyime::emoji_pref;
    Data prefs;
    Expect(ObserveCommit(prefs, "开心", "😄", 100), "observe 😄");
    Expect(ObserveCommit(prefs, "开心", "😊", 200), "observe 😊");
    Expect(ObserveCommit(prefs, "开心", "😊", 300), "observe 😊 again");
    Expect(prefs.words["开心"].total == 3 && prefs.words["开心"].records.size() == 2,
           "same-word commits share total");
    auto out = ExtraMenu({{"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
                          {"凯欣", "phrase"}, {"开", "phrase"}}, false, prefs);
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 😊 开 😄[E]", ("preference reorders group: " + got).c_str());

    Data absent;
    Expect(ObserveCommit(absent, "开心", "🎉", 100), "observe 🎉");
    auto unchanged = ExtraMenu({{"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
                                {"凯欣", "phrase"}, {"开", "phrase"}}, false, absent);
    const auto got2 = JoinOut(unchanged);
    Expect(got2 == "开心 凯欣 😄 开 😊[E]", ("preference not in group: " + got2).c_str());
  }

  // 偏好纯函数：count 最大 → last_time 新 → 原有先后稳定；阈值、滞回与衰减见下方。
  {
    using namespace cyime::emoji_pref;
    Data data;
    Expect(ObserveCommit(data, "开心", "😄", 100), "pref count 1");
    Expect(ObserveCommit(data, "开心", "😄", 200), "pref count 2");
    Expect(ObserveCommit(data, "开心", "😊", 300), "pref count 1 newer");
    auto reordered = ReorderByPreference(data, "开心", {"😊", "😄", "😁"});
    Expect(reordered == std::vector<std::string>({"😄", "😊", "😁"}), "preference count wins");
    Expect(ObserveCommit(data, "开心", "😊", 400), "pref count 2 newer");
    reordered = ReorderByPreference(data, "开心", {"😄", "😊", "😁"});
    Expect(reordered == std::vector<std::string>({"😊", "😄", "😁"}), "preference time tiebreak");
    Expect(ReorderByPreference(data, "开心", {"😄", "😁"}) ==
               std::vector<std::string>({"😄", "😁"}),
           "preference absent from list leaves it unchanged");
    Expect(ReorderByPreference(data, "别的词", {"😄", "😊"}) ==
               std::vector<std::string>({"😄", "😊"}),
           "unknown word leaves list unchanged");

    const Data tied = Parse(
        std::string(kHeader) + "\n开心\t😄\t1\t2\t100\t0\n开心\t😊\t1\t2\t100\t0\n");
    Expect(ReorderByPreference(tied, "开心", {"😊", "😄"}) ==
               std::vector<std::string>({"😄", "😊"}),
           "count+time tie keeps record order");
    Expect(!IsPromotedEmoji(tied, "开心", "😄"), "unpromoted tie is not promoted");

    // 次数 4、占比 100% 不晋升；第 5 次且 100% 晋升，且只有该表情算晋升表情。
    Data below;
    for (int i = 1; i <= 4; ++i) Expect(ObserveCommit(below, "晋升甲", "😄", i), "below threshold commit");
    Expect(!below.words["晋升甲"].promoted && !IsPromotedEmoji(below, "晋升甲", "😄"),
           "count 4 stays unpromoted");
    Expect(ObserveCommit(below, "晋升甲", "😄", 5), "fifth commit");
    Expect(below.words["晋升甲"].promoted, "count 5 at 100% promotes");
    Expect(IsPromotedEmoji(below, "晋升甲", "😄"), "promoted emoji matches preferred");
    Expect(!IsPromotedEmoji(below, "晋升甲", "😊"), "other emoji is not promoted");
    Expect(below.words["晋升甲"].total == 5 && below.words["晋升甲"].records[0].count == 5,
           "five commits recorded");

    // 占比 69%（9/13）不晋升：先记 4 个普通词，再记 9 次表情，过程中也从未到 70%。
    Data ratio;
    for (int i = 1; i <= 4; ++i) ObserveCommit(ratio, "晋升比", "", i);
    for (int i = 0; i < 9; ++i) ObserveCommit(ratio, "晋升比", "😄", 10 + i);
    Expect(ratio.words["晋升比"].total == 13 && ratio.words["晋升比"].records[0].count == 9,
           "ratio 9 of 13");
    Expect(!ratio.words["晋升比"].promoted && !IsPromotedEmoji(ratio, "晋升比", "😄"),
           "69 percent does not promote");

    // 已晋升后降到 50% 仍保持；跌到 40% 以下才退出。
    for (int i = 6; i <= 10; ++i) ObserveCommit(below, "晋升甲", "", i);
    Expect(below.words["晋升甲"].total == 10 && below.words["晋升甲"].promoted,
           "promoted held at 50 percent");
    Expect(IsPromotedEmoji(below, "晋升甲", "😄"), "promoted after normals");
    ObserveCommit(below, "晋升甲", "", 11);  // 5/11 = 45.5%
    ObserveCommit(below, "晋升甲", "", 12);  // 5/12 = 41.7%
    Expect(below.words["晋升甲"].promoted, "promoted held above 40 percent");
    ObserveCommit(below, "晋升甲", "", 13);  // 5/13 = 38.5%
    Expect(!below.words["晋升甲"].promoted && !IsPromotedEmoji(below, "晋升甲", "😄"),
           "below 40 percent exits promotion");

    // total 到 100 时整体对折，清零的表情记录删掉，不误晋升。
    Data decay;
    long long tick = 0;
    for (int i = 0; i < 49; ++i) {
      ObserveCommit(decay, "衰减", "😄", tick++);
      ObserveCommit(decay, "衰减", "😊", tick++);
    }
    ObserveCommit(decay, "衰减", "🥳", tick++);
    ObserveCommit(decay, "衰减", "😊", tick++);
    Expect(decay.words["衰减"].total == 50, "decay halves total at 100");
    Expect(decay.words["衰减"].records.size() == 2, "decay removes zero-count record");
    bool saw_big = false, saw_small = false, saw_removed = false;
    for (const auto& record : decay.words["衰减"].records) {
      if (record.emoji == "😄") saw_big = record.count == 24;
      if (record.emoji == "😊") saw_small = record.count == 25;
      if (record.emoji == "🥳") saw_removed = true;
    }
    Expect(saw_big && saw_small && !saw_removed, "decay halves counts and drops zero");
    Expect(!decay.words["衰减"].promoted, "decay result stays unpromoted");

    Data kept;
    for (int i = 1; i <= 100; ++i) ObserveCommit(kept, "衰减晋升", "😄", i);
    Expect(kept.words["衰减晋升"].total == 50 && kept.words["衰减晋升"].records[0].count == 50,
           "decay keeps promoted emoji counts");
    Expect(kept.words["衰减晋升"].promoted && IsPromotedEmoji(kept, "衰减晋升", "😄"),
           "promotion remains after decay");

    // 只有普通词上屏（无表情）也要持久化分母，写汇总行。
    Data normal;
    Expect(ObserveCommit(normal, "只说词", "", 10), "observe normal-only word");
    Expect(normal.words["只说词"].total == 1 && normal.words["只说词"].records.empty(),
           "normal-only word has no empty record");
    Expect(Serialize(normal).find("只说词\t\t0\t1\t10\t0\n") != std::string::npos,
           "normal-only summary row serialized");

    const std::string text = std::string(kHeader) + "\n" +
        "# old comment\n" +
        "bad line\n" +
        "开心\t😄\t4\t6\t100\t1\n" +
        "开心\t😊\t2\t6\t200\t1\n" +
        "只说词\t\t0\t5\t300\t0\n" +
        "汇总晋升\t\t0\t7\t400\t1\n" +
        "旧词\t🎉\t3\t100\n" +
        "坏 词\t😄\t1\t1\t100\t1\n" +
        "坏负\t😄\t-1\t1\t100\t0\n" +
        "坏溢\t😄\t999999999999999999999999999999\t1\t100\t0\n" +
        "坏列\t😄\t1\n" +
        "坏汇总\t\t1\t5\t100\t0\n" +
        "坏标记\t😄\t1\t2\t100\t2\n" +
        "坏空\t\t0\t0\t100\t0\n";
    Data parsed = Parse(text);
    Expect(parsed.words["开心"].records.size() == 2, "parsed two emoji records");
    Expect(parsed.words["开心"].total == 6 && parsed.words["开心"].promoted &&
               parsed.words["开心"].last_active == 200,
           "v2 word entry total/promoted restored");
    Expect(parsed.words["开心"].records[0].emoji == "😄" &&
               parsed.words["开心"].records[0].count == 4 &&
               parsed.words["开心"].records[0].last_time == 100,
           "v2 first record restored");
    Expect(parsed.words["开心"].records[1].emoji == "😊" &&
               parsed.words["开心"].records[1].count == 2 &&
               parsed.words["开心"].records[1].last_time == 200,
           "v2 second record restored");
    Expect(parsed.words["只说词"].records.empty() && parsed.words["只说词"].total == 5 &&
               parsed.words["只说词"].last_active == 300 && !parsed.words["只说词"].promoted,
           "summary row restores denominator");
    Expect(parsed.words["汇总晋升"].records.empty() && parsed.words["汇总晋升"].total == 7 &&
               parsed.words["汇总晋升"].last_active == 400 && parsed.words["汇总晋升"].promoted,
           "summary row restores promoted flag");
    Expect(parsed.words["旧词"].total == 3 && parsed.words["旧词"].records.size() == 1 &&
               parsed.words["旧词"].records[0].count == 3 && !parsed.words["旧词"].promoted,
           "v1 row read inside v2 file");
    Expect(parsed.unreadable.size() == 9, "bad v2 lines preserved verbatim");
    const std::string saved = Serialize(parsed);
    Expect(saved.rfind(kHeader, 0) == 0, "serialized v2 header first");
    Expect(saved.find("# old comment\n") != std::string::npos &&
               saved.find("bad line\n") != std::string::npos &&
               saved.find("坏 词\t😄\t1\t1\t100\t1\n") != std::string::npos &&
               saved.find("坏汇总\t\t1\t5\t100\t0\n") != std::string::npos,
           "unreadable lines written back");
    Expect(saved.find("只说词\t\t0\t5\t300\t0\n") != std::string::npos,
           "summary row serialized");
    Expect(saved.find("汇总晋升\t\t0\t7\t400\t1\n") != std::string::npos,
           "promoted summary row serialized");
    const auto again = Parse(saved);
    Expect(Serialize(again) == saved, "v2 TSV roundtrip stable");
    Expect(again.words["汇总晋升"].promoted, "promoted summary survives roundtrip");

    const Data legacy = Parse(std::string(kHeaderV1) + "\n旧词\t😄\t2\t100\n旧词\t😊\t1\t200\n");
    Expect(legacy.unreadable.empty(), "v1 header skipped");
    Expect(legacy.words["旧词"].total == 3 && legacy.words["旧词"].records.size() == 2 &&
               !legacy.words["旧词"].promoted,
           "v1 totals sum rows and promoted defaults false");
    const std::string legacy_saved = Serialize(legacy);
    Expect(Serialize(Parse(legacy_saved)) == legacy_saved, "v1 upgrades stably to v2");

    Data capped;
    for (int i = 0; i < 9; ++i) {
      const std::string emoji = std::string(1, static_cast<char>('a' + i));
      Expect(ObserveCommit(capped, "词", emoji, 10 + i), "observe capped emoji");
    }
    Expect(capped.words["词"].records.size() == kMaxEmojisPerWord, "per-word emoji cap");
    Expect(capped.words["词"].total == 9, "emoji eviction does not reduce total");
    bool oldest_gone = true, newest_kept = false;
    for (const auto& record : capped.words["词"].records) {
      if (record.emoji == "a") oldest_gone = false;
      if (record.emoji == "i") newest_kept = true;
    }
    Expect(oldest_gone && newest_kept, "least-count oldest emoji evicted before new record");

    Data many;
    for (size_t i = 0; i < kMaxWords; ++i) {
      Expect(ObserveCommit(many, "w" + std::to_string(i), "", static_cast<long long>(i)),
             "fill word cap");
    }
    Expect(many.words.size() == kMaxWords, "word cap");
    Expect(ObserveCommit(many, "w0", "", 99998) && ObserveCommit(many, "w1", "", 99999),
           "refresh old words before eviction");
    Expect(ObserveCommit(many, "wNew", "", 500), "add word beyond cap");
    Expect(many.words.size() == kMaxWords, "word cap after eviction");
    Expect(many.words.count("w2") == 0, "evicts least recently active word");
    Expect(many.words.count("w0") == 1 && many.words.count("w1") == 1 &&
               many.words.count("wNew") == 1,
           "recently active words kept");
    Expect(many.words["w0"].total == 2 && many.words["w0"].last_active == 99998,
           "updated old word stats");
    Expect(many.words["wNew"].total == 1 && many.words["wNew"].last_active == 500,
           "new word stats restored");
  }
  // Helper type predicates.
  Expect(IsExpandedExtraType(OverflowTypeFor(ExtraKind::kDatetime)), "datetime extra type");
  Expect(IsExpandedExtraType(OverflowTypeFor(ExtraKind::kGreek)), "greek extra type");
  Expect(IsExpandedExtraType(OverflowTypeFor(ExtraKind::kEmoji)), "emoji extra type");
  Expect(std::string(OverflowTypeFor(ExtraKind::kEmoji)) == "cyime_emoji_extra", "emoji extra type name");
  Expect(!IsExpandedExtraType("cyime_datetime"), "primary datetime not expanded-only");
  Expect(!IsExpandedExtraType("phrase"), "phrase not expanded-only");
  // 符号名短叫法：同一个键其余符号标成 cyime_symbol_extra，只在展开页；首屏两个（cyime_symbol）按普通候选，不从展开页来。
  Expect(IsExpandedExtraType(cyime::emoji_limit::kSymbolExtraType), "symbol extra type");
  Expect(std::string(cyime::emoji_limit::kSymbolExtraType) == "cyime_symbol_extra", "symbol extra type name");
  Expect(!IsExpandedExtraType("cyime_symbol"), "primary symbol not expanded-only");
  // 两种符号类型都不是时间日期、希腊字母或表情：这一层不挪它们，保持过滤器摆好的先后（第 3、4 位是首屏两个）。
  {
    auto out = ExtraMenu({
        {"句号", "phrase"}, {"加号", "phrase"}, {"。", "cyime_symbol"}, {"+", "cyime_symbol"},
        {"井号", "phrase"}, {"#", "cyime_symbol_extra"},
    });
    const auto got = JoinOut(out);
    Expect(got == "句号 加号 。 + 井号 #", ("symbols: " + got).c_str());
  }

  if (failures) return 1;
  std::printf("emoji_limit_test: all passed\n");
  return 0;
}
