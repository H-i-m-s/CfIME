--[[
  CyIME：符号名短叫法出符号（开关同「打符号名出符号」cyime_symbol_names；关着时 tags_match 返回 false，Rime 整个跳过）。
  整段输入正好是一个触发键（app/data/cyime_symbol_short_triggers.lua，由 tools/symbols/build_symbol_short_triggers.py 生成）时：
  - 排名最前的两个符号名各取第一个写法，插到第 3、4 个候选（前两个普通候选保留不动，候选不够就按顺序接在后面）：
    jia → +（加号），jiajian / zhengfu → ±，jian → - †（减号 剑号），jh → 。 +（句号 加号）；
  - 同一个符号名的其余写法、排名靠后的命中项，全部放到流末尾，类型 cyime_symbol_extra（emoji_limit.h 登记为仅展开页）；
  - 首屏那两个类型是 cyime_symbol，不用 simplified（那是表情和符号名滤镜的产物，会被当表情处理）；
  - 原流里 OpenCC 符号名滤镜补出的同字形符号（如 jh 时 加号 后面的 +）由这里接手，不留两份：首屏的挪到第 3、4 位，
    其余的在末尾以展开页项出现一次；只收这种符号候选，普通词本身不删，候选文字就是符号字形本身。
  怎么认触发键（只查整键，没命中就原样放行所有候选）：
  - 26 键全拼：纯小写字母输入去掉空格、分号、撇号后直接查（jia、jiajian、zhengfu、jh）；
  - 双拼（方案带 cyime_rare_double_pinyin，字母是键码，jj 读 jian）：不按输入查，改用第一个候选的读法：
    comment，或 preedit（preedit_format 换成全拼；编码显示双拼键时按抄出的 cyime_double_pinyin_reading 换），同 cyime_greek_letters.lua；
  - 其他方案（九键、14 键的数字或合并键）的输入不是小写字母，也走第一个候选的 comment / preedit。
--]]
local OPTION = "cyime_symbol_names"
local POSITION = 3
local SYMBOL_TYPE = "cyime_symbol"
local EXTRA_TYPE = "cyime_symbol_extra"

local TRIGGERS = require("cyime_symbol_short_triggers")

-- 去掉音节分隔（空格、分号、撇号），全是小写字母时返回，否则 nil。
local function key_of(text)
  if not text or text == "" then return nil end
  local key = text:gsub("[%s';]", "")
  return key:match("^%l+$")
end

local function lookup(text)
  local key = key_of(text)
  return key and TRIGGERS[key]
end

local function init(env)
  local config = env.engine.schema.config
  env.symbol_short_double_pinyin = config:get_bool("cyime_rare_double_pinyin") == true
  -- 「编码显示双拼键」开着时编码显示规则是空的，候选的 preedit 就是双拼键；设置把原来的规则抄在
  -- cyime_double_pinyin_reading，按它换回全拼再比对（SpellingPatches.rawPreeditLines）。
  local rules = env.symbol_short_double_pinyin and config:get_list("cyime_double_pinyin_reading")
  if rules and rules.size > 0 then
    env.symbol_short_reading = Projection()
    env.symbol_short_reading:load(rules)
  end
end

local function reading(env, preedit)
  if env.symbol_short_reading and preedit and preedit ~= "" then return env.symbol_short_reading:apply(preedit, true) end
  return preedit
end

-- 命中项分成首屏（前两个符号名的第一个写法）和流末尾的展开页项（其余写法与靠后的命中项），以及这个键下的全部字形。
local function split(entries)
  local visible, extras, glyphs = {}, {}, {}
  for i, entry in ipairs(entries) do
    for j = 2, #entry do
      local glyph = entry[j]
      glyphs[glyph] = true
      if i <= 2 and j == 2 then
        visible[#visible + 1] = glyph
      else
        extras[#extras + 1] = glyph
      end
    end
  end
  return visible, extras, glyphs
end

local function filter(input, env)
  local context = env.engine.context
  local seg = context.composition:back()
  if not seg then
    for cand in input:iter() do yield(cand) end
    return
  end
  local typed = context.input:sub(seg.start + 1, seg._end)
  -- 26 键全拼按输入查；双拼的字母是键码（jj 是 jian），不按输入查，等第一个候选的读法。
  local entries = not env.symbol_short_double_pinyin and lookup(typed) or nil
  local visible, extras, glyphs
  if entries then visible, extras, glyphs = split(entries) end
  local index, kept = 0, 0
  local visible_pending, present = true, {}
  local function emit_visible()
    if not visible_pending then return end
    visible_pending = false
    for _, glyph in ipairs(visible) do
      yield(Candidate(SYMBOL_TYPE, seg.start, seg._end, glyph, ""))
    end
  end
  for cand in input:iter() do
    index = index + 1
    if not entries and index == 1 and cand._end == seg._end then
      entries = lookup(cand.comment) or lookup(reading(env, cand.preedit))
      if entries then visible, extras, glyphs = split(entries) end
    end
    if not entries then
      yield(cand)
    elseif not (cand.type == "simplified" and glyphs[cand.text]) then
      -- 同字形的 OpenCC 符号候选由这里接手（首屏或末尾只出一份），其余候选照原样、原顺序放行。
      if kept == POSITION - 1 then emit_visible() end
      present[cand.text] = true
      yield(cand)
      kept = kept + 1
    end
  end
  if not entries then return end
  emit_visible()
  for _, glyph in ipairs(extras) do
    if not present[glyph] then
      present[glyph] = true
      yield(Candidate(EXTRA_TYPE, seg.start, seg._end, glyph, ""))
    end
  end
end

local function tags_match(seg, env)
  return env.engine.context:get_option(OPTION)
end

return { init = init, func = filter, tags_match = tags_match }
