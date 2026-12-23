package app.focusproject.life

/**
 * How a report looks: on a phone in light or dark, and on A4 paper, where it is always light. The last two rules are
 * for a WebView older than version 88, which has no gaps between flex items and cuts a grid in the middle of a box.
 */
internal object ReportStyle {
    private const val LIGHT = "--bg:#f3f3f1;--card:#fff;--ink:#1b1b1b;--mute:#666;--line:#e2e2de;--plate:#efefec;--s1:#257de0;--s2:#f47230;--s3:#00b894;--s4:#f2a600;--s5:#ee7fac;--s6:#008a17;--s7:#6a4ce2;--s8:#ec4647;" +
        "--h0:#ececea;--h1:#cce3fd;--h2:#7fb6f3;--h3:#257de0;--h4:#0e3d7e;--other:#9aa0a6;--bad:#c62828;--good:#1b7a34;--brk:rgba(255,255,255,.6);--jou:#7e57c2;--mon:#0b8043;--hab:#d9480f;--cal:#1e6fd9;--off:#008c8c;--home:#b26a00;--in:#00a37a;--out:#f47230;--on:#fff;--oa:#fff"
    private const val DARK = "--bg:#101010;--card:#1a1a1a;--ink:#efefef;--mute:#a0a0a0;--line:#343434;--plate:#262626;--s1:#338ced;--s2:#e76624;--s3:#00a888;--s4:#d28e05;--s5:#e24d8b;--s6:#0aac23;--s7:#9887ef;--s8:#eb6263;" +
        "--h0:#2a2a2a;--h1:#0e3d7e;--h2:#1f63b4;--h3:#338ced;--h4:#a9d0fb;--other:#7d8288;--bad:#ff8a80;--good:#7bd88f;--brk:rgba(0,0,0,.5);--jou:#b39ddb;--mon:#5dbb7d;--hab:#ff8a50;--cal:#78b0f5;--off:#4dd0c8;--home:#ffc04d;--in:#2fa866;--out:#e76624;--on:#fff;--oa:#141414"

