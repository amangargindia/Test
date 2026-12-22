-- Plays random days through the Kindle's own logic (RusReader, kindle/rusreader.koplugin/rr_core.lua) and writes down
-- what came out; LuaParityTest.kt plays the same days through Core.kt and compares every step.
-- Run in a RusReader checkout:  luajit <Focus>/russian/src/test/lua/make_scenarios.lua | gzip -9n > <Focus>/russian/src/test/resources/lua-scenarios.bin
package.path = "tests/kindle/?.lua;" .. package.path
local json = require("minijson")
local Core = dofile("kindle/rusreader.koplugin/rr_core.lua")
math.randomseed(20261222)
local R = math.random
local function pick(t) return t[R(#t)] end
local lemmas = { "и", "в", "дом", "книга", "школа", "улица", "идти", "читать", "стать", "сталь", "новый", "большой", "мама", "брат", "письмо", "стол", "окно", "город", "музей", "вопрос", "ёж", "кто-то", "говорить", "видеть", "еда", "мир" }
local forms = { ["дом"] = { "дом", "дома", "доме" }, ["книга"] = { "книга", "книгу", "Книги" }, ["школа"] = { "школа", "школе", "школу" }, ["улица"] = { "улице", "улица" }, ["идти"] = { "идёт", "идут", "шёл" },
  ["читать"] = { "читает", "читал" }, ["стать"] = { "стал", "стала" }, ["сталь"] = { "сталь" }, ["новый"] = { "новый", "новую" }, ["большой"] = { "большой", "большом" }, ["мама"] = { "мама", "маме", "Маму" }, ["ёж"] = { "Ёж", "ежа" }, ["кто-то"] = { "Кто-то" } }
local function form_of(l) return pick(forms[l] or { l }) end
local STAT = { "new", "learning", "known", "dont_know", "ignored", "known", "learning" }
local function day(n) return Core.add_days("2026-12-10", n) end

local function make_data()
  local rows = {}
  for i, l in ipairs(lemmas) do
    if R(10) > 1 then
      local s = pick(STAT)
      local card = s == "learning" or s == "known"
      rows[#rows + 1] = { "w" .. i, l, "meaning " .. i, i * 10, s, card and R(0, 6) or 0, card and R(0, 5) or 0, card and (130 + R(0, 170)) / 100 or 2.5, card and R(0, 60) or 0, card and R(4) > 1 and day(R(-9, 9)) or "", card and R(3) > 1 and day(R(-9, 0)) or "" }
    end
  end
  return { packed = { v = 5, k = { "id", "word", "meaning", "rank", "status", "reps", "lapses", "easeFactor", "interval", "nextReview", "lastReviewed" }, rows = rows },
    kindleApplied = {}, rules = { gradReps = R(1, 5), readerAutoKnown = R(2) == 1, vocabLimit = 1000, promptTopic = "море", llmEffort = "minimal" } }
end
local function make_story(n)
  local s, f = {}, {}
  for i = 1, R(4, 9) do
    local w = {}
    for _ = 1, R(3, 7) do local l = pick(lemmas); local x = form_of(l); w[#w + 1] = x; f[Core.norm(x)] = { l, pick(lemmas) } end
    w[#w + 1] = pick({ "Иван", "Анна" })
    s[i] = { ru = (R(3) == 1 and "— " or "") .. table.concat(w, " ") .. pick({ ".", "!", "?", "…" }), en = "Sentence " .. i, gr = "" }
  end
  return { id = "s" .. n, title = "Story " .. n, createdAt = day(-n) .. "T08:00:00.000Z", s = s, f = f, n = { "иван" }, g = { ["город"] = "town" }, sum = {}, cov = { pct = 95.5 } }
end

local function dump(st, today)
  local words = {}
  for _i, l in ipairs(lemmas) do
    l = Core.norm(l)
    local w = Core.srs_of(st, l)
    words[#words + 1] = { l, Core.status_of(st, l), w.s, w.n or "", w.r or 0, w.lr or "", w.iv or 0, w.lp or 0, w.ef or 2.5, Core.meaning_of(st, nil, l) }
  end
  local function names(t) local o = {}; for _i, c in ipairs(t) do o[#o + 1] = c.lemma end return table.concat(o, " ") end
  local stories = {}
  for _i, s in ipairs(st.reader.stories) do
    local a, b = Core.story_word_lists(st, s)
    stories[#stories + 1] = { s.id, table.concat(a, " "), table.concat(b, " "), Core.is_done(st, s.id) and 1 or 0, table.concat(Core.tags_of(st, s.id), ",") }
  end
  local un = {}
  for _i, s in ipairs(Core.unread(st)) do un[#un + 1] = s.id end
  return { words = words, due = names(Core.cards_for(st, "due", today)), learning = names(Core.cards_for(st, "learning", today)), known = names(Core.cards_for(st, "known", today)), stories = stories, unread = table.concat(un, " "),
    grad = Core.setting(st, "gradReps"), auto = Core.setting(st, "readerAutoKnown"), effort = Core.setting(st, "llmEffort"), topic = Core.setting(st, "promptTopic"), size = Core.setting(st, "storyLengthWords") }
end

local out = {}
for sc = 1, 60 do
  local data = make_data()
  local stories = { make_story(1), make_story(2), make_story(3) }
  local reader = { stories = stories, done = { s3 = "2026-12-09T00:00:00.000Z" }, fix = { ["стала"] = { l = "сталь", t = "2026-12-08T00:00:00.000Z" } }, tags = { s2 = { t = { "море" }, at = "2026-12-12T00:00:00.000Z" } } }
  local st = Core.new_state()
  st.words = Core.word_index(data)
  st.reader = reader
  for _i, d in ipairs(Core.SETTINGS) do st.rules[d.key] = Core.clean_setting(d.key, data.rules[d.key]) end
  Core.rebuild_overlay(st)
  local n, d, sec, last = 0, 0, 0, nil
  local clock = { now = function() sec = sec + 1; return string.format("%sT10:%02d:%02d.000Z", day(d), math.floor(sec / 60), sec % 60) end, id = function() n = n + 1; return "e" .. n end }
  local texts = {}
  for _i, s in ipairs(stories) do
    local para, toks = {}, {}
    for _j, p in ipairs(Core.paragraphs(s)) do para[#para + 1] = table.concat(p, ",") end
    for _j, t in ipairs(Core.story_tokens(s)) do toks[#toks + 1] = t.form .. "/" .. t.s .. "/" .. Core.lemma_of(st, s, t.form) .. "/" .. table.concat(Core.readings_of(s, t.form), "+") end
    texts[#texts + 1] = { table.concat(para, " "), table.concat(toks, " ") }
  end
  local steps = {}
  local first = dump(st, day(d))
  for _ = 1, 40 do
    local op, ev, res = R(12), nil, nil
    local rec
    if op <= 3 then
      local s = pick(stories); local k = R(#Core.story_tokens(s)); local again = last and R(2) == 1
      if again then s, k = last.s, last.k end
      local l, _f, _s, _c, e = Core.tap(st, clock, s, k, again and last.l or nil)
      rec = { op = "tap", story = s.id, n = k, last = again and last.l or json.null, lemma = l }; ev = e
      last = { s = s, k = k, l = l }
    elseif op <= 6 then
      local l = Core.norm(pick(lemmas)); local g = pick({ "again", "good", "good", "graduate" })
      res, ev = Core.review(st, clock, l, g, day(d)); rec = { op = "review", l = l, g = g, out = res or json.null }
    elseif op == 7 then
      local l, to = Core.norm(pick(lemmas)), pick({ "new", "learning", "known", "ignored" }); local _c
      _c, ev = Core.set_status(st, clock, l, to, "mine"); rec = { op = "status", l = l, to = to }
    elseif op == 8 then
      local k = pick({ "gradReps", "readerAutoKnown", "llmEffort", "promptTopic", "storyLengthWords" })
      local v = ({ gradReps = R(0, 60), readerAutoKnown = R(2) == 1, llmEffort = pick({ "low", "max", "bogus" }), promptTopic = pick({ " кот ", "" }), storyLengthWords = R(1, 2000) })[k]
      local _c; _c, ev = Core.set_setting(st, clock, k, v); rec = { op = "set", key = k, v = v }
    elseif op == 9 then
      local s = pick(stories); local _c
      if R(2) == 1 then _c, ev = Core.mark_done(st, clock, s.id); rec = { op = "done", story = s.id }
      else local t = { pick({ "Кафе", "море", "travel" }), pick({ " Лес ", "море", "#x" }) }; _c, ev = Core.set_tags(st, clock, s.id, t); rec = { op = "tags", story = s.id, tags = t } end
    elseif op == 10 then
      local f, l = pick({ "стал", "стала", "дома" }), pick({ "стать", "сталь", "дом" }); local _c
      _c, ev = Core.set_fix(st, clock, f, l); rec = { op = "fix", f = f, l = l }
    elseif op == 11 then
      local s = pick(stories); local a = R(#Core.story_tokens(s)); local b = math.min(#Core.story_tokens(s), a + 6); local t = {}
      for i = a, b do t[#t + 1] = i end
      local evs = {}; local c = Core.auto_known(st, clock, s, t, {}, evs); rec = { op = "auto", story = s.id, from = a, to = b, count = c }
    else
      if R(2) == 1 then d = d + R(1, 2); sec = 0; rec = { op = "day", day = day(d) }
      else
        local ids = {}
        for _i, e in ipairs(st.events) do if R(3) == 1 then st.applied[e.id] = true; ids[#ids + 1] = e.id end end
        Core.rebuild_overlay(st); rec = { op = "apply", ids = table.concat(ids, " ") }
      end
    end
    rec.ev = ev or json.null
    rec.at, rec.idn = sec, n
    rec.after = dump(st, day(d))
    steps[#steps + 1] = rec
  end
  out[#out + 1] = { data = data, reader = reader, texts = texts, first = first, steps = steps }
end
io.write(json.encode(out))
