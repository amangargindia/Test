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
- **If the session names its own branch,** work there, start it from the newest code (see section 7), and open a draft
  pull request into `claude/vibrant-newton-eni1lp`.
- **Pull request:** #1 (that branch into `main`) is the running release log. Never merge or approve it.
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
if ! command -v luajit >/dev/null; then
  apt-get update -q >/dev/null 2>&1 || true
  apt-get install -y -q luajit >/dev/null || echo "luajit not installed"
fi
for d in RusReader rusreader; do if [ -d "$d" ]; then (cd "$d" && npm install --silent); fi; done
```

If a session has no setup script:
1. Run the same lines yourself, from the folder that holds the repo checkouts.
2. Then ask the user to approve saving the script on the environment, using the environment tools (`get_environment`,
   then `create_environment` or `update_environment`).

Other facts:
- `local.properties` is git-ignored and must contain `sdk.dir=/opt/android-sdk`.
- There is no emulator and no phone attached. UI and logic are tested with **Robolectric** (sdk 34) in unit tests.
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
  At 1.26.0 the counts were 173 tests, 0 failures, 0 errors.
- **APK:** `app/build/outputs/apk/release/app-release.apk`. It is signed with the fixed key in `app/signing/`, so
  updates install over older versions.
- **CI:** `.github/workflows/android.yml` runs the tests and the release build on every push.

### Release flow, one version per batch of user requests

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add tests: usually a `V<version>Test.kt` in `app/src/test/java/app/focusproject/`.
3. Update the matching doc in `docs/`.
4. Build and test as above. Fix until there are 0 failures.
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
| Database | Room, currently version 18. Add columns with an `AutoMigration` and commit the generated schema JSON in `app/schemas/` |
| AI actions | `ai/`: the action registry the in-app assistant and the local REST/MCP API use. New features get actions too |
| AI writer | `study/CardWriter.kt` (OpenAI-compatible; each user enters their own key in Settings) |
| Screens | `ui/screens/*.kt`. Navigation is in `ui/AppRoot.kt` (`Routes`) |
| Shared UI | `ui/Common.kt`, `ui/Linked.kt` (Linked tabs and link dots), `ui/ToLearn.kt`, `ui/HtmlPreview.kt` |
| Timer | `timer/` and the floating bubble in `bubble/` |
| Kindle sync | `cloud/` (`StackDoc.kt`, `CloudSync.kt`), rules in `docs/SYNC.md` |
| Tests | `app/src/test/java/app/focusproject/`, Robolectric |
| Docs | `docs/`: one file per feature, plus `IDEAS.md` for saved ideas and `LIFE_PROJECT.md` for the next big project |

### Life, since 1.31.0

| What | Where |
|---|---|
| Pages | `ui/life/`: `LifeShell.kt` (layer, routes, page frames), `LifeStyle.kt` (theme, charts, faces), `LifeKit.kt`, `LifeBits.kt`, then one file per place |
| What the study side shows of Life | `ui/life/LifeOutside.kt` (card on Home, off days in Stats, Home and Calendar) |
| One snapshot of everything | `life/World.kt`: `World`, `DayFacts` (one day), `TimeBlocks`, `PersonLinks`. `life/Period.kt` for reports |
| Mentions, sections | `life/Mentions.kt`, `life/Sections.kt`, `ui/MentionUi.kt` |
| Search by meaning | `life/LifeIndex.kt` (table `life_chunks`, words and vectors together) |
| AI | `life/LifeAi.kt` (`Capture` works without a key), `life/LifeActions.kt` for the assistant |
| Deleting | `life/Bin.kt` for things without a table of their own; `ConfirmDelete` in `ui/Common.kt` for every delete |
| Round button | `bubble/BallMenu.kt` (what is in it), `bubble/BallService.kt` |
| Widgets | `widget/LifeWidgets.kt` |

Look at the pages: `./gradlew testDebugUnitTest -Pshots=<folder> -PshotsOnly=home,money -PshotsZone=Etc/GMT-12 --tests app.focusproject.LifeShotsLightTest`
saves pictures (leave `-PshotsOnly` out for all of them; `LifeShotsDarkTest` for the dark).

### Compiler gotchas seen before

- **Package shadowing.** In files that have a local named `app` (NoteEditor, Actions, Assistant and others),
  a fully qualified `app.focusproject.x.Y` fails with "Unresolved reference 'focusproject'". Import `Y` instead.
- **`matchParentSize`** is a `BoxScope` member. Don't import it.
- **Icons:** some icons, like `Icons.Outlined.Close`, need an explicit import. If one won't resolve, use
  `Icons.Outlined.Clear`.
- **Pager:** use `androidx.compose.foundation.pager.HorizontalPager` with `rememberPagerState { 2 }`.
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

- **Two versions of the new Life exist,** made by two chats from the same list. The owner chooses which one goes on; until
  then merge neither.
  - 1.31.0 (versionCode 39, database 18), branch `claude/inspiring-galileo-0iz6b1`, `docs/RELEASE_1_31.md`. Opens data from both.
  - 1.30.0 (versionCode 38, database 17), branch `claude/busy-ride-gyfs9w`, pull request #5.
  - Whichever goes on must open data from the other, and needs a higher versionCode and database version than both.
- **To look at on a phone:** the round button over other apps, both new widgets, answers with a real AI key.
- **Next ideas:** `docs/IDEAS.md`, encryption of journal and money rows, Kindle highlights into Books,
  the Russian project (`docs/RUSSIAN_PROJECT.md`).
