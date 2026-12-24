# Handoff: how a new chat picks up this project

For a new Claude Code session, on claude.ai/code or in the app. Read this first, then `CLAUDE.md` and the docs it
names. Everything needed to keep working is here or in the repo.

## 1. Start the session right

- **Repositories:** pick `amangargindia/Test`, the Android app. For Kindle-side work, also pick
  `amangargindia/RusReader`, the KOReader plugin. Sync format changes go in both.
- **Environment:** use the cloud environment that has the setup script in section 2. It installs the Android SDK
  in a few seconds when the session starts. Without it, nothing Android builds.
- **Branch:** all code is on **`claude/vibrant-newton-eni1lp`**. `main` is empty. If the session opens on `main`
  or another branch, run:
  ```
  git fetch origin claude/vibrant-newton-eni1lp && git checkout claude/vibrant-newton-eni1lp
  ```
  Commit and push only to that branch: `git push -u origin claude/vibrant-newton-eni1lp`. On a network error,
  retry up to 4 times with backoff.
- **Pull requests:** #1 (that branch into `main`) is the running release log. Newer work may have its own (section 7).
  Never merge or approve one.
- **First message idea:** "Read docs/HANDOFF.md and CLAUDE.md, then <the task>." The chat needs nothing else.

## 2. The toolchain (why new chats "cannot do Android")

Each session starts in a fresh container. Java 21 and Node 22 come preinstalled. The **Android SDK does not**:
the old chat installed it by hand. The environment setup script below does it automatically. It was tested from
an empty folder (about 30 seconds) and on an existing install.

```bash
#!/bin/bash
set -e
SDK=/opt/android-sdk
if [ ! -d "$SDK/platforms/android-36" ]; then
  mkdir -p "$SDK" && cd "$SDK"
  curl -sSL -o clt.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q -o clt.zip && rm -rf cmdline-tools/latest && mkdir -p cmdline-tools/latest
  mv cmdline-tools/bin cmdline-tools/lib cmdline-tools/NOTICE.txt cmdline-tools/source.properties cmdline-tools/latest/
  rm -f clt.zip
  yes | cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null || true
  cmdline-tools/latest/bin/sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0" "build-tools;35.0.0" "ndk;27.0.12077973" "cmake;3.22.1" >/dev/null
  cd - >/dev/null
fi
if [ -d Test ]; then echo "sdk.dir=$SDK" > Test/local.properties; fi
command -v luajit >/dev/null || apt-get install -y -q luajit >/dev/null
for d in RusReader rusreader; do if [ -d "$d" ]; then (cd "$d" && npm install --silent); fi; done
```

If a session has no setup script:
1. Run the same lines yourself, from the folder that holds the repo checkouts.
2. Then ask the user to approve saving the script on the environment, using the environment tools (`get_environment`,
   then `create_environment` or `update_environment`).

Other facts:
- `local.properties` is git-ignored and must contain `sdk.dir=/opt/android-sdk`.
- No phone is attached. Screens and logic are tested with **Robolectric** (sdk 34) in unit tests. What a simulator
  cannot do (PDF, video, the optimised release build, memory) runs on an **emulator**, which works here: section 3.
- Gradle needs internet the first time. The default environment's network is unrestricted.

## 3. Build, test, ship

- **Build and test (about 5 to 8 minutes):**
  ```
  timeout 590 ./gradlew testDebugUnitTest assembleRelease -q > <scratchpad>/buildNNN.log 2>&1; echo rc=$?
  ```
  Run it in the background, or with a long tool timeout. The default 2-minute tool timeout is too short.
- **Quick compile check:** `./gradlew compileDebugKotlin -q 2>&1 | grep -E "^e:"`
- **One test class:** `./gradlew testDebugUnitTest --tests 'app.focusproject.V126Test' -q`
- **Count test results:**
  ```
  python3 -c "import glob,re;t=f=e=0
  for x in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
   m=re.search(r'tests=\"(\d+)\".*?failures=\"(\d+)\".*?errors=\"(\d+)\"',open(x).read());t+=int(m[1]);f+=int(m[2]);e+=int(m[3])
  print(t,f,e)"
  ```
  At 1.34.0 the counts were 349 tests, 0 failures, 0 errors.
- **APK:** `app/build/outputs/apk/release/app-release.apk`. It is signed with the fixed key in `app/signing/`, so
  updates install over older versions.
- **CI:** `.github/workflows/android.yml` runs the tests and the release build on every push.
- **Pictures of every Life page** (light and dark; look at them after changing one):
  ```
  ./gradlew testDebugUnitTest -PlifeFlow -PtestForks=3 -PlifeShots=/tmp/shots --tests "app.focusproject.LifeFlow*"
  ```
