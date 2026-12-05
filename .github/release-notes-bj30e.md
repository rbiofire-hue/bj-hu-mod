## What's new in v29 (5 Dec 2026)
**Added**
- **Window and sunshade by percent, offline too:** say "open window thirty percent" or "open sun shade seventy percent" (10 to 90). Online, any percentage works.
- **Top status strip** in the empty space above Android Auto, shown together with the bottom climate bar. Left: Bluetooth device and Wi-Fi network (grey when not connected), then the BJ mic (cyan ring online, grey ring offline, moving dots while listening or talking) with BJ's words beside it (no more floating voice pill). Middle: open windows as DW / PW / RLW / RRW with percent and the sunshade, only while something is open. Right: outside and inside temperature and the date. It goes black with the bar when Android shows its bars.

**Changed**
- **The bottom climate bar makes its own space.** While the bar is on, Android Auto always leaves room for it at the bottom. New installs start with a bottom inset of 0.
- **No cyan line along the top of the bottom climate bar.**
- **The bar also goes black when you swipe down from the top**, since that shows Android's bottom buttons too.

**Fixed**
- **Air direction on the bar follows the car.** It showed Face + Feet when the car was on Face (the car reports the mode one number higher than it is set). Voice status reads it right too.
- **No empty strip at the bottom with the bar off.** Set Settings › Screen › Insets bottom to 0 once: Android Auto then fills the whole height when the bar is off, and still leaves room for the bar when it is on.
- **Voice "open the sun shade" opens it fully** (it now sends the car's real fully-open position). The Climate test has a Sunshade 11 button to check it.

---

This is a modded **Open Headunit** (a free, open-source app that turns an Android head unit into an Android Auto screen), made to work properly on the **BAIC BJ30E** stock head unit. Download the `.apk` under **Assets** below. This version is **only available here**: it is not on Google Play or any app store, and the original app's downloads won't install over it.

**Screenshots** (orange ambience; the map is an illustration)

<img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/dark-1-strip.jpg" width="49%"/> <img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/light-1-strip.jpg" width="49%"/>
<img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/dark-2-climate.jpg" width="49%"/> <img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/light-2-climate.jpg" width="49%"/>
<img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/dark-3-seats.jpg" width="49%"/> <img src="https://raw.githubusercontent.com/rbiofire-hue/bj-hu-mod/main/docs/screenshots/dark-5-spy-mode.jpg" width="49%"/>

**What this BJ30E mod adds to the original Open Headunit**
1. **Steering wheel buttons work in Android Auto.** On the BJ30E the buttons never reach normal apps, so the original app can't see them. This mod listens to the car's own button service, so next, previous, play/pause, answer and hang up all work.
2. **The star (★) button, or any wheel button, can start Google Assistant.** Every wheel button now shows up in the key mapping screen with its name. Add key binding, press ★, choose Voice Command.
3. **The phone button can be reused.** Set it to Voice Command (or anything else) in the key mapping screen. The car still opens its own phone screen for a moment, then the app brings Android Auto straight back.
4. **Night mode follows your headlights.** Android Auto goes dark when the lights come on, including automatic headlights. Choose Car Headlight Signal in the night mode settings (already set on a fresh install).
5. **Android Auto comes back after reversing.** If Android Auto was on screen when you put the car in reverse, it returns by itself when the reverse camera closes.
6. **Bluetooth turns on by itself** when the car starts. No more switching it on every trip.
7. **Ready-made BJ30E settings.** A fresh install already has the screen size, layout, auto-start, audio and night mode set up for the BJ30E, so there's almost nothing to configure.
8. **Stays up to date with the original app.** Each build includes the latest Open Headunit code, and a fresh build is made twice a month.
9. **Updates keep your settings.** The release build is signed with one fixed key, so a new version installs over the old one without losing anything.
10. **Smaller download:** arm64 only and English only, about 10 MB.
11. **Climate strip and panel.** Temperature, fan, A/C, air direction, seat heating and cooling, defrost and more, right beside Android Auto and on the home screen. Double tap the strip for the full panel; double tap the fan knob for power and the temperature knob for A/C.
12. **Ambience page.** Choose the panel's colour, an Auto / Light / Dark theme, and the screen brightness.
13. **Brightness is remembered** for day and for night, and the screen dims when the headlights come on.
14. **A.E.G.I.S. spy mode.** A James Bond style game on the panel's fourth tab, with radar, missions, music and a recorded British voice. Music stops while driving.
15. **Voice control, "Hi BJ".** Ask for the climate, seats, wheel heat or volume in English or Lao (Gemini, with your own free key), or a fixed English list offline. Settings › Voice control.

**Still included from the original app:** Android Auto through a USB dongle (wired or wireless), auto-start with the car, key mapping, night mode and everything else Open Headunit does.

**Good to know**
- Tested on **one BJ30E only** (Adayo / Autochips AC8x, Android 9). Other cars or head units may behave differently.
- Installing needs **ADB over Wi-Fi** (for example from a phone with Termux, or a laptop). No root needed, and **nothing in the car's system is changed**. To undo it, just uninstall the app.
- ⚠️ Don't try to move the app into the system folder. On this unit that causes a boot loop and needs a dealer reset.
- Use at your own risk. This is a hobby project, not affiliated with BAIC.

**Install**
```
adb connect <head-unit-ip>:5555
adb install BJ30E-OHU_<version>.apk
```
Later updates: `adb install -r BJ30E-OHU_<version>.apk` (your settings are kept).

⭐ **If you like this build, please give it a star** on GitHub (the ☆ Star button at the top of https://github.com/rbiofire-hue/bj-hu-mod). It helps other BJ30E owners find it.

**Credits**
All the hard work is by the original authors: **Open Headunit** by andreknieriem and contributors (https://github.com/andreknieriem/open-headunit), revived from **headunit** by Michael Reid. Big thanks to them! Please report problems with this mod here, not to the original project.

---

## Version history

### v29 (5 Dec 2026)
**Added**
- **Window and sunshade by percent, offline too:** say "open window thirty percent" or "open sun shade seventy percent" (10 to 90). Online, any percentage works.
- **Top status strip** in the empty space above Android Auto, shown together with the bottom climate bar. Left: Bluetooth device and Wi-Fi network (grey when not connected), then the BJ mic (cyan ring online, grey ring offline, moving dots while listening or talking) with BJ's words beside it (no more floating voice pill). Middle: open windows as DW / PW / RLW / RRW with percent and the sunshade, only while something is open. Right: outside and inside temperature and the date. It goes black with the bar when Android shows its bars.

**Changed**
- **The bottom climate bar makes its own space.** While the bar is on, Android Auto always leaves room for it at the bottom. New installs start with a bottom inset of 0.
- **No cyan line along the top of the bottom climate bar.**
- **The bar also goes black when you swipe down from the top**, since that shows Android's bottom buttons too.

**Fixed**
- **Air direction on the bar follows the car.** It showed Face + Feet when the car was on Face (the car reports the mode one number higher than it is set). Voice status reads it right too.
- **No empty strip at the bottom with the bar off.** Set the bottom inset to 0 once: Android Auto then fills the whole height when the bar is off, and still leaves room for the bar when it is on.
- **Voice "open the sun shade" opens it fully** (it now sends the car's real fully-open position). The Climate test has a Sunshade 11 button to check it.

### v28 (5 Dec 2026)
**Added**
- **Voice control for windows and the sunshade.** Say "open my window" (or "open window half", "open window a little"), "close my window", "close all windows", "open the sun shade", "open the sun shade half" or "close the sun shade". Online (Gemini) understands other wordings and languages too. For safety, voice opens only the driver's window; it can close any window.
- **New buttons on the bottom climate bar:** seat cooling at both ends (tap for Off, Low, Mid, High), Auto, Sync, front defrost and rear defrost.

**Changed**
- **Bottom climate bar redesigned:** cyan highlights, narrower temperature pills, and the fan icons spin faster as the fan speeds up. The Power button is gone (the fan or A/C buttons switch the climate on). No seat heat on the bar.
- **Bottom climate bar steps aside for Android's buttons.** When you swipe up from the bottom, the bar goes plain black for a few seconds so Android's own buttons are easy to see, then comes back.
- **Bottom climate bar is always dark** (white icons on black), day and night.

**Fixed**
- **Air direction button on the bar** now steps through all five modes (before, it only switched between Face and Face + Feet).

### v27 (5 Dec 2026)
**Added**
- **Climate bar below Android Auto.** A thin bar in the empty space at the bottom of the screen with driver and passenger temperature, air direction, fan (Off, 1 to 8, Max) and A/C. Turn it on in Settings: "Climate bar below Android Auto (BJ30E)". Tap the left half of a temperature for cooler, the right half for warmer, hold to repeat, or slide along it.

**Changed**
- The side strip and the bottom bar can't be on together: turning one on turns the other off. With the bar on, Android Auto uses the full width of the screen.

**Fixed**
- Nothing new.

### v26 (4 Dec 2026)
**Added**
- Nothing new.

**Changed**
- Nothing new.

**Fixed**
- **Driver and passenger temperature were swapped** (since v24). The panel's main knob and voice now change the driver's side again; the Climate test confirmed which code is which.

### v25 (4 Dec 2026)
**Added**
- **Body test buttons.** The Climate test now shows the window and sunroof positions and has buttons to try moving the windows and the sunshade, to find the car's codes.

**Changed**
- With Sync on, both temperature sides are now set in a single command, the car's own way.

**Fixed**
- **Climate commands got lost.** When voice (or the panel with Sync on) changed several things at once, the commands went out 1 ms apart and the car dropped some, for example the second side's temperature or the air direction. They now go out 0.2 s apart.
- **BJ said the wrong time.** BJ now always reads the time from the car's clock and repeats it exactly.

### v24 (4 Dec 2026)
**Added**
- **Voice: one side only.** Ask for the driver's or the passenger's temperature on its own, for example "set the driver side to 20".
- **Voice: Sync on / off.** Say "sync on" or "sync off" (also works offline).
- **More Climate test buttons.** Sync on/off, air direction 1 to 5, the passenger's temperature and two ways to try the passenger seat cooling, for finding the car's codes.

**Changed**
- Nothing new.

**Fixed**
- **Temperature went to the passenger side.** The driver's temperature (the panel's main knob and voice) now changes the driver's side. With Sync on, both sides are set.

### v23 (4 Dec 2026)
**Added**
- **Any language with internet.** BJ now understands and answers in whatever language you speak to it (Thai, Chinese, Vietnamese, French and more), not just English and Lao. Without internet it still only knows the English command list.
- **Talk over BJ.** While BJ is speaking, say "Hi BJ" to cut it off and ask something new, or "stop" / "be quiet" to end it. Works with or without internet (needs the offline pack).
- **Weather in the welcome (with internet).** The greeting adds a short line about today's forecast where the car is, for example rain on the way.

**Changed**
- Nothing new.

**Fixed**
- Nothing new.

### v22 (4 Dec 2026)
**Added**
- **Choose what BJ calls you.** Settings › Voice control › "What BJ calls you". Type anything, for example "R", "Boss" or your name. Left empty, it uses Agent + your agent name. Used in the welcome card, the spoken greeting and every Gemini reply. Edward's recording without internet still says "Welcome back, Agent".

**Changed**
- Nothing new.

**Fixed**
- **BJ kept waking up by itself.** Directions, the Assistant and music were misheard as "Hi BJ". BJ now ignores the car speakers while Android Auto's directions or Assistant are talking, and only wakes when it hears a clear "Hi BJ" on its own.

### v21 (4 Dec 2026)
**Added**
- Nothing new.

**Changed**
- Nothing new.

**Fixed**
- **Temperatures read wrong.** BJ called 30° outside "chilly", as if it were Fahrenheit. It now knows every temperature is Celsius in Laos, where 30° is hot.
- **The welcome claimed to change things.** The greeting can't touch the car, so it no longer says it set the cabin temperature. When the cabin is hot it still asks "Shall I cool it down?".

### v20 (4 Dec 2026)
**Added**
- **Welcome greeting on/off.** Settings › Voice control › "Welcome greeting when the car starts". Untick it to turn off the welcome card and the spoken greeting.
- **Cooling offer.** If the cabin is over 32° and the A/C is off when you start the car, BJ asks "Shall I cool it down?". Say "yes" (or "cool it down") and it sets max cooling. Works without internet too.

**Changed**
- **A fresh greeting each time (with internet).** BJ makes up a short handler greeting using the time, outside and cabin temperature, instead of one fixed line. The card also shows the cabin temperature.
- **No greeting after a short stop.** If the car was off for less than 15 minutes, the welcome stays quiet.

**Fixed**
- **"What time is it" with internet.** Gemini sometimes said it couldn't tell the time. It now reads the time from the car's clock every time.

### v19 (3 Dec 2026)
**Added**
- **Spoken welcome.** When the car starts, BJ greets you out loud. With internet: "Good morning / afternoon / evening, Agent R. Welcome back." in your chosen Gemini voice. Without internet: Edward's recorded "Welcome back, Agent".

**Changed**
- The welcome card and greeting use the agent name saved in the climate panel's Agent profile, instead of always "R".

**Fixed**
- Nothing new.

### v18 (3 Dec 2026)
**Added**
- Say "thanks", "that's all", "stop" or "goodbye" to end a conversation, also without internet.
- **"Dark mode" / "light mode" by voice** for the climate panel and Android Auto together (also offline). "Automatic mode" goes back to following the headlights.
- **Welcome card.** Each time the car starts, a quiet 3-second card says "Good morning / afternoon / evening, Agent R" with the time and outside temperature, with a soft chime. It works offline and doesn't use Gemini.

**Changed**
- After a reply, BJ waits for a follow-up at most 3 times in a row, then goes back to sleep.

**Fixed**
- **BJ kept listening after every reply.** Music or road noise counted as you talking. Follow-ups now need real words.

### v17 (3 Dec 2026)
**Added**
- **BJ is now your handler.** The assistant calls you "Agent R". The wake word stays "Hi BJ".
- **Music and time by voice.** "Hi BJ, next song", "pause the music", "play music", "previous song", and "what time is it?" (also without internet). To pick a particular song or app, use Google Assistant with the phone button.
- **More voice commands, all handled in the car:** screen brightness ("brighter", "dim the screen"), panel colour ("make the panel red", offline "color jade"), timers ("remind me in 10 minutes", offline "timer ten minutes"; it chimes and shows a note when time is up), speed and gear, and quick scenes: "I'm hot" (A/C, 18 degrees, fan 5, face), "I'm cold" (26 degrees, fan 3, feet) and "defog" (A/C, fresh air, fan 6, windscreen).

**Changed**
- Nothing in this release.

**Fixed**
- **Replies were cut off before the end.** The app stopped the speaker while the car was still playing the last half second, and if BJ kept talking after changing a setting, the reopened mic made it interrupt itself.
- **"Activate spy mode" didn't open the panel.** It now opens the climate panel on the A.E.G.I.S. tab.

### v16 (3 Dec 2026)
**Added**
- Nothing in this release.

**Changed**
- Voice control tells Gemini as soon as you stop talking, so it answers sooner, and waits a little longer for its answer on a slow connection.
- Preview voice shows a message when Gemini doesn't answer, and the log now records what Gemini heard.

**Fixed**
- **Voice control couldn't understand you.** It used a different microphone input from Android Auto, and on the BJ30E that input sounded garbled. It now uses the same microphone as Android Auto (Settings › Microphone Input Source).
- **Voice control heard nothing on some cars.** After "Listening" the assistant never reacted, because the car's speech microphone gave only silence. The app now notices the silence after a moment and switches to the car's phone-call microphone by itself.
- Settings showed Voice control as "Off" after you switched it on and pressed Save. It now updates straight away.

### v15 (3 Dec 2026)
**Added**
- **Voice control, "Hi BJ".** Say "Hi BJ" or "Hello BJ" (or press ★ on the steering wheel) and ask for the fan, A/C, climate power, temperature, air direction, defrost, recirculation, auto, seat heating and cooling, steering wheel heat or the volume. Talk normally in English or Lao: it uses Google's Gemini with your own free API key. The music is turned down while it listens and answers, a small pill at the top of the screen shows Listening / Thinking / Speaking, and you can ask a follow-up straight after without saying "Hi BJ" again.
- **Choose the assistant's voice** from Gemini's 30 voices, with a Preview button.
- **Works without internet too:** with the offline pack (a one-time 40 MB download in Settings), "Hi BJ" and a fixed list of English commands ("fan three", "temperature twenty two", "feet and screen", "A C off"...) work with no signal (a chime and the on-screen pill confirm).
- **"Activate spy mode"** opens the A.E.G.I.S. panel (while parked).
- Find it in **Settings › Voice control**. It's off until you switch it on.

**Changed**
- The download is a few MB bigger, for the offline speech engine.
- With voice control on, the ★ button starts and ends a voice conversation instead of its key mapping.

**Fixed**
- Nothing in this release.

### v14 (2 Dec 2026)
**Added**
- Our own **screenshots** of the climate strip and panel, in the dark and light themes.

**Changed**
- The download is now named **BJ30E-OHU_v14.apk** (the version changes with each release). It still installs over earlier versions and keeps your settings.

**Fixed**
- On a fresh install on a device that isn't a BJ30E, Android Auto is no longer squeezed by room kept for the climate strip.

### v13 (2 Dec 2026)
**Fixed**
- A fresh install now **skips the setup steps** and starts with the BJ30E settings ready and the **climate strip turned on**. The built-in settings were missing these.

**Changed**
- Release pages now list what was added, changed and fixed in every version. Links to Google Play and other app stores were removed, since this version is only available here.

### v12 (1 Dec 2026)
**Fixed**
- The **brightness slider** on the Ambience page now changes the screen brightness. It used Android's own brightness setting, which the BJ30E ignores; it now uses the car's backlight control.

### v11 (1 Dec 2026)
**Changed**
- Buttons on the climate strip and panel **respond faster** on the car. Heavy glow and blur effects were removed, and a tap now redraws only the button you pressed.

### v10 (1 Dec 2026)
**Added**
- **Double tap the fan knob** to turn the climate on or off.
- **Double tap the temperature knob** to turn the A/C on or off.

**Changed**
- A knob only starts turning after a small movement, so a tap is never mistaken for a turn.

### v9 (1 Dec 2026)
**Added**
- **Tap anywhere outside the open panel** to close it.

**Fixed**
- Turning the climate strip off in Settings now hides it **on the home screen too**, not only in Android Auto.

### v8 (1 Dec 2026)
**Changed**
- The panel **slides open more smoothly**, and the page no longer redraws while your finger is on it.

### v7 (1 Dec 2026)
**Fixed**
- The strip was too narrow and the panel looked squeezed on the car's screen. Both now size themselves to the screen.
- Taps that landed in the wrong place or did nothing.
- A stray copy of part of the radar showing in spy mode.

### v6 (1 Dec 2026)
**Added**
- The spy mode handler now **speaks with a recorded British voice** (the car has no built-in speech engine). Voice can be turned off in the Agent profile.

**Fixed**
- The spy mode radar now follows the **ambience colour**.

### v5 (1 Dec 2026)
**Added**
- **Climate strip** at the right edge of Android Auto and the home screen: gear, speed, and temperature and fan knobs. Swipe for more controls.
- **Full climate panel** (double tap the strip): Power, A/C, Auto, Max, recirculation, ionizer, defrost, the five air directions, and **seat heating and cooling** for both front seats. It closes by itself after 8 seconds.
- **Ambience page**: pick the strip's colour, an Auto / Light / Dark theme, and screen brightness.
- **A.E.G.I.S. spy mode**: a James Bond style game on the panel's fourth tab, with a radar, missions, sounds and music. Music stops while driving.
- **Brightness is remembered** for day and for night, and the screen dims to its lowest when the headlights come on. A switch in Settings turns this off.
- A **Climate test** screen in Settings that shows the raw readings from the car.

**Fixed**
- Colours, buttons and seat icons on the car's older built-in web view.

### v4 (30 Nov 2026)
**Added**
- **Android Auto comes back after reversing**, if it was on screen when you put the car in reverse.

### v3 (30 Nov 2026)
**Added**
- **Night mode follows the headlights**, automatic headlights included (Car Headlight Signal).

### v2 (30 Nov 2026)
**Added**
- Android Auto comes straight back after the **phone button** opens the car's own phone screen, when you've given that button a new job.

**Fixed**
- A **hiss from the speakers** while the app was running.

### v1 (30 Nov 2026)
**Added**
- First BJ30E release: steering wheel buttons in Android Auto, any wheel button (★ included) can be mapped to Google Assistant, Bluetooth turns on by itself, ready-made BJ30E settings, and a signed build that updates without losing settings.
