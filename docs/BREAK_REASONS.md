# Break reasons

When a break ends (Resume or End session), Focus asks why it happened. The answer is a reason chosen from
a list, plus optional free text. Only the reason is counted in the statistics: free text is kept on the
break but not grouped.

## Your own reasons

- **Settings > Timer > Break reasons**: add a reason, rename it, tick "Counts as a distraction", or remove it.
  Built-in reasons (Rest, Food or drink, Distraction, Phone, Interruption, Planned Pomodoro break) can be
  hidden with a switch. "Other" is always offered.
- In the break dialog itself, the "New reason" chip adds one on the spot and selects it. It is kept for
  next time.
- Adding a name that already exists (case ignored) picks that reason, and shows it again if it was
  hidden or removed. Typing a built-in name (or its key, such as "food") brings back the built-in one.

## How they are stored

- A break stores the reason's key in `reasonCategory`: the built-in name (`PHONE`) or `C_<id>` for your
  own. Renaming a reason keeps its key, so past breaks and statistics follow the new name.
- Removing a reason only hides it: past breaks keep showing its name.
- The list lives in two settings, `customBreakReasons` (JSON) and `hiddenBreakReasons`, so it travels with
  the settings backup.
- "Counts as a distraction" puts the reason with Phone, Distraction and Interruption in the insights.
- Statistics, Logs, the session ending screen and calendar events show the reason's name.

## AI and the local API

`list_break_reasons` returns the reasons with keys and the distraction flag. `start_break`, `resume_focus`
and `end_session` take a key, a built-in name or the name of your own reason; an unknown reason on
resume becomes "Other".

Code: `data/BreakReasons.kt`, `ui/screens/BreakReasonsSettings.kt`, `BreakReasonDialog` in
`ui/screens/TimerScreens.kt`. Tests: `BreakReasonsTest.kt`.
