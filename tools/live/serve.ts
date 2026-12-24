// The real edge function on a local port. GitHub is played here: the key belongs to the owner, and a story job runs for a while.
const real = globalThis.fetch;
let runs: any[] = [];
globalThis.fetch = (async (u: any, o: any = {}) => {
  const s = String(u);
  if (!s.startsWith("https://api.github.com")) return real(u, o);
  const key = String(o.headers?.Authorization || "");
  if (s.endsWith("/user")) return key.includes("wrong") ? new Response("{}", { status: 401 }) : Response.json({ login: key.includes("other") ? "somebody" : "amangargindia" });
  if (s.includes("/dispatches")) {
    const at = new Date().toISOString();
    runs = [{ id: Date.now(), status: "in_progress", conclusion: null, created_at: at, updated_at: at, event: "workflow_dispatch", t: Date.now() }];
    return new Response(null, { status: 204 });
  }
  if (s.includes("/jobs")) return Response.json({ jobs: [{ steps: [{ name: "Refill the reader", status: "completed", conclusion: "success" }] }] });
  return Response.json({ workflow_runs: runs.map((r) => Date.now() - r.t > 4000 ? { ...r, status: "completed", conclusion: "success" } : r) });
}) as any;
const serve = Deno.serve;
(Deno as any).serve = (h: any) => serve({ port: 8791, hostname: "127.0.0.1" }, h);
await import("file://" + Deno.env.get("RUSREADER") + "/supabase/functions/leximeter-sync/index.ts");
