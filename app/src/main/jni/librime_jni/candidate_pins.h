#pragma once
// 固定候选 (pinned candidates): words the user pinned for a code. A pin either goes to the front (first pinned
// first) or stays at a fixed place in the list (固定在第 N 位); words that are not pinned keep their learned
// order in the places left.
// Shared by CyIME Android (app/src/main/jni/librime_jni) and CyIME Windows (third_party/cyime-engine/policy);
// keep both copies identical. 当前 Android 分支的候选表情有双模式：中文 emoji.json 方案扩展开启（默认）时按
// cyime_emoji_expanded.txt 合成表情并按本地偏好重排，扩充关闭时走上游 cyime_emoji.txt 与旧位置规则并暂停偏好统计；
// 非中文 simplifier 不接管。Windows 副本在另一仓库，待同步。 Storage: <Rime user dir>/cyime_pins.txt, one pin per line,
// "code<TAB>text<TAB>pinned at (Unix seconds)[<TAB>place[<TAB>schema]]"; no place (or 0) = front. schema is the
// schema the word was pinned in (1.16; shown by the settings page, the pin works for the code in any schema as
// before); a pin with a schema always writes its place, 0 for front. Lines starting with # are comments. A reader
// without places reads "time<TAB>place" as the time and treats the pin as a front pin; a reader without schemas
// reads the place up to the tab and ignores the rest.
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace rime { class Candidate; class Context; }

namespace cyime::pins {
// Highest place a pin can be fixed at: three pages of nine.
constexpr int kMaxPlace = 27;

struct Entry { std::string code; std::string text; int place = 0; std::string schema; };  // place 0 = front

// Loads the pins and registers the "cyime_pins" filter. librime's engine appends that filter after every
// schema's own filters (engine.cc, InitializeComponents), so no schema lists it. The same filter also keeps one
// emoji in the candidate bar, third at the earliest (expanded emoji mode: up to 4 per word, first two word groups
// may add expanded-only extras, ordered by local preference; legacy mode: original upstream rules). It also loads
// the expanded emoji table from <user_dir>/opencc/cyime_emoji_expanded.txt (empty when the file is missing).
// Call once after Rime is initialized, before sessions are created.
void Initialize(const std::string& user_dir);
// The code a pin belongs to: a segment's input without the ' and space delimiters.
std::string NormalizeCode(const std::string& input);
// The code of the segment whose candidates are shown; empty when nothing is being composed.
std::string ActiveCode(rime::Context* context);
// Texts pinned for a code (front and fixed places), first pinned first.
std::vector<std::string> Pinned(const std::string& code);
bool IsPinned(const std::string& code, const std::string& text);
// -1 not pinned, 0 pinned to the front, N fixed at place N.
int PinnedPlace(const std::string& code, const std::string& text);
// 1-based place of `text` in the menu of the active code as it is shown now; 0 when not among the first 200.
int MenuPlace(rime::Context* context, const std::string& text);
// Pins (only a text the menu of the active code offers) to the front or unpins `text` for the active code,
// saves the file and refreshes the menu. True when the pin state now is the requested one. `schema` is recorded
// with a new pin (empty: unknown).
bool SetPinned(rime::Context* context, const std::string& text, bool pinned, const std::string& schema = {});
// Same, fixing `text` at `place` (1..kMaxPlace) of the active code's menu. Another pin of the code at that place is
// removed: one place holds one word, so the place shown for a pin is where it is.
bool SetPinnedAt(rime::Context* context, const std::string& text, int place, const std::string& schema = {});
// For the settings page (no composition): pin `text` for `code` at `place` (0 = front, else 1..kMaxPlace),
// or unpin it (a place taken by another pin is replaced, as SetPinnedAt). The menu is not checked; a pin whose
// text the code never offers does nothing.
bool PinCode(const std::string& code, const std::string& text, int place, const std::string& schema = {});
bool UnpinCode(const std::string& code, const std::string& text);
// Every pin, by code, first pinned first, with the schema it was pinned in (empty for pins saved before 1.16).
std::vector<Entry> All();

// 本地个人偏好（emoji_pref.h）：统计每个词与它各表情的上屏次数；强偏好且满足比例时把该表情晋升到第 1 位。
struct CommitOutcome {
  std::string word;
  std::string emoji;
  bool is_emoji = false;
};
// 解析候选对象对应的上屏统计：表情按指针归属表找到原始词，普通词可由指针表或已有统计记录确认。
bool ResolveOutcomeForCandidate(const std::shared_ptr<rime::Candidate>& candidate, CommitOutcome* outcome);
// 在活动菜单前 200 项里按文字找候选，逐个解析；优先命中指针归属表里的那个对象。
bool ResolveOutcomeForText(rime::Context* context, const std::string& text, CommitOutcome* outcome);
// 记一次上屏：word 必填，emoji_or_empty 非空表示选了这个表情；写盘按 2 秒节流。
bool RecordWordCommit(const std::string& word, const std::string& emoji_or_empty);
// 挂上当前 Context 的 commit_notifier（全局最多一条连接，换会话时自动换绑）。
void EnsureCommitHook(rime::Context* context);
// 已处理提交的递增序号，用于判断选词调用是否已经走过 Context::Commit。
std::uint64_t CommitEventSeq();
// 会话销毁前把节流期间尚未落盘的统计补写一次。
void FlushEmojiPrefs();
// 该词是否已把 `emoji` 晋升到候选栏第 1 位。
bool IsPromotedForWord(const std::string& word, const std::string& emoji);
// 一个词的表情候选组按偏好重排（供 ExtraLimitTranslation 与测试复用）。
void ReorderEmojiCandidates(const std::string& word, std::vector<std::string>& emojis);
// 扩充子开关（_cyime_emoji_expanded_off）同步过来的进程级偏好开关：false 时 RecordWordCommit 不记新数据、不写盘。
void SetEmojiPrefsEnabled(bool enabled);
// 主开关 emoji 同步过来的进程级开关：false 时同样暂停 RecordWordCommit（关闭表情期间不累加分母）。
void SetEmojiMasterOn(bool enabled);

namespace detail {
struct Placed { std::string text; int place = 0; };
// The new order of the first texts.size() candidates: indexes into `texts`. Pins (in pin order) found in
// `texts` take their place: front pins first, then everything else in its own order, then each fixed pin is
// put at its place (lowest place first; a place past the end goes last; of two pins at one place the later pinned
// keeps it and the other goes right after). Later copies of a pinned text are dropped.
std::vector<size_t> Arrange(const std::vector<std::string>& texts, const std::vector<Placed>& pins);
}  // namespace detail
}  // namespace cyime::pins