- **Pictures of every page and sheet that is written in**, in light, dark and on a small phone:
  ```
  ./gradlew testDebugUnitTest -PlifeShots=/tmp/shots --tests "app.focusproject.StudyFormsTest" --tests "app.focusproject.LifeFormsTest"
  ```
- **Speed**, with three years of made-up data; the table is written to `app/build/speed.txt`:
  ```
  ./gradlew testDebugUnitTest -PspeedTest --tests "app.focusproject.SpeedTest"
  ```
  Adding `-PseedTo=/tmp/seed.db` only writes that database to a file, to load into an emulator.
  `--tests "app.focusproject.PageSpeedTest"` opens every page twice to warm up, and the third time prints what it cost
  the main thread and which functions took it (`-PspeedPages=life/journal,life/money` for a few pages only).
  `--tests "app.focusproject.TypingSpeedTest"` types into every text field and prints what a letter cost the main thread
  (`app/build/typing-pages.txt`, `typing-forms.txt`); 3 to 10 ms is usual, more means a letter looks through a whole list.

### On an emulator

The container has no hardware acceleration, so an emulator is slow (about 4 minutes to start, pages take seconds), but
it is a real Android 11. `tools/emulator.sh` downloads, starts and calms one. Then:

- **Walk the release build before it ships.** R8 shrinks it (`app/proguard-rules.pro`), and what it takes away shows only
  when a page opens. The walk also tells a leak from a cache: after the second round Views, Activities, WebViews and
  the Java heap must be where they were after the first.
  ```
  ./gradlew testDebugUnitTest -PspeedTest -PseedTo=/tmp/seed.db --tests "app.focusproject.SpeedTest"
  tools/walk_pages.py --apk app/build/outputs/apk/release/app-release.apk --seed /tmp/seed.db --shots /tmp/pages --rounds 2
  tools/walk_pages.py --calm 30            # which pages never come to rest: they drain the battery
  tools/page_time.py 'life/journal?tab=People'   # what a page is busy with
  ```
- **Device tests** (`app/src/androidTest`: the report's PDF, smaller photo, recording and video):
  ```
  ./gradlew assembleDebug assembleDebugAndroidTest
  adb install -r -g app/build/outputs/apk/debug/app-debug.apk
  adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb shell am instrument -w app.focusproject.test/androidx.test.runner.AndroidJUnitRunner
  ```
- **One page by hand:** `adb shell am start -n app.focusproject/.MainActivity --es route "life/money"`.

### Release flow, one version per batch of user requests

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add tests: usually a `V<version>Test.kt` in `app/src/test/java/app/focusproject/`.
3. Update the matching doc in `docs/`.
4. Build and test as above. Fix until there are 0 failures. Walk the release build on an emulator.
5. Commit, ending the message with the session's attribution trailer. Push.
6. Update the PR #1 body: put a new version section on top of the old body.
   ```
   gh api -X PATCH repos/amangargindia/Test/pulls/1 -F body=@file.md
   ```
7. Copy the APK to the scratchpad as `Focus-X.Y.Z.apk` and send it to the user with `SendUserFile`
   (display: attach).
8. Subscribe to PR #1 activity (`subscribe_pr_activity`) to hear when CI passes.
9. Reply with a short summary of what changed and how to use it.

## 4. The user's standing rules

- **No emoji, ever,** in the app or the docs. Use Material vector icons or SVGs.
- **Never put keys, PINs, passwords or personal details** in either repo, or in requests to outside services.
- **No model names** in commits, PRs or code.
- "**Just save it**" means: add the idea to `docs/IDEAS.md` and don't build it.
- **Never empty the recycle bin**, in code or in actions.
- **One app version only,** no flavours. A friend uses the same APK with his own AI key.
- Creating GitHub releases is refused for these sessions. Send the APK as a file instead, and don't work around it.
- Ask before anything hard to undo.
- **Open question from the user's side:** the signing keystore `app/signing/focusproject.jks` (password and alias
  `focusproject`) is committed, and the repository is **public**. Keep asking the user whether to make the repo
  private. Do not do it without an explicit yes.
- The user often sends several requests in one go, sometimes mid-task. Batch them into one version.

## 5. Code map

