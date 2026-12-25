--[[
  CyIME：符号名短叫法与口语别名出符号（开关同「打符号名出符号」cyime_symbol_names；关着时 tags_match 返回 false，Rime 整个跳过）。
  触发键表 app/data/cyime_symbol_short_triggers.lua 由 tools/symbols/build_symbol_short_triggers.py 生成，
  既有正式符号名的短叫法拼音，也有 app/data/cyime_symbol_aliases.tsv 的人工口语别名
  （单字全拼也收，如 男 → nan 出 ♂、女 → nv / nu 出 ♀；别名只走这一层，不占 OpenCC 符号名滤镜的第 2 位）。
  整段输入正好是一个触发键时：
  - 排名最前的两个符号名各取第一个写法，插到第 3、4 个候选（前两个普通候选保留不动，候选不够就按顺序接在后面）：
    jia → +（加号），jiajian / zhengfu → ±，jian → - †（减号 剑号），jh → 。 +（句号 加号）；
  - 同一个符号名的其余写法、排名靠后的命中项，全部放到流末尾，类型 cyime_symbol_extra（emoji_limit.h 登记为仅展开页）；
  - 首屏那两个类型是 cyime_symbol，不用 simplified（那是表情和符号名滤镜的产物，会被当表情处理）；
  - 原流里 OpenCC 符号名滤镜补出的同字形符号（如 jh 时 加号 后面的 +）由这里接手，不留两份：首屏的挪到第 3、4 位，
    其余的在末尾以展开页项出现一次；只收这种符号候选，普通词本身不删，候选文字就是符号字形本身。
  怎么认触发键（只查整键，没命中就原样放行所有候选）：
  - 输入就是拼音字母的方案按输入查（去掉空格、分号、撇号）：26 键全拼 rime_ice、14 键全拼侧滑的精确字母（小写就是精确读音）、
    五笔拼音的拼音那半边（同 cyime_greek_letters.lua）；
  - 没直接命中时缓冲流开头最多 LOOKUP_BUFFER（8）个候选，在其中找正好覆盖整段输入（cand._end == seg._end）
    且 candidate_lookup 能匹配触发键的普通候选来取触发项，找到即停，缓冲过的候选照常放行（与后续候选走同一份处理）；
    找不到则整流原样透传；
  - 双拼（方案标了 cyime_rare_double_pinyin，或 schema/input_scheme 是 double_pinyin，或九键双拼的 t9/double_pinyin）
    的字母是键码（jj 是 jian），不按输入查，改用候选的读法：26 键双拼看 preedit（preedit_format 换成全拼；
    编码显示双拼键时按抄出的 cyime_double_pinyin_reading 投影换回），14 键双拼、九键双拼、自建合并键布局看 comment；
    九键全拼（数字）也靠 comment；
  - 九键全拼（数字）、14 键合并键（大写）、双拼：输入不是小写全拼，按候选的 comment（词库读音，各方案 spelling_hints
    给出，如 jia jian，九键 nan 的 comment 就是 nan）；comment 带括号、数字、英文词或为空时不是全拼，放过；
  - 14 键全拼、九键的 preedit 是键码（大写合并键或数字），不当全拼读。
--]]
local OPTION = "cyime_symbol_names"
local POSITION = 3
local SYMBOL_TYPE = "cyime_symbol"
local EXTRA_TYPE = "cyime_symbol_extra"
local LOOKUP_BUFFER = 8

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
  -- 双拼：26 键双拼标 cyime_rare_double_pinyin，14 键双拼和九键双拼模板标 schema/input_scheme: double_pinyin，
  -- 九键双拼另有 t9/double_pinyin。字母是键码（jj 是 jian），不按输入查表。
  env.symbol_short_double_pinyin = config:get_bool("cyime_rare_double_pinyin") == true
    or config:get_bool("t9/double_pinyin") == true
    or config:get_string("schema/input_scheme") == "double_pinyin"
  -- 「编码显示双拼键」开着时编码显示规则是空的，候选的 preedit 就是双拼键；设置把原来的规则抄在
  -- cyime_double_pinyin_reading，按它换回全拼再比对（SpellingPatches.rawPreeditLines）。
  local rules = env.symbol_short_double_pinyin and config:get_list("cyime_double_pinyin_reading")
  if rules and rules.size > 0 then
    env.symbol_short_reading = Projection()
    env.symbol_short_reading:load(rules)
  end
  -- 候选的 preedit 能当全拼读的只有 26 键双拼（preedit_format 换成全拼，或上面投影换回）；14 键（合并键）、九键（数字）
  -- 和自建合并键布局（preedit_format 为空）的 preedit 是键码，不拿来查，这些方案靠候选注释（comment，词库读音）。
  local preedit_format = env.symbol_short_double_pinyin and config:get_list("translator/preedit_format") or nil
  env.symbol_short_preedit = env.symbol_short_reading ~= nil
    or (preedit_format ~= nil and preedit_format.size > 0 and config:get_bool("cyime_rare_merged_keys") ~= true
        and config:get_bool("t9/double_pinyin") ~= true)
end

local function reading(env, preedit)
  if env.symbol_short_reading and preedit and preedit ~= "" then return env.symbol_short_reading:apply(preedit, true) end
  return preedit
end

-- 第一个候选的读法：comment（词库读音，全拼小写、音节用空格隔开）优先，26 键双拼再看 preedit。
local function candidate_lookup(env, cand)
  local row = lookup(cand.comment)
  if row then return row end
  if env.symbol_short_preedit then return lookup(reading(env, cand.preedit)) end
  return nil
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
  -- 26 键全拼、14 键侧滑的精确字母、五笔拼音按输入查；双拼的字母是键码（jj 是 jian），九键是数字，14 键合并键是大写，
  -- 不按输入查，改在流开头缓冲几个候选，找正好覆盖整段输入、读法能对上触发键的那个（九键 nan 的 comment 是 nan）。
  local entries = not env.symbol_short_double_pinyin and lookup(typed) or nil
  local visible, extras, glyphs = {}, {}, {}
  if entries then visible, extras, glyphs = split(entries) end
  local kept = 0
  local visible_pending, present = true, {}
  local function emit_visible()
    if not visible_pending then return end
    visible_pending = false
    for _, glyph in ipairs(visible) do
      yield(Candidate(SYMBOL_TYPE, seg.start, seg._end, glyph, ""))
    end
  end
  -- 缓冲出来的候选和后续流里的候选都走这一份处理：同字形的 OpenCC 符号候选跳过（首屏或末尾只出一份），
  -- 其余候选照原样、原顺序放行；数到第 POSITION - 1 个普通候选时把首屏符号插在它后面。
  local function process(cand)
    if not entries then
      yield(cand)
      return
    end
    if cand.type == "simplified" and glyphs[cand.text] then return end
    if kept == POSITION - 1 then emit_visible() end
    present[cand.text] = true
    yield(cand)
    kept = kept + 1
  end
  local buffering = entries == nil
  local head = {}
  local function flush_head()
    local items = head
    head = {}
    for _, cand in ipairs(items) do process(cand) end
  end
  for cand in input:iter() do
    if not buffering then
      process(cand)
    else
      head[#head + 1] = cand
      if cand._end == seg._end then
        entries = candidate_lookup(env, cand)
        if entries then
          visible, extras, glyphs = split(entries)
          buffering = false
          flush_head()
        end
      end
      if buffering and #head >= LOOKUP_BUFFER then
        buffering = false
        flush_head()
      end
    end
  end
  if buffering then
    buffering = false
    flush_head()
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
