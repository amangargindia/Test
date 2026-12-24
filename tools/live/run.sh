#!/bin/bash
# Weeks of use on phone, website and Kindle at once, against the real sync function (LiveTest). Nothing leaves this computer.
#   RUSREADER=/path/to/RusReader tools/live/run.sh [seed]...
# Needs a clone of RusReader with "npm install" done, PostgreSQL 16, luajit, node with Playwright, and "deno" and "pg" from npm.
# The server is played by the real edge function on a Postgres of its own; only GitHub and the Supabase client are stand-ins.
set -e
cd "$(dirname "$0")"; export RUSREADER; [ -d "$RUSREADER/supabase" ] || { echo "Set RUSREADER to a clone of RusReader"; exit 1; }
for p in 5499 8790 8791 8792; do if (exec 3<> /dev/tcp/127.0.0.1/$p) 2> /dev/null; then echo "Port $p is in use, perhaps by an earlier run"; exit 1; fi; done
PG=${PG:-/usr/lib/postgresql/16/bin}; DB=$(mktemp -d /tmp/rus-live-XXXXXX); AS=""; [ "$(id -u)" = 0 ] && { chown postgres "$DB"; AS="su postgres -c"; }
as() { if [ -n "$AS" ]; then su postgres -c "$1"; else bash -c "$1"; fi; }
as "$PG/initdb -D $DB/data -A trust -U postgres" > /dev/null
as "$PG/pg_ctl -D $DB/data -o '-p 5499 -c listen_addresses=127.0.0.1 -c unix_socket_directories=/tmp' -l $DB/log -w start" > /dev/null
# Each helper in a process group of its own, so that what it started ends with it.
set -m; trap 'for j in $(jobs -p); do kill -9 -- -$j 2> /dev/null; done; as "$PG/pg_ctl -D $DB/data -m fast stop" > /dev/null; echo "The test database is still in $DB"' EXIT
Q="psql -h 127.0.0.1 -p 5499 -U postgres -q -v ON_ERROR_STOP=1"; $Q -c "create role anon; create role authenticated; create role service_role"
for m in "$RUSREADER"/supabase/migrations/*leximeter_{docs,story_history,story_other_words,progress}.sql; do $Q -f "$m" > /dev/null 2>&1; done
SUPABASE_URL=http://x SUPABASE_SERVICE_ROLE_KEY=x npx deno run -A --node-modules-dir=none --import-map=map.json serve.ts > "$DB/server.log" 2>&1 &
node rig.cjs > "$DB/rig.log" 2>&1 &
until curl -s -o /dev/null http://127.0.0.1:8791/ && curl -s -o /dev/null http://127.0.0.1:8790/; do sleep 0.5; done
for s in "${@:-1}"; do (cd ../.. && ./gradlew :russian:testDebugUnitTest --tests '*LiveTest*' -PrussianLive=$s -i | grep -E "^e:|LIVE|FAILED|Error:"); done
