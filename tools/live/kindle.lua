package.path = "tests/kindle/?.lua;" .. package.path
local json = require("minijson"); local Core = dofile("kindle/rusreader.koplugin/rr_core.lua")
local S = arg[0]:match("^.*/")
local function read(f) local h = io.open(f); if not h then return nil end; local t = h:read("*a"); h:close(); return t end
local function write(f, t) local h = assert(io.open(f, "w")); h:write(t); h:close() end
local o = json.decode(read(S .. "kin.json")); local st = Core.new_state(); local old = not o.fresh and read(S .. "kstate.json")
local ncount = 0
if old then local k = json.decode(old); st.events = k.events or {}; ncount = k.n or 0 end
local function http(q, body)
  if body then write(S .. "kbody.json", body) end
  local p = io.popen("curl -s -w '\n%{http_code}' -H 'x-lexi-token: test-token-0123456789abcdef' 'http://127.0.0.1:8791/" .. q .. "'" .. (body and (" -d @" .. S .. "kbody.json") or "")); local t = p:read("*a"); p:close()
  local b, c = t:match("^(.*)\n(%d+)$"); return json.decode(b), tonumber(c)
end
local cloud = { get = function(d) local r = http("?doc=" .. d); return r.content, r.updatedAt end,
  put = function(d, c, base) local r, code = http("", json.encode({ doc = d, content = c, baseUpdatedAt = base })); if code == 409 then return nil, { code = "RR-SYNC-409" } end; return r.updatedAt, code ~= 200 and { code = "X" } or nil end }
local t = o.epoch; local clock = { now = function() t = t + 1; return Core.iso_now(t) end, id = function() ncount = ncount + 1; return "k" .. ncount end }
assert(Core.sync(st, cloud, t)); local made = {}; local day = o.day
for _, a in ipairs(o.acts or {}) do local before = #st.events
  if a["do"] == "review" then Core.review(st, clock, a.l, a.g, day) elseif a["do"] == "status" then Core.set_status(st, clock, a.l, a.to, "from the Kindle") elseif a["do"] == "rule" then Core.set_setting(st, clock, a.key, a.v) elseif a["do"] == "tags" then Core.set_tags(st, clock, a.sid, a.tags) end
  for i = before + 1, #st.events do made[#made + 1] = st.events[i].id end end
local res, err = Core.sync(st, cloud, t + 5); if not res then error(err.code) end
write(S .. "kstate.json", json.encode({ events = st.events, n = ncount }))
local words = {}; for _, l in ipairs(o.ask or {}) do local w = Core.srs_of(st, l); words[#words + 1] = { l, Core.status_of(st, l), w.reps or 0, w.iv or w.interval or 0 } end
io.write(json.encode({ made = made, pending = res.pending, unread = res.unread, words = words, due = #Core.due_cards(st, day) }))
