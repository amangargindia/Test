// Plays the website (the published pages in a real browser) and the Kindle (the plugin's own Lua) for LiveTest.
const http = require('http'), fs = require('fs'), path = require('path'), { spawnSync } = require('child_process');
const ROOT = process.env.RUSREADER, launch = require(ROOT + '/tests/launch.cjs');
http.createServer((q, r) => { const f = path.join(ROOT, decodeURIComponent(new URL(q.url, 'http://x').pathname)); if (!f.startsWith(ROOT) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) { r.writeHead(404); return r.end(); } r.writeHead(200, { 'Content-Type': f.endsWith('.html') ? 'text/html; charset=utf-8' : 'application/octet-stream' }); fs.createReadStream(f).pipe(r); }).listen(8792, '127.0.0.1');
let ctx = null; const errors = [];
async function site(o) {
  if (!ctx) { const b = await launch(); ctx = await b.newContext(); await ctx.addInitScript(() => { window.__LEXI_OVERRIDES = { gistToken: 'test-token-0123456789abcdef', cloudUrl: 'http://127.0.0.1:8791/', llmKey: '' }; }); }
  const p = await ctx.newPage(); p.on('pageerror', e => errors.push(e.message)); p.on('dialog', d => d.accept());
  await p.clock.setFixedTime(new Date(o.time));
  await p.goto('http://127.0.0.1:8792/' + (o.page || 'settings.html'));
  await p.waitForFunction(() => typeof isSyncing !== 'undefined' && !isSyncing && words.length > 5, null, { timeout: 30000 }); await p.waitForTimeout(250); await p.waitForFunction(() => !isSyncing && !readerSyncing);
  const out = await p.evaluate(async o => {
    for (const a of o.acts || []) {
      if (a.do === 'review') { const w = wordForLemma(a.l); if (w && (w.status === 'learning' || w.status === 'known')) applyCardRating(w, a.g, todayStr(), false); }
      if (a.do === 'status') setLemmaStatus(a.l, a.to, 'from the site');
      if (a.do === 'rule') { cfg[a.key] = a.v; }
    }
    if ((o.acts || []).length) { saveLocal(true); hasUnsyncedCloud = true; }
    const ok = await syncWithCloud(true); const ok2 = await syncReaderDoc();
    return { ok, ok2, applied: Object.keys(kindleApplied()), done: Object.keys(readerDoc.done), tags: readerDoc.tags, fix: readerDoc.fix, activity: activityLog, rules: buildRulesPayload(),
      words: liveWords().filter(w => wordForLemma(w.word) === w) /* of doubles such as небо and нёбо, the row in use */.map(w => [normForm(w.word), w.status, w.reps || 0, w.interval || 0, w.nextReview || '', w.lapses || 0, w.easeFactor || 2.5, w.meaning || '']) };
  }, o);
  await p.close(); out.errors = errors.splice(0); return out;
}
let br = null;
function kindle(o) { fs.writeFileSync(__dirname + '/kin.json', JSON.stringify(o)); const r = spawnSync('luajit', [__dirname + '/kindle.lua'], { cwd: ROOT, encoding: 'utf8', maxBuffer: 1e9 }); if (r.status) throw new Error(r.stderr); return JSON.parse(r.stdout); }
http.createServer((q, r) => { let b = ''; q.on('data', d => b += d); q.on('end', async () => { try { const o = JSON.parse(b); if (o.fresh && ctx) { await ctx.browser().close(); ctx = null; } const x = q.url === '/site' ? await site(o) : kindle(o); r.writeHead(200, { 'Content-Type': 'application/json' }); r.end(JSON.stringify(x)); } catch (e) { r.writeHead(500); r.end(String(e.stack)); } }); }).listen(8790, '127.0.0.1', () => console.log('rig up'));
