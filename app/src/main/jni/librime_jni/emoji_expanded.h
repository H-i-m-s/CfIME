#pragma once
// 扩充候选表情映射表（<Rime user dir>/opencc/cyime_emoji_expanded.txt）：
// 中文候选表情扩展开启时，C++ 过滤器（candidate_pins.cc）直接用这张表给普通词合成表情，
// 不再依赖 OpenCC simplifier 展开的表情；扩充关闭时 simplifier 读的是上游常用门槛表 cyime_emoji.txt。
// 文件格式（UTF-8，一行一条）：词<TAB>表情 表情 ...；空行与 # 开头的注释跳过；
// 值按空格拆分、去重、丢弃空串，每词最多 4 个（表本身已保证，这里兜底）。
// 纯 C++17、不依赖 librime，方便独立测试（test/emoji_limit_test.cc）。
#include <algorithm>
#include <cstddef>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace cyime::emoji_expanded {

inline constexpr std::size_t kMaxPerWord = 4;

inline std::unordered_map<std::string, std::vector<std::string>> Parse(const std::string& text) {
  std::unordered_map<std::string, std::vector<std::string>> table;
  std::size_t start = 0;
  while (start < text.size()) {
    const auto newline = text.find('\n', start);
    const auto end = newline == std::string::npos ? text.size() : newline;
    std::string line = text.substr(start, end - start);
    start = newline == std::string::npos ? text.size() : newline + 1;
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty() || line.front() == '#') continue;
    const auto tab = line.find('\t');
    if (tab == std::string::npos || tab == 0) continue;
    const std::string word = line.substr(0, tab);
    std::vector<std::string> parsed;
    std::size_t pos = tab + 1;
    while (pos < line.size() && parsed.size() < kMaxPerWord) {
      while (pos < line.size() && (line[pos] == ' ' || line[pos] == '\t')) ++pos;
      if (pos >= line.size()) break;
      const auto space = line.find_first_of(" \t", pos);
      const auto stop = space == std::string::npos ? line.size() : space;
      std::string emoji = line.substr(pos, stop - pos);
      pos = space == std::string::npos ? line.size() : space + 1;
      if (emoji.empty()) continue;
      if (std::find(parsed.begin(), parsed.end(), emoji) != parsed.end()) continue;
      parsed.push_back(std::move(emoji));
    }
    if (parsed.empty()) continue;
    auto& emojis = table[word];
    for (auto& emoji : parsed) {
      if (emojis.size() >= kMaxPerWord) break;
      if (std::find(emojis.begin(), emojis.end(), emoji) == emojis.end()) {
        emojis.push_back(std::move(emoji));
      }
    }
  }
  return table;
}

}  // namespace cyime::emoji_expanded
