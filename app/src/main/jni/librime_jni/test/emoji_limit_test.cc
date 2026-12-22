// 候选栏里的表情最多一个、最早排第三；每个普通词只留第一个表情，其余进展开页（emoji_limit.h）。
// No librime: g++ -std=c++17 -I.. emoji_limit_test.cc && ./a.out
// The menu loop below is the one ExtraLimitTranslation (candidate_pins.cc) runs over Rime's candidates.
#include "../emoji_limit.h"
#include <cstdio>
#include <deque>
#include <set>
#include <string>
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

static std::vector<OutItem> ExtraMenu(const std::vector<TypedItem>& source, bool pinned_emoji = false) {
  ExtraPlacement placement(pinned_emoji);
  std::vector<OutItem> shown;
  std::set<std::string> seen_extras;
  std::string held_datetime, held_greek, held_emoji;
  std::deque<OutItem> deferred;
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
    const auto& item = source[next++];
    const auto kind = ClassifyItem(item);
    if ((kind == ExtraKind::kDatetime || kind == ExtraKind::kGreek) &&
        !seen_extras.insert(item.text).second) {
      continue;
    }
    switch (placement.Offer(kind)) {
      case ExtraPlacement::Action::kShow:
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

  // kaixin: 开心 😄 😊 凯欣 开 🥳 -> 😄 is 开心's first emoji and goes third in the bar; 😊 (same word) dropped;
  // 🥳 is 开's first emoji and goes to the expanded page.
  {
    auto out = ExtraMenu({
        {"开心", "phrase"}, {"😄", "simplified"}, {"😊", "simplified"},
        {"凯欣", "phrase"}, {"开", "phrase"}, {"🥳", "simplified"},
    });
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 😄 开 🥳[E]", ("kaixin: " + got).c_str());
  }
  // An emoji already third or later keeps its place; the second emoji of the same word is dropped.
  {
    auto out = ExtraMenu({
        {"好的", "phrase"}, {"浩荡", "phrase"}, {"号的", "phrase"}, {"👌", "simplified"},
        {"🙆‍♂️", "simplified"}, {"好", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "好的 浩荡 号的 👌 好", ("hao de: " + got).c_str());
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
  // A word's second emoji is dropped even when its first one itself only went to the expanded page.
  {
    auto out = ExtraMenu({
        {"赞", "phrase"}, {"👍", "simplified"}, {"🙌", "simplified"}, {"站", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "赞 站 👍", ("same word second emoji: " + got).c_str());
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
    Expect(got == "星号 ★ ☆ ⭐ 心", ("symbols: " + got).c_str());
  }
  // A pinned emoji counts as the one in the bar: other words' first emoji are expanded-only.
  {
    auto out = ExtraMenu({
        {"开心", "phrase"}, {"😄", "simplified"}, {"凯欣", "phrase"}, {"开", "phrase"},
    }, true);
    const auto got = JoinOut(out);
    Expect(got == "开心 凯欣 开 😄[E]", ("pinned emoji: " + got).c_str());
  }
  // zhu: only 猪's 🐷 enters the bar; 🐖 (same word) is dropped; 祝's ㊗️ stays expanded-only after 4 ordinary words.
  {
    auto out = ExtraMenu({
        {"住", "phrase"}, {"主", "phrase"}, {"猪", "phrase"}, {"🐷", "simplified"},
        {"🐖", "simplified"}, {"祝", "phrase"}, {"㊗️", "simplified"},
        {"注", "phrase"}, {"助", "phrase"},
    });
    const auto got = JoinOut(out);
    Expect(got == "住 主 猪 🐷 祝 ㊗️[E] 注 助", ("zhu: " + got).c_str());
  }
  // Long menu: one emoji in the bar; each later word's first emoji is expanded-only.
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
    Expect(extra_emoji == 19, "other words' first emoji expanded in a long menu");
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
