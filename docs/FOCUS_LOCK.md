# Focus lock

An optional strict lock for study sessions, part of the normal app. It is off until it is set up in Settings >
Focus lock and switched on for a session. The code is in `app/src/main/java/app/focusproject/strict/` and
`ui/screens/StrictScreens.kt`; tests in `StrictLockTest.kt`.

## What it does

- **Per session.** The start screen has "Focus lock for this session": lock apps, block notifications, silence the
  phone (Do Not Disturb), and the lock length (5 to 240 min, defaults to the pomodoro length). All are off by default; the defaults can be changed in Settings > Focus lock.
- **App lock.** While a lock runs, only allowed apps open. Everything else is covered at once and sent to the home
  screen. Split screen, floating windows and picture in picture are covered where they are, and their sound is
  paused. Always usable: Focus, the home screen, calls, dialer, contacts, keyboards, permission prompts.
- **Never allowed:** Settings, Play Store, installers, OnePlus/OPPO phone managers, Digital Wellbeing. The lock
  can't be switched off, Focus can't be force-stopped or uninstalled, and no apps can be added until the lock ends.
- **Notification block.** Notifications from apps that aren't allowed are snoozed until the lock ends, then come
  back. Calls and alarms always come through. Afterwards Focus shows how many were held back for each app.
- **Can't be cut short.** Ending the session does not end the lock. It can only be extended ("+15 min"). Time is
  counted on the uptime clock, so changing the date or time does nothing. A restart continues with the time that
  was left.
- **Full screen only.** During a lock Focus does not work in split screen, a pop-up view or picture in picture.

## Phone admin and phone owner

- **Phone admin** is a step in the setup and is needed for a lock. While it's on, Focus can't be uninstalled or
  force-stopped. Switching it off is only possible in Settings, which is blocked during a lock. It can be switched
  off from Focus when no lock is running.
- **Phone owner** is optional and the strongest setting. It's set once from a computer: sign out of every account
  on the phone, turn on USB debugging, run
  `adb shell dpm set-device-owner app.focusproject/app.focusproject.strict.LockAdmin`, then sign back in and turn
  USB debugging off. During a lock it also blocks:
  - safe mode
  - USB and wireless debugging
  - adding users, switching users and guest mode
  - uninstalling any app
  - the app controls in Settings

  All of this is lifted when the lock ends. Only Focus can remove owner status ("Remove owner status" in Settings >
  Focus lock), and only when no lock is running.

## Lock length

- A lock can be made longer at any time: "Extend" on the lock banner adds 5 to 240 min past the current end. A new
  session's lock also extends a running one. A lock is never shortened.
- A lock is at most 24 hours in all, so a mistake can't lock the phone for days.
- Time is counted on the uptime clock. Changing the date or time does nothing. After a restart the lock continues
  with the time that was left (time the phone is off doesn't count), and it comes back on its own at unlock.
- An alarm at the end time lifts the owner restrictions even if Focus isn't open.

## Setup on the phone (once)

1. Open Settings > Focus lock in the app. Each step shows a tick once done.
2. Android 13 and newer block accessibility for sideloaded apps at first. Open App info, tap the three dots at the
   top right, and choose "Allow restricted settings".
3. Settings > Accessibility > Downloaded apps > Focus app lock > On.
4. Allow notification access for "Focus notification block".
5. Battery: Unrestricted. Also, in App info > Battery, turn on "Allow auto launch" and "Allow background activity".
6. In Recents, lock the Focus card so "Clear all" doesn't close it.
7. Switch on Phone admin, turn off USB debugging and Multiple users (not needed when Focus is the phone owner).
8. Keep "Focus app lock" off the accessibility shortcut (volume keys or button). Focus won't start a lock while it
   is on one.
9. Choose the allowed apps.

## App blocks (long blocks of chosen apps)

Focus lock > App blocks. Pick apps and a length from 1 hour to 30 days (or a custom number of days and hours, at most
60 days). Until it ends those apps are covered by the block screen and their notifications are held back.

- A block can only be made longer (Extend: +1 hour, +1 day, +3 days, +1 week), never shorter or cancelled.
- Time is counted on the phone's uptime clock, so changing the date or time does not end it. After a restart the
  time the phone was off counts only if automatic (network) time was on both before and after; otherwise the block
  carries on from where it was.
- While a block runs, phone admin cannot be switched off, and the Settings pages that turn off Focus's
  accessibility service or phone admin are closed. Settings itself, installers, phone managers and Focus cannot be
  blocked, so the phone stays usable.
- Tests: `V116Test` (counting down, clock changes, restarts with and without network time, extend-only, the cap,
  the policy).

## Known limits

- Without phone owner, safe mode (hold power off) starts the phone without downloaded apps, Focus included, until
  the next normal restart; the lock then continues with the time that was left. As phone owner, safe mode is blocked
  during a lock.
- A factory reset from the recovery menu (hardware buttons at power-on) always works. It erases the phone, and no
  app can block it.
- Blocking is tested with simulations (`StrictLockTest`, `StrictLockSimulationTest`): thousands of random days with
  restarts, power cuts, clock changes and extensions, plus the app lock service fed with full-screen, split, floating,
  picture-in-picture and overlay windows. It has not been run on an emulator or a real phone by the tests.
- Other apps' windows drawn over everything (chat heads, floating players) are covered too. The phone's own
  overlays (status bar, navigation, screenshots) are left alone.
- Ongoing notifications (music players, downloads) can't be snoozed. Their apps are still locked.
- A factory reset or a computer with ADB removes anything. Developer options are inside Settings, which is locked.