| Area | Where |
|---|---|
| App | `app/`, package `app.focusproject`, Kotlin 2.2, Compose Material3, Room, WorkManager, minSdk 26 |
| Hierarchy | Project > Phase > Habit > Task > Subtask |
| Data | `data/`: `Entities.kt`, `EntitiesV2.kt`, the DAO, `Repository.kt` (every change goes through `command(...)`, which writes the event log) |
| Database | Room, currently version 17. Add columns with an `AutoMigration` and commit the generated schema JSON in `app/schemas/` |
| AI actions | `ai/`: the action registry the in-app assistant and the local REST/MCP API use. New features get actions too |
| AI writer | `study/CardWriter.kt` (OpenAI-compatible; each user enters their own key in Settings) |
| Screens | `ui/screens/*.kt`. Navigation is in `ui/AppRoot.kt` (`Routes`) |
| Shared UI | `ui/Common.kt`, `ui/Linked.kt` (Linked tabs and link dots), `ui/ToLearn.kt`, `ui/HtmlPreview.kt`; the table in `LIFE_PROJECT.md` (Status 1.31) lists the parts to reuse |
| Life | `ui/life/`, `life/`; see the end of `LIFE_PROJECT.md` |
| Background work | `power/`: `Housekeeping.kt` (the one job; it steps aside while Focus is on the screen), `Changes.kt` (what changed since), `Awake.kt` (screen on or off, and `calm()`: the first page is drawn), `WorkLog.kt` (what the Battery page shows) |
| Backups | `backup/BackupManager.kt`: `focus-<time>-<kind>.json.gz`, in the app and in the user's folder (before 1.31 plain `.json`; both are read). `backup/DriveSync.kt`: Google Drive |
| A damaged database | `data/Damage.kt`: the file is kept in `files/damaged/`, Focus starts again with the recovery page. Never let Android delete it (its default) |
| Opening a page | `NavHostController.openPage(address)` for anything that comes from outside; `vm.openLife(...)` for Life. An address that begins something, or a page about a day, belongs in `remade` (`AppRoot.kt`), or a tap finds the old page again; a page with an open form always stays underneath (`OutsideTest`) |
| Timer | `timer/` and the floating bubble in `bubble/` |
| Kindle sync | `cloud/` (`StackDoc.kt`, `CloudSync.kt`), rules in `docs/SYNC.md` |
| Tests | `app/src/test/java/app/focusproject/`, Robolectric |
| Docs | `docs/`: one file per feature, plus `IDEAS.md` for saved ideas and `LIFE_PROJECT.md` for the next big project |

### Rules that keep it fast and calm

- **Lists:** data that can grow is read with `liveRows` (only the rows that changed are read again) and shown in lazy
  lists with keys, one entry per row. Never one tall card with all rows in it.
- **Statistics:** pages ask `StatsPage` and `FocusFacts`, which add up in SQL or once per change, not per frame.
- **Who is named where:** ask `LifePeople.names(people)` and go through the texts once (`seen`, `albums`, `inPayment`). Never
  build `LifePeople.page` for each person, and never look through a whole list inside a loop over another (`PeopleTest`).
- What is worked out from typed text runs at every letter: away from the main thread when it reads a list (`QuickAdd`, `TxDialog`),
  with patterns from `Patterns`, which builds each once. What is saved is read from the whole text again (`QuickBoxTest`).
- To empty a field and leave it: `focus.clearFocus()` first. A field that is left hands back what it holds.
- **Nothing ticks unseen:** clocks use `rememberNow`; services stop when the screen is off. Never listen to your own
  saved state and write into it from the same loop: that was the battery bug of 1.30 (`BatteryTest`).
