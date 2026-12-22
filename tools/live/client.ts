// Stands in for supabase-js: the same calls, on a real Postgres. Rows come back as PostgREST writes them (row_to_json).
import pg from "npm:pg";
pg.types.setTypeParser(114, (s: string) => JSON.parse(s));
const pool = new pg.Pool({ host: "127.0.0.1", port: 5499, user: "postgres", database: "postgres", max: 8 });
const val = (x: unknown) => (x !== null && typeof x === "object" ? JSON.stringify(x) : x);
class Q {
  w: string[] = []; a: unknown[] = []; o = ""; r = ""; cols = "*"; up: any = null; opt: any = null;
  constructor(public t: string) {}
  select(c = "*") {
    this.cols = c === "*" ? "*" : c.split(",").map((x) => { const p = x.trim(); const m = p.match(/^(\w+):(\w+)->(\w+)$/); return m ? `${m[2]}->'${m[3]}' as ${m[1]}` : p; }).join(",");
    return this;
  }
  eq(c: string, v: unknown) { this.a.push(v); this.w.push(`${c}=$${this.a.length}`); return this; }
  order(c: string, o: { ascending: boolean }) { this.o = ` order by ${c} ${o.ascending ? "asc" : "desc"}`; return this; }
  range(f: number, t: number) { this.r = ` limit ${t - f + 1} offset ${f}`; return this; }
  limit(n: number) { this.r = ` limit ${n}`; return this; }
  upsert(rows: any, opt: any = {}) { this.up = Array.isArray(rows) ? rows : [rows]; this.opt = opt; return this; }
  async run() {
    try {
      if (this.up) {
        for (const r of this.up) {
          const k = Object.keys(r); const c = this.opt.onConflict || "id";
          const what = this.opt.ignoreDuplicates ? "nothing" : "update set " + k.map((x) => `${x}=excluded.${x}`).join(",");
          await pool.query(`insert into ${this.t} (${k.join(",")}) values (${k.map((_, i) => "$" + (i + 1)).join(",")}) on conflict (${c}) do ${what}`, k.map((x) => val(r[x])));
        }
        return { data: null, error: null };
      }
      const q = await pool.query(`select row_to_json(z) as j from (select ${this.cols} from ${this.t}${this.w.length ? " where " + this.w.join(" and ") : ""}${this.o}${this.r}) z`, this.a);
      return { data: q.rows.map((x: any) => x.j), error: null };
    } catch (e) { return { data: null, error: e }; }
  }
  async maybeSingle() { const r = await this.run(); return { data: r.data?.[0] ?? null, error: r.error }; }
  then(a: any, b: any) { return this.run().then(a, b); }
}
export function createClient() {
  return {
    from: (t: string) => new Q(t),
    rpc: async (f: string, p: Record<string, unknown> = {}) => {
      try {
        const k = Object.keys(p);
        const q = await pool.query(`select to_json(${f}(${k.map((x, i) => `${x} => $${i + 1}`).join(",")})) as j`, k.map((x) => val(p[x])));
        return { data: q.rows[0].j, error: null };
      } catch (e) { return { data: null, error: e }; }
    },
  };
}
