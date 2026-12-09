# Aura Phone — Dialer + Contacts

A native Android phone app (default-dialer capable) with its own design system ("Aura"), built on Jetpack Compose **foundation only** — no Material / Material3 components, icons or ripples.

## Stack

| Area | Choice | Why |
|---|---|---|
| Language | Kotlin 2.1 | |
| UI | Compose Foundation + custom design system | Full control of look and motion; no Material |
| Navigation | navigation-compose with spring transitions | |
| State | ViewModel + StateFlow, ContentObserver-driven flows | Lists update live when contacts / call log change |
| Storage | DataStore (settings, profile), ContactsContract, CallLog, BlockedNumberContract | System providers are the source of truth |
| Telephony | `InCallService` + `TelecomManager` + `RoleManager.ROLE_DIALER` | Real calls when set as default phone app |
| Perf | R8, baseline profile (profileinstaller), device-tier detection, refresh-rate control | "works with the processor and refresh rate" |
| Min / target SDK | 29 / 35 | RoleManager needs 29 |

## Features

### Dialer
- T9 keypad with DTMF tones and haptics (both toggleable)
- Smart T9 search over contact names and numbers, with match highlighting
- Long-press `0` → `+`, long-press `1` → voicemail, long-press `2–9` → speed dial
- Long-press backspace clears; paste number; "Add to contacts" from typed number
- SIM picker for dual-SIM devices

### Recents
- Call log grouped by day, consecutive calls collapsed with a count
- Filters: All / Missed / Incoming / Outgoing
- Swipe right to call, swipe left to delete; clear all
- Tap → contact / number detail with call history

### Contacts
- Alphabetical list with sticky headers and a draggable A–Z fast scroller
- Search by name or number
- Contact detail: call, message, video, email, share (vCard), favourite, block, edit, delete, call history
- Editor: photo (photo picker), first/last name, multiple phones and emails with types, company, title, address, website, birthday, note

### Favourites
- Grid of starred contacts plus "frequently called" from the call log

### Profile ("My card")
- Photo, name, number, email, company, about
- Import from the device's "Me" contact
- Share as vCard or show as a QR code

### In-call
- Incoming call full-screen UI + CallStyle notification (answer / decline)
- Active call: timer, mute, speaker / Bluetooth / earpiece route, hold, keypad (DTMF), add call, swap, merge (conference), end
- Ringtone + vibration respecting ringer mode
- Proximity sensor screen-off during calls, shows over lock screen

### Settings
- Theme: System / Light / Dark, plus pure-black AMOLED
- Accent: Iris, Ocean, Mint, Coral, Amber, Rose, or Wallpaper (Android 12+)
- Refresh rate: Auto / Highest / Standard (60 Hz) — shows the panel's supported rates
- Motion: Auto (device-tier) / Full / Reduced / Off
- Haptics, dial-pad tones, group call log, name order, start tab
- Speed dial (2–9), blocked numbers, default phone app status

## Performance plan
1. **Refresh rate** — `DisplayTuner` picks the highest-refresh display mode at the current resolution (or 60 Hz / system choice) via `preferredDisplayModeId`. All motion is spring/frame-clock based, so it runs at whatever rate the panel is at (60/90/120/144 Hz) without fixed-duration tweens.
2. **Processor** — `PerformanceProfile` classifies the device (media performance class, cores, RAM, low-RAM flag, battery saver) into LOW / MID / HIGH. Motion "Auto" uses it to pick spring stiffness and turn off costly effects (blur-like layers, staggered list entries) on weaker devices.
3. **Startup** — baseline profile rules shipped via `profileinstaller` so hot paths are AOT-compiled; R8 full mode for release.
4. **Lists** — stable keys, `contentType`, immutable models, IO-dispatched provider queries, thumbnail LRU cache.

## Module layout
```
app/src/main/java/dev/shiraken/aura/
  AuraApp.kt, MainActivity.kt
  core/design/   Theme, Type, Motion, Icons, Components, Avatar
  core/perf/     DisplayTuner, PerformanceProfile
  core/util/     Phone formatting, T9, haptics, DTMF, photo loader
  data/          Models + Contacts / CallLog / Settings / Profile / Blocked repositories
  telecom/       CallManager, AuraInCallService, CallNotifier, Ringer, CallActivity, receivers
  ui/            home, dialer, recents, contacts, favorites, detail, editor, profile, settings, blocked, onboarding
```
