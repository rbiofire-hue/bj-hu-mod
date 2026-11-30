This is a modded **Open Headunit** (a free, open-source app that turns an Android head unit into an Android Auto screen), made to work properly on the **BAIC BJ30E** stock head unit. Download the `.apk` below.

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

**Still included from the original app:** Android Auto through a USB dongle (wired or wireless), auto-start with the car, key mapping, night mode and everything else Open Headunit does.

**Good to know**
- Tested on **one BJ30E only** (Adayo / Autochips AC8x, Android 9). Other cars or head units may behave differently.
- Installing needs **ADB over Wi-Fi** (for example from a phone with Termux, or a laptop). No root needed, and **nothing in the car's system is changed**. To undo it, just uninstall the app.
- ⚠️ Don't try to move the app into the system folder. On this unit that causes a boot loop and needs a dealer reset.
- Use at your own risk. This is a hobby project, not affiliated with BAIC.

**Install**
```
adb connect <head-unit-ip>:5555
adb install <file>.apk
```
Later updates: `adb install -r <file>.apk` (your settings are kept).

**Credits**
All the hard work is by the original authors: **Open Headunit** by andreknieriem and contributors (https://github.com/andreknieriem/open-headunit), revived from **headunit** by Michael Reid. Big thanks to them! Please report problems with this mod here, not to the original project.
