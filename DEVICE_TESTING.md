# CallCanvas physical device tests

These checks need real calls and CallCanvas as the default phone app, so they cannot be automated here. Run them on a
test phone, or on a daily phone only after deciding to switch the default dialer temporarily.

## Setup

1. Build and install the debug build: `./gradlew :app:installFossDebug`. It installs as `com.ekaai.callcanvas.debug`
   next to any other dialer.
2. Open CallCanvas Debug and allow Contacts and Phone permissions.
3. Make it the default phone app when prompted, or in Settings > Apps > Default apps > Phone app.
4. Keep a second phone (or a friend) ready to call the test phone. Save that number as a contact on the test phone.
5. Watch timings and fallbacks: `adb logcat -s CallCanvas`.

To undo: Settings > Apps > Default apps > Phone app, pick the previous dialer, then optionally
`adb uninstall com.ekaai.callcanvas.debug`.

## Acceptance scenario

| # | Step | Expected |
| --- | --- | --- |
| 1 | Contacts tab, long press the test contact, overflow > Custom call screen | Library opens with the contact's name and "Uses the standard call screen" |
| 2 | Tap Classic > Customise | Editor opens a copy; the Classic preset stays unchanged in the library |
| 3 | Change background (Background tool), edit text, add a sticker, drag Answer to the top left and Decline to the top right | Elements move with snapping guides; undo and redo work |
| 4 | Tap Save, then back | Library shows the design under My designs, highlighted, "1 contact"; toast "Assigned to ..." |
| 5 | Force stop the app (`adb shell am force-stop com.ekaai.callcanvas.debug`) and reopen the contact's Custom call screen | Assignment still shown |
| 6 | Call the test phone from the saved contact, phone unlocked | The saved design appears (log: "Custom incoming screen shown after N ms") |
| 7 | Tap the repositioned Answer | Call connects; the conventional in-call screen (mute, speaker, hold, dialpad) takes over |
| 8 | Hang up, call again, tap Decline | Call is rejected; caller gets the usual busy or voicemail |
| 9 | Assign the Slide preset, call, swipe right; repeat and swipe left | Right answers, left declines |
| 10 | Assign Rise, call, swipe up; repeat and swipe down | Up answers, down declines |
| 11 | During a call with Slide or Rise, drag the handle half way and let go; also drag off the track | Handle springs back, nothing happens, phone keeps ringing |

## Presentation and lifecycle

| Case | How | Expected |
| --- | --- | --- |
| Screen off | Lock and turn off the screen, then call | Screen wakes and shows the custom design over the lock screen |
| Locked, screen on | Lock screen visible, then call | Custom design shown; answering does not require unlocking |
| Unlocked, other app in front | Open another app, then call | Depends on "Always show incoming calls in full screen" in Settings: full screen custom design, or a heads-up notification whose tap opens it |
| Notification actions | Pull down the heads-up notification | Answer and Decline buttons there still work |
| Process killed | `adb shell am kill com.ekaai.callcanvas.debug`, then call | Telecom restarts the service; design still appears (first load may be slower) |
| Call waiting | Be on a call, receive a second call from the assigned contact | Conventional call waiting UI is used on purpose |
| Unknown number | Call from a number not in contacts | Standard screen, or the "all callers" design if one is set |
| Private number | Call with caller ID hidden | Same as unknown; name shows "Private number" |
| Deleted contact | Delete the assigned contact, call from that number | Standard screen or "all callers" design; no crash |
| Missing image | Assign a design with an imported image, delete the file with `adb shell run-as com.ekaai.callcanvas.debug rm files/callcanvas/assets/images/*`, then call | Design shows without that image |
| TalkBack | Enable TalkBack, call with a swipe preset | Swipe control exposes separate "Answer" and "Decline" buttons; double tap works |
| Slow load | Watch log for "skipped: timeout" | If resolution takes longer than 600 ms the standard screen is shown instead |

## Also check

- Mute, hold, speaker and Bluetooth audio routing after answering from a custom screen (unchanged code path).
- Dual SIM: both SIMs ring with the custom design.
- Rotation and font size changes while ringing.
- Different Android versions or OEM ROMs, which differ in full-screen intent and lock screen behaviour.
