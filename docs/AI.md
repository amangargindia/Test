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

## Where to find it

- A small sparkle button sits at the bottom left of every screen (drag it anywhere; it hides while typing). It opens
  the assistant as a pop-up sheet over the screen you are on; close it and open it again whenever you like, and
  the chat carries on. The full screen is still there from the history and from notifications.
- The floating bubble has an AI tab next to Card, Note and Task. It is the same conversation as in the app, with
  changes to approve inline in ASK mode, and an Open button to continue it in Focus.

## Scheduled tasks and daily advice

- Assistant settings > Scheduled AI tasks (or the clock icon in the assistant). Each task has a title, what to do,
  and a time: once, every day, weekdays, or chosen days. The assistant can also schedule tasks for itself
  (`schedule_task`, `list_scheduled_tasks`, `update_scheduled_task`, `delete_scheduled_task`).
- "Daily advice" is created on first start at 08:00: it looks at your data and sends one notification with its advice.
  It can be paused or moved, not deleted.
- At the time, an alarm-clock alarm (AlarmManager.setAlarmClock, the highest priority Android has, not delayed by
  Doze, shown with the alarm icon) posts "Working on it now" and runs the task in the background (WorkManager,
  expedited). The answer arrives as a high-priority notification that opens the chat. Missed runs (phone off) run
  at the next start. Alarms are set again after a restart.
- Scheduled runs have no one to approve changes: in ASK mode they cannot make changes, only report.
- The due-tasks reminder (08:00) now uses the same alarm-clock alarm instead of periodic work.

## Notes search by meaning (RAG)

- Notes are cut into passages (`note_chunks`, about 1200 characters, by paragraph) and embedded with the
  service's embedding model (Gemini `gemini-embedding-001`, OpenAI `text-embedding-3-small`, OpenRouter
  `openai/text-embedding-3-small`; Groq has none). The index is brought up to date with
  the other work that can wait (`power/Housekeeping.kt`), and before a search.
- Search mixes meaning (cosine similarity, 65%) with words (BM25 with prefix matching, 35%). Without an embedding
  model it is word search only. "This service has no embeddings" is remembered for 24 hours; a lost connection, a
  time-out or a busy service is not, so the next search tries again.
- Notes > AI search ranks notes this way; "Ask your notes" answers from the best eight passages and cites them as
  [1], [2], each a link to the note. The assistant has `search_notes_by_meaning`.
- Assistant settings > Notes search by meaning: the embedding model and "Rebuild index".

## Flashcards with AI

Both use the AI writer set up under Cards, AI card writer (the same service and key).

- **Explain to AI** (card editor, above the Front field). Type or dictate what fact or idea the card is
  about, then pick one of three quick kinds:
  - **Concept**: a question that checks understanding of the idea itself (what, why, how).
  - **Example**: a concrete example on the front; the back names the idea it shows and why.
  - **Practice**: a short problem with specific values; the back gives the answer and key steps.
  The AI fills in the front and back; check them, then Save. With the box empty it uses what is already
  in the front and back.
- **Make cards with AI** (note editor, the three-dot menu). The AI drafts up to 15 cards from the note,
  or from the selected text if there is a selection. Untick the ones you do not want, choose the task
  (or keep the note's habit), and Add. Each card keeps the note as its source. "Make a flashcard" still
  opens the editor with the selection as the front.

Code: `study/CardWriter.kt` (`CardKind`, `explain`, `fromNote`), `ui/screens/CardsScreen.kt`
(`ExplainToAi`), `ui/screens/StudyForms.kt` (`NoteCardsPage`, `AiNotePage`). Tests: `CardKindTest.kt`.

## Tests

`AssistantTest` drives the engine against a scripted fake service (tool calls, logging, ask and read-only modes,
memory, request shape, KPI and past-session tools).

`V116Test`: schedule times (daily, weekdays, weekly, once), chunking, vectors, BM25, the meaning/word mix.

## Several cards from one request

When the AI writer returns more than one card (from "Write with AI" or "Explain to AI" on the New card
screen), the first goes into the editor and the others are listed under it: "The AI made N more cards". Tick
the ones to keep, tap the pencil to swap one into the editor, or drop it. Save stores all ticked cards under
the same task ("Save N cards").

## Cards from a note in one tap

In a note, menu > Make a flashcard (or Make flashcard on selected text) opens New card and, when the AI writer is
set up, the AI reads the whole note (or only the selection) and drafts the cards: the first in the editor, the rest
listed under it to tick. Without the AI writer, the selection (or the title) becomes the front, as before.

Write with AI on a card that has a question but no answer now answers the question (a Concept card), instead of
returning nothing.

## Several cards and pages as context in Explain to AI

Explain to AI writes one card unless you ask for more ("make 5 cards on metric length units") or name several
things; then it writes that many, at most 15, listed under the editor to tick.

"Attach page" adds HTML pages as context: an HTML file from the phone, a page source, or a page attached to the
note the card comes from. Their readable text (for script-only artifacts, the script text) goes to the AI, which
takes its facts from it; with a page attached, the description may stay empty. Several pages share about 12,000
characters. Code: `study/PageText.kt`.