    fun page(title: String, foot: String, body: String, dark: Boolean) = """<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${ReportArt.esc(title)}</title><style>
:root{${if (dark) DARK else LIGHT}}
*{box-sizing:border-box}
body{margin:0 auto;padding:12px;background:var(--bg);color:var(--ink);font:15px/1.5 Roboto,system-ui,sans-serif;max-width:860px;-webkit-print-color-adjust:exact;print-color-adjust:exact;overflow-wrap:break-word}
h1,h2,h3,p,figure,blockquote{margin:0}
.top{position:relative;overflow:hidden;border-radius:22px;padding:22px 20px 20px;margin-bottom:12px;color:#fff;background:#23407e linear-gradient(115deg,#1b5fc0 0%,#4b3fae 52%,#8e3b8a 100%)}
.top .kick{font-size:12px;font-weight:600;letter-spacing:.09em;text-transform:uppercase;opacity:.85}
.top h1{font-size:28px;line-height:1.15;font-weight:700;margin-top:3px}
.top .lead{font-size:17px;line-height:1.4;font-weight:500;margin-top:12px}
.top .sum{font-size:14px;margin-top:6px;opacity:.94}
.top .chips{display:flex;flex-wrap:wrap;gap:6px;margin-top:12px}.top .chips span{background:rgba(255,255,255,.18);border-radius:99px;padding:3px 11px;font-size:12.5px;font-weight:500}
.jou{--a:var(--jou)}.mon{--a:var(--mon)}.hab{--a:var(--hab)}.cal{--a:var(--cal)}.off{--a:var(--off)}.home{--a:var(--home)}
.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:10px;margin-bottom:12px}
.tile{background:var(--card);border-radius:18px;padding:12px 14px 10px;break-inside:avoid;min-width:0}
.tile .hd{display:flex;align-items:center;gap:7px;color:var(--mute);font-size:12.5px;line-height:1.25;min-height:26px}
.tile .ic{color:var(--a);flex:none}.tile b{display:block;font-size:22px;line-height:1.2;font-weight:700;margin-top:4px;letter-spacing:-.01em}
.tile .d{font-size:12px;color:var(--mute);line-height:1.3;margin-top:1px}.up{color:var(--good);font-weight:600}.down{color:var(--bad);font-weight:600}
.tile .spark{margin-top:6px}
section{background:var(--card);border-radius:22px;padding:18px 16px;margin-bottom:12px}
header{break-inside:avoid;break-after:avoid}h2{display:flex;align-items:center;gap:10px;font-size:19px;line-height:1.25;font-weight:700}
h2 .dot{flex:none;width:32px;height:32px;border-radius:50%;display:flex;align-items:center;justify-content:center;color:var(--oa);background:var(--a)}
.say{color:var(--mute);font-size:13.5px;margin-top:6px}.glance{break-inside:avoid}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(290px,1fr));gap:4px 26px;align-items:start}.wide{grid-column:1/-1}
.box{break-inside:avoid;padding-top:14px;min-width:0}.box.long{break-inside:auto}
h3{font-size:13.5px;font-weight:700;line-height:1.3;margin-bottom:6px;break-after:avoid}h4{font-size:12.5px;margin:10px 0 2px;color:var(--mute);font-weight:600;break-after:avoid}
.mute{color:var(--mute)}.small{font-size:12.5px}
svg{display:block;width:100%;height:auto}svg.ic{width:18px;height:18px}.dot svg.ic{width:18px;height:18px}svg.ic path{fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
svg.face{width:22px;height:22px;flex:none}.fi{fill:#0e3d7e;stroke:none}.fi path{fill:none;stroke:#0e3d7e;stroke-width:1.6;stroke-linecap:round;stroke-linejoin:round}.fi.lt{fill:#fff}.fi.lt path{stroke:#fff}.fi.lt path.full{fill:#fff}
.dn{fill:var(--ink);font-size:11px;font-weight:600}.dt{fill:var(--mute);font-size:9px}.lt.dn,.lt.dt{fill:var(--on)}.offline{fill:none;stroke:var(--off);stroke-width:1.6}
svg.spark{height:26px}.ln{fill:none;stroke-width:2;stroke-linejoin:round;stroke-linecap:round;vector-effect:non-scaling-stroke}.was{fill:none;stroke:var(--mute);stroke-width:1.5;stroke-dasharray:4 4;opacity:.75}
.gl{stroke:var(--line);stroke-width:1}.base{stroke:var(--mute);stroke-width:1}
.ax{fill:var(--mute);font-size:10.5px}.ax.v{fill:var(--ink);font-weight:600;paint-order:stroke;stroke:var(--card);stroke-width:3px;stroke-linejoin:round}.c{text-anchor:middle}.e{text-anchor:end}.nm{fill:var(--ink);font-size:11.5px}.mid{fill:var(--ink);font-size:19px;font-weight:700}
.on{fill:#fff;font-size:10.5px;font-weight:600}.tiny{fill:#fff;font-size:6px;font-weight:600}.tiny.big{font-size:8.5px}.plate{fill:var(--plate)}.track{stroke:var(--plate)}.brk{fill:var(--brk)}.offday{fill:var(--off);opacity:.13}
.h0{fill:var(--h0)}.h1{fill:var(--h1)}.h2{fill:var(--h2)}.h3{fill:var(--h3)}.h4{fill:var(--h4)}.hx{fill:none;stroke:var(--line);stroke-width:1}
.m1{fill:#cce3fd}.m2{fill:#9dc8f7}.m3{fill:#6aabf1}.m4{fill:#338ced}.m5{fill:#1757ac}.md{fill:var(--jou);stroke:var(--card);stroke-width:1.5}
.pie{display:flex;align-items:center;gap:14px}.pie svg.donut{width:128px;flex:none}.pie .rest{flex:1;min-width:0}
table{border-collapse:collapse;width:100%}td{padding:5px 0;vertical-align:middle}td.n{padding-left:10px}td.t{padding-right:12px}tr{break-inside:avoid}.list td{border-bottom:1px solid var(--line);padding-top:6px;padding-bottom:6px}.list tr:last-child td{border-bottom:0}
.n{text-align:right;white-space:nowrap;font-variant-numeric:tabular-nums}.t{white-space:nowrap;color:var(--mute);width:1%;font-size:13px}
.rows .name{width:42%;line-height:1.3}.rows .bar{width:26%;padding-left:8px}.bar b{display:block;height:10px;border-radius:3px}.rows .n{font-size:13.5px}.rows .n.mute{font-size:12px;width:1%}
td i,.legend i,.key i{display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:7px}.legend{display:flex;flex-wrap:wrap;gap:3px 14px;font-size:12.5px;color:var(--mute);margin-top:6px}.legend i.dash{height:0;border-top:2px dashed var(--mute);border-radius:0;width:14px;vertical-align:middle;background:none}
.key{display:flex;align-items:center;gap:4px;font-size:12px;color:var(--mute);margin-top:6px}.key svg{width:auto;height:12px;flex:none}
.pt{position:relative;padding-left:16px;margin-top:4px;break-inside:avoid}.pt:before{content:"";position:absolute;left:3px;top:.62em;width:5px;height:5px;border-radius:50%;background:var(--a,var(--mute))}.pt.ok{padding-left:22px}.pt.ok:before{display:none}.pt.ok svg{position:absolute;left:0;top:.28em;width:15px;height:15px;color:var(--a)}
.trio{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:12px;margin-top:14px}.trio>div{border-radius:16px;padding:12px 14px;background:var(--plate);break-inside:avoid}.trio h3{display:flex;align-items:center;gap:7px;margin-bottom:4px}.trio svg.ic{width:16px;height:16px;color:var(--a)}.trio .pt{font-size:14px;line-height:1.42}
.moment{margin-top:14px;padding:12px 16px;border-radius:16px;background:var(--plate);display:flex;gap:12px;align-items:flex-start;break-inside:avoid}.moment svg.ic{color:var(--a);flex:none;margin-top:3px}
.rings{display:flex;flex-wrap:wrap;gap:10px 18px}.rings>div{display:flex;align-items:center;gap:10px;min-width:180px;flex:1;break-inside:avoid}.rings svg.ring{width:58px;flex:none}.rings b{display:block;font-weight:600;line-height:1.3}
.sec{display:inline-block;background:var(--plate);border-radius:5px;padding:0 6px;margin-right:3px;font-size:.84em;font-weight:600;color:var(--mute)}.words{break-inside:auto}.words p{margin-top:6px}.entry{margin-top:14px;break-inside:avoid}.entry.long{break-inside:auto}.entry:first-child{margin-top:0}.entry .day{margin-top:0}.day{display:flex;align-items:center;gap:8px;margin-top:14px;break-after:avoid;font-weight:700;font-size:14px}.day:first-of-type{margin-top:0}
blockquote{padding:4px 0 4px 14px;border-left:3px solid var(--a);margin-top:10px;font-size:15.5px;line-height:1.45;break-inside:avoid}cite{display:block;font-size:12.5px;color:var(--mute);font-style:normal;margin-top:2px}
.photos{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-top:14px}.photos.few{grid-template-columns:repeat(2,1fr)}figure{break-inside:avoid}figure img{display:block;width:100%;aspect-ratio:1;object-fit:cover;border-radius:12px}figcaption{font-size:11.5px;line-height:1.3;color:var(--mute);margin-top:3px}
.months{display:grid;grid-template-columns:repeat(4,1fr);gap:12px 14px}.months p{font-size:11.5px;color:var(--mute);margin-bottom:3px}
.nums{display:flex;flex-wrap:wrap;gap:6px 30px}.nums b{display:block;font-size:19px;line-height:1.25}.nums span{font-size:12.5px;color:var(--mute)}
.call{background:var(--plate);border-radius:14px;padding:10px 14px;margin-top:14px;font-size:14px;break-inside:avoid}
.done{color:var(--mute)}.state{font-size:12px;color:var(--mute)}.over{color:var(--bad);font-weight:600}
footer{color:var(--mute);font-size:12px;text-align:center;padding:4px 0 10px}
@page{size:A4;margin:11mm 11mm 14mm;@bottom-center{content:"$foot, page " counter(page) " of " counter(pages);font:8pt Roboto,sans-serif;color:#777}}
@media print{
:root{$LIGHT}
html,body{background:#fff}body{padding:0;max-width:none;font-size:10pt;line-height:1.42}
.top{border-radius:10px;padding:16px 20px;margin-bottom:10px}.top h1{font-size:23pt}.top .lead{font-size:12.5pt;margin-top:8px}.top .sum{font-size:10pt}
.tiles{grid-template-columns:repeat(4,1fr);gap:8px;margin-bottom:10px}.tiles.n3,.tiles.n6{grid-template-columns:repeat(3,1fr)}.tiles.n5{grid-template-columns:repeat(5,1fr)}.tile{border:1px solid var(--line);border-radius:10px;padding:9px 11px 8px}.tile b{font-size:15pt}.tile .hd{font-size:8.5pt;min-height:0}.tile .d{font-size:8pt}
section{border-radius:0;padding:12px 0 6px;margin:0 0 6px;border-top:2px solid var(--a,var(--line))}h2{font-size:14pt}h2 .dot{width:25px;height:25px}.dot svg.ic{width:14px;height:14px}
.grid{grid-template-columns:1fr 1fr;grid-auto-flow:row dense;gap:2px 26px}.box{padding-top:10px}.say{font-size:9pt}h3{font-size:9.5pt}h4{font-size:9pt}.rows .n,.t{font-size:9pt}.trio{grid-template-columns:repeat(3,1fr);gap:10px}.trio>div,.moment,.call{border-radius:8px;padding:9px 12px}.trio .pt{font-size:9pt}
td{padding-top:3px;padding-bottom:3px}.list td{padding-top:4px;padding-bottom:4px}.photos{grid-template-columns:repeat(4,1fr)}.photos.few{grid-template-columns:repeat(3,1fr)}figure img{border-radius:6px}.months{grid-template-columns:repeat(6,1fr)}blockquote{font-size:10.5pt}.words{columns:2;column-gap:26px}.words.one{columns:1}.cols{display:grid;grid-template-columns:1fr 1fr;gap:2px 26px;align-items:start}.grp{break-inside:avoid}.cols h4{margin-top:4px}
footer{padding-top:8px}}
@supports not (aspect-ratio:1){.hd>*+*,.pie>*+*,.moment>*+*,.rings>div>*+*{margin-left:8px}h2>.dot,h3>svg,.day>svg{margin-right:8px}.key svg{margin:0 2px}.chips>*,.legend>*,.rings>*,.nums>*{margin-right:14px;margin-bottom:4px}figure img{height:150px}}
@media print{@supports not (aspect-ratio:1){section{border-top:0;padding-top:0}header,section.home{border-top:2px solid var(--a,var(--line));padding-top:12px}header{padding-bottom:210px;margin-bottom:-210px}
.grid,.photos,.rings,.cols{display:block}.words{columns:1}.entry:first-child{margin-top:14px}.box,.entry,.grp{display:inline-block;vertical-align:top;width:48%;margin-right:1.9%}.box.wide,.box.long,.entry.long{display:block;width:auto;margin-right:0}
.photos figure{display:inline-block;vertical-align:top;width:23.5%;margin:0 1% 8px 0}.rings>div{display:inline-flex;width:31%;vertical-align:top;margin-bottom:8px}}}
</style></head><body>$body</body></html>"""
}
