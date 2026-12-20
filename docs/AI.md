# AI assistant

Open it from the sparkle icon on Home. Code: `app/src/main/java/app/focusproject/ai/` (engine) and
`ui/screens/AssistantScreens.kt` (chat, key pop-up, settings, activity log).

## What it knows and can do

- **The app.** Its system prompt explains the hierarchy (Project > Phase > Habit > Task > Subtask), sessions,
  segments, breaks and reviews, notes, flashcards (FSRS), Kindle sync, KPIs, rewards and the recycle bin.
  Each request also carries the current overview (active project, tasks, timer, today), the date and time, and
  what it remembers about the user.
- **Tools.** The same action catalogue that serves the local REST API and MCP (`api/Actions.kt`), minus sync plumbing
  and the full export: about 70 tools covering projects, phases, habits, tasks, subtasks, dependencies, due dates,
  rewards, the timer, reviews, segments, notes, decks and cards, KPIs, logging past time, the recycle bin and backups.
  Plus `remember` and `forget` for its long-term memory.
- **All the data.** `get_schema` and `query_sql` give read-only SQLite over every table, so any analysis is possible.
  The prompt tells it that anything not covered by a tool is in the database.

## Guardrails

- Change modes (Settings > AI assistant): *Act on its own* (default), *Ask before each change*, *Read only*.
- Every tool call (reads and changes) is stored in `assistant_actions` and shown in **AI activity**
  (filters: all, changes, errors; each entry links to its chat). Every change is also in the event log with source `ai`.
- SQL is read-only (a separate read-only connection with `query_only`). Deletions go to the recycle bin, which
  cannot be emptied; `restore_item` brings things back.
- The key lives in the `secrets` preferences file, left out of every backup. Each person uses their own key.

## Services and keys

Any OpenAI-compatible chat service with tool calling. The pop-up (shown once on Home when no key is set, and
whenever the assistant is opened without one) suggests free options with steps and a link:

| Service | Address | Default model | Key page |
|---|---|---|---|
| Google Gemini (free tier) | `https://generativelanguage.googleapis.com/v1beta/openai` | `gemini-2.5-flash` | aistudio.google.com/apikey |
| Groq (free tier) | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` | console.groq.com/keys |
| OpenRouter (free models) | `https://openrouter.ai/api/v1` | `meta-llama/llama-3.3-70b-instruct:free` | openrouter.ai/keys |
| OpenAI (paid) | `https://api.openai.com/v1` | `gpt-6-luna` | platform.openai.com/api-keys |

"Load models" lists what the key can use, in case a default model is retired. Models that refuse tools while
reasoning (OpenAI) are retried with `reasoning_effort: none` automatically. Gemini's thought signatures are kept
because tool calls are echoed back exactly as received; schema keywords Gemini rejects (`additionalProperties`)
are stripped.

## Daily check-in

On by default: the first time the assistant opens each day it reviews the day (focus, open reviews, KPIs, cards due,
tasks) and takes care of the obvious. Chats are saved (`assistant_chats`) and can be reopened from the history menu.

## Tests

`AssistantTest` drives the engine against a scripted fake service (tool calls, logging, ask and read-only modes,
memory, request shape, KPI and past-session tools).