- **Cancelling is not failing:** use `quietly(...)` or `unlessCancelled()` where a coroutine catches everything.
- **Opening:** nothing that can wait runs before `Awake.calm()`, and nothing reads whole tables on the main thread.
- **Where things are written:** never in an `AlertDialog`. A thing with several fields gets a page on `Editor` (`ui/life/Editors.kt`;
  the study side's are in `ui/screens/StudyForms.kt`), a short question is a `FormDialog` (a sheet from the bottom), one of a few
  is a `ChoiceSheet`, one of many a `FindSheet` (`ui/screens/Pickers.kt`). Give `Editor` everything that can be changed as `state`,
  so that leaving asks; a `Sheet` with text in it takes `writes = true` for the same. `AlertDialog` is for yes or no only.
- **Text being written survives:** an editor keeps its fields with `rememberSaveable` (`LifeFlowKeptTest` closes and rebuilds
  each one). The vault is left out on purpose: its secrets must never be written to the saved state.
- **Today:** the app stays in memory overnight. `LocalDay` draws every page again when the date changes, so asking
  `LocalDate.now()` while drawing is fine. What is *remembered* and depends on today takes `LocalDay.current` (or the day) as
  a key, and a page that keeps a chosen day or month calls `FollowToday` (`NextDayTest`).
- **Data a form begins with** may still be loading when it opens (`vm.…` flows stop five seconds after the last page that shows
  them). A form that saves a whole list reads it first, and changes only what was changed in it (`SourceForm`).
- **Files:** a file is written whole or not at all (`Attachments.whole`, a `.tmp` or `.part` name until it is done). A full
  phone does not always throw: `Bitmap.compress` only answers false.
- **Reports on paper:** the style is in `ReportStyle.kt`. The last lines, under `@supports not (aspect-ratio:1)`, are for web
  engines before 2021 (the emulator has one from 2020). They never split a line of boxes, so two boxes side by side stay whole.
  After a change, look at both: `ReportTest` with `-PlifeShots` writes pages to print with a current browser, `DeviceTest` makes the
  PDF on Android.
- **Colours:** containers can be dark in the light theme. Put `on...` ink on them, or use `colorScheme.marker`.

### Compiler gotchas seen before

- **Package shadowing.** In files that have a local named `app` (NoteEditor, Actions, Assistant and others),
  a fully qualified `app.focusproject.x.Y` fails with "Unresolved reference 'focusproject'". Import `Y` instead.
- **`matchParentSize`** is a `BoxScope` member. Don't import it.
- **Icons:** some icons, like `Icons.Outlined.Close`, need an explicit import. If one won't resolve, use
  `Icons.Outlined.Clear`.
- **Pager:** use `androidx.compose.foundation.pager.HorizontalPager` with `rememberPagerState { 2 }`.
- **`return@key`** inside `key(...) { }` compiles but leaves an illegal call that fails on a phone. `CompiledCodeTest`
  looks for it.
- **Old tests:** when behaviour changes on purpose, update the old tests that encoded the old behaviour.

## 6. Tools and services

- **GitHub:** the `gh` CLI, REST only (`gh api ...`). `gh pr` and GraphQL are refused. PR body edits use the
  PATCH call above.
- **Kindle plugin:** repo `amangargindia/RusReader`, folder `kindle/rusreader.koplugin/`. Its own CLAUDE.md
  applies there:
  - Commit to `main`.
  - Bump the version in `_meta.lua`.
  - Run `npm run build` and `npm run test:kindle` (needs `luajit`).
  - Never hand-edit generated files.
  - The sync format is in its `docs/kindlestack-sync.md`.
- **Supabase:** the Kindle and phone sync goes through the edge function `leximeter-sync` in the user's
  Supabase project. The Supabase connector, if attached, can inspect it. Never print the sync key.
- **OpenAI:** the environment has a network credential for `api.openai.com`, injected by the proxy. Never put a
  key in code or the repo.
- **Sending files to the user:** the user follows in the Claude app and can't open container paths. Send APKs
  and screenshots with `SendUserFile`.
- **Long commands:** run builds in the background, or with a timeout up to 10 minutes.

## 7. Where things stand

- **The Russian project (since 1.32, tabs of Focus since 1.33):** Rus Reader in a module of its own, on branch
  `claude/vigilant-mendel-halswb` (#7), which has all of `claude/busy-ride-gyfs9w` up to 1.34.0 in it. Read
  `docs/RUSSIAN_PROJECT.md`, `docs/RELEASE_1_32.md` and `RELEASE_1_33.md`. Another build called 1.31.0 (pull request #6, from
  `claude/inspiring-galileo-0iz6b1`) has database 18, which this line (17) cannot open: do not install over it.
- **Latest release:** 1.34.0 (versionCode 40), notes and notebooks in Life. See `docs/RELEASE_1_34.md` and the end of `docs/LIFE_PROJECT.md`.
  The file given to the user is this branch joined with `claude/vigilant-mendel-halswb` (#7, Focus 1.33.0 with the Russian project).
- **Branch:** the sessions that made 1.30, 1.31 and 1.34 could push only to `claude/busy-ride-gyfs9w`. Its pull request (#5)
  goes into `claude/vibrant-newton-eni1lp`. If it is not merged yet, start from `claude/busy-ride-gyfs9w`.
- **Simulator limits:** at phone sizes Robolectric never settles on a Material dialog that holds a text field, even
  an empty one outside this app (the app's own pages and sheets are fine), nor on a bar that moves without end. While a test waits
  for the database, it must also call `rule.waitForIdle()`, or what follows on the main thread never runs.
- **A first start** shows the "Connect an AI" page over Home. A test that opens `MainActivity` taps "Later", or sets
  `AssistantPrefs(app).keyPromptDismissedAt` first.
- **Not built yet:** encryption of journal and money rows and Kindle highlight sync.
- **Saved ideas:** `docs/IDEAS.md`.
