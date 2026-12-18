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

## Setup on the phone (once)

1. Open Settings > Focus lock in the app. Each step shows a tick once done.
2. Android 13 and newer block accessibility for sideloaded apps at first. Open App info, tap the three dots at the
   top right, and choose "Allow restricted settings".
3. Settings > Accessibility > Downloaded apps > Focus app lock > On.
4. Allow notification access for "Focus notification block".
5. Battery: Unrestricted. Also, in App info > Battery, turn on "Allow auto launch" and "Allow background activity".
6. In Recents, lock the Focus card so "Clear all" doesn't close it.
7. Keep "Focus app lock" off the accessibility shortcut (volume keys or button). Focus won't start a lock while it
   is on one.
8. Choose the allowed apps.

## Known limits

- Safe mode (holding power off) starts the phone without any downloaded app, Focus included. When the phone
  restarts normally, the lock continues with the time that was left.
- Ongoing notifications (music players, downloads) can't be snoozed. Their apps are still locked.
- A factory reset or a computer with ADB removes anything. Developer options are inside Settings, which is locked.
