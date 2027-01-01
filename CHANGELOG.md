# Changelog

Bedroom TV is three parts that are released together: **Bedroom Home** (the TV app), **TV Remote** (the phone app)
and the **PC tools** (control panel and scripts).

Made for and tested on: **Philips 4K UHD Android TV, made by Funai** (Android TV 9 / API 28, device codename
`freesia`, build `PTM5.200218.905`, 1920×1080 UI at 320 dpi, 1.3 GB RAM). Phone app: Android 8.0 or newer.

| Current versions | |
|---|---|
| Bedroom Home (TV) | **2.6.0** (versionCode 55) |
| TV Remote (phone) | **3.14.0 "Jolly Jackal"** (versionCode 40) |
| PC control panel | **v4.2.2** |

> Older entries were reconstructed from the project notes and the APKs built along the way, so very early
> releases are summarised rather than listed one by one.

---

## Bedroom Home (TV app)

### 2.6.0 — 2027-01-01
- **Shiny hunter: choose the nature and how many perfect IVs** (starters, gifts and legendaries, with RNG timing). It works
  out from the first Pokémon how the game rolls IVs, then waits for a frame that gives all of it. "Best" picks the usual
  competitive natures for that Pokémon.
- **Much shorter waits.** It looks far ahead right after each restart, and restarts again when the next good frame is further
  off than a fresh set of random numbers would be on average.
- **Countdown** to the shiny frame, sent to the phone. It notices the Shiny Charm by itself.

### 2.5.0 — 2027-01-01
- **Shiny hunter: RNG timing** for starters, gifts and legendaries. It reads the game's random numbers, looks ahead for a
  frame that gives a shiny, steps the game to it frame by frame and presses A there. Still never writes to the game. If the
  timing doesn't work out somewhere, it goes back to normal hunting by itself.

### 2.4.4 — 2027-01-01
- **Fixed: starter and legendary hunts didn't start on current RetroArch.** It ignores a reset until it's asked twice
  ("Press again to reset"). The hunter now asks until the game really restarts, and otherwise uses the game's own
  A + B + Start + Select. Tested on RetroArch 1.22.2 and 1.18.

### 2.4.3 — 2027-01-01
- **Shiny hunter: a log** of every step (kept across hunts), and while it waits it says what for: no answer from RetroArch,
  no game, wrong core, or its menu is open.
- Fixed: now and then (17 seconds out of every 18 minutes of play) it couldn't find the game.

### 2.4.2 — 2027-01-01
- **Shiny hunter:** with RetroArch open but no game running, it said the emulator was the wrong one. It now asks to open the
  game.

### 2.4.1 — 2027-01-01
- **Shiny hunter:** never presses anything while RetroArch's own menu is open; waits and carries on afterwards. Fast-forward
  also works for wild hunts, and waiting times shrink with it. Takes the chosen starter reliably (at some speeds it
  could pick the middle ball). Walks back to its line after each battle instead of slowly drifting out of the grass.

### 2.4.0 — 2026-12-31
- **Shiny hunter for Pokémon Super Emerald.** Reads the running game through RetroArch's network commands and uses the
  game's own rule to tell whether a Pokémon is shiny. It never writes to the game. Three ways to hunt: restart the game
  until a starter, gift or legendary is shiny; walk in grass and run from everything that isn't; or just watch while you
  play. Stops, lets go of the buttons and sounds an alarm at a shiny. Also stops at trainers, low HP, or when it gets stuck.
- Finds the game's data by what it looks like, so new releases of the hack shouldn't break it.
- Tested with RetroArch 1.18 + mGBA on a PC and a stand-in cartridge (`tools/shiny-test`), not yet with the real game on
  the TV.

### 2.3.3 — 2026-12-31
- The pairing page links to the TV Remote download, and goes there instead of a Play Store error when the app isn't
  on the phone.

### 2.3.2 — 2026-12-29
- Tailscale support removed: the phone remote server only accepts devices on the home network again.

### 2.3.1 — 2026-12-28
- The PC panel's instant remote buttons work with release builds again: the TV gives the panel its own key, which
  can only press remote buttons. The pairing key stays on the TV.
- PS1 `.bin` files sent from the phone go to the PS1 folder, next to their `.cue` (they went to Other). Genesis
  `.bin` games go to Genesis.

### 2.3.0 — 2026-12-25
- **Fireplace, remade from scratch.** The flames are now a real 3D gas simulation burning around the logs (still
  original, no footage), in a ray-traced brick hearth that is lit by those flames, so the walls, logs and floor
  flicker with them. Charred logs, ash, uneven coals, drifting sparks, and a 30-second loop without a visible seam.
- **New fire sound,** made live so it never repeats: soft flutter, crackles that come in bursts, the odd pop, and
  a little echo from the firebox. The "Fireplace" sleep sound is the same one.
- The videos are inside the app now. Nothing has to be copied from the PC, and the old copy on the TV is removed
  the first time you open Fireplace.
- Press the green button five times in the Fireplace. 🎅

### 2.2.1 — 2026-12-14
- When the phone's and the TV's clocks are more than 5 minutes apart, the TV now says so instead of
  "bad signature", and these refusals no longer count toward the 5-minute lock-out.

### 2.2.0 — 2026-11-22
- **Fireplace:** its own app in the TV's app list. A 4K fireplace (an original, computer-generated fire made by
  `tools/fireplace_render.py`, no footage) played on the TV's video layer, the only part of this TV that shows
  true 4K, with a generated crackling sound. OK = sound on/off, Up/Down = volume, Back = leave; turns itself
  off after 4 hours. The video is copied to the TV by `tools\update.cmd`.
- **More sleep sounds:** thunderstorm, fireplace, night train, crickets and a brook (all generated on the TV).
  Sleep Sounds now shows four sounds per row.
- **Two-phone multiplayer:** with the gamepad on "Auto", the first phone to press a button is Player 1 and the
  next is Player 2. Each phone shows which player it is.
- **Game picture mode:** opening RetroArch from Bedroom Home switches the TV to its own Game picture mode (less
  delay), and back to your usual mode on the home screen. Only uses modes the TV's picture service offers.
- **Cheat codes:** add, switch on/off and remove cheats per game from the phone. They're written where
  RetroArch looks for them (`cheats/<emulator>/<game>.cht`) and RetroArch's "auto-apply cheats" is turned on
  (its settings are backed up first). Only while RetroArch is closed.
- **Internet speed test** (download, upload, delay) with a history, for the phone.
- **TV info for the phone:** the TV info details, readable and searchable on the phone.
- **Photo frame transitions:** fade, slide, Ken Burns (slow pan and zoom) or mosaic.
- Wi-Fi self-repair looks at every network, so a VPN like Tailscale can never look like "Wi-Fi is down".

### 2.1.0 — 2026-11-22
- **TV info** button next to Settings: everything the chip and Android report, in sections. Processor (cores,
  type, every core's speed and range), graphics chip and OpenGL, memory and compressed swap, storage chip and
  its wear, display modes and HDR, every video/audio codec and its limits, sound outputs and formats,
  copy-protection (DRM) levels, network, remotes / gamepads / Bluetooth, sensors, software versions, what's
  running, the kernel, and the full list of system properties. Read only. OK on a section reads it again.
- The top row of buttons scrolls sideways when they don't all fit.

### 2.0.2 — 2026-11-22
- Previous, Next, Play and Pause are on the fast remote link too (instant from the PC panel, like the arrows).

### 2.0.1 — 2026-11-22
- **Control from anywhere with Tailscale:** the phone remote server also accepts your private Tailscale network
  (100.64.0.0/10, only devices signed in to your Tailscale account). Requests still have to be signed with the
  pairing key. The TV tells the phone its Tailscale address.

### 2.0.0 — 2026-11-22
- **Sleep Sounds:** its own app in the TV's app list (and in All apps). Rain, ocean, fan, deep / soft / white
  noise, made live on the TV (no recordings). Plays alongside other apps without pausing them (never interrupts
  YouTube), keeps going after you leave, sleep timer with a one-minute fade-out, volume, and a Screen off button.
- **Up next:** a button in the top row (with a picture of the latest item) opens what you were part-way through
  in YouTube, YouTube Music, Hulu and other apps. YouTube items reopen at the same spot. Hold OK to remove one.
  (Android's own "Watch next" list is locked to system apps on this TV, so Bedroom Home keeps its own.)
- **Weather background:** the home screen backdrop matches the weather: stars on a clear night, rain streaks,
  clouds, snow, fog. A still picture, so it costs nothing while the TV sits on the home screen.
- **Seasonal themes:** autumn leaves, Halloween bats, holiday lights, snowflakes, spring petals, summer fireflies;
  automatic by date or picked on the phone. Kept to the edges of the screen.
- **Sunrise and sunset** times under the weather.
- **Memory watchdog:** if memory runs very low while nobody's watching, Bedroom Home frees its own caches.
- Temperature in the health report and a small reading on the home screen, on TVs that report one (this Philips
  set doesn't, so nothing is shown and it stops checking).
- Release builds: installed by `tools\update.cmd`, not debuggable, same signing key (installs over the old one).

### 1.9.0 — 2026-11-22
- **Fix: the TV restarting by itself at night.** The TV's logs showed it being reset by its own hardware while
  Bedroom Home kept redrawing the animated weather and changing the Photos thumbnail all night (about 20–25 %
  of the processor with nobody watching, and the TV's memory overflow 100 % full). Animations now stop after
  10 minutes without a button press, and whenever the TV is resting or the screen is off; any button brings
  them back. The Photos thumbnail changes every 30 seconds instead of 5, and the play-time check stays quiet
  while the screen is off.
- **Night clean-up:** after an hour of rest / screen off, closes video apps that are open but not playing
  (Hulu, Netflix, …). Never YouTube, YouTube Music, anything playing, the app on screen, or RetroArch.
  Can be turned off on the phone (Bedroom tab).
- **Wi-Fi self-repair:** if Wi-Fi has been fully disconnected for 3 minutes, Bedroom Home switches it off and on
  (at most every 15 minutes). A working connection is never touched.
- **Health report** for the phone and PC: uptime, why the TV last started, recent restarts, free memory, how busy
  it is, and what Bedroom Home did overnight.
- Gives memory back when Android asks (decoded banners and cover art are rebuilt later).
- **USB drive for games:** with a USB drive plugged in, new games go to RetroArch's folder on the drive.

### 1.8.0 — 2026-11-01
- **Share to TV:** links shared from the phone open on the TV (YouTube links in the TV's YouTube app, YouTube
  Music links in YouTube Music, other links in whatever app opens them). Shared photos show full screen right away
  and go into a "Shared from phone" album. The TV wakes first if it's resting.
- **Play time:** counts time played per RetroArch game (merged with RetroArch's own runtime logs when it keeps
  them). Shown on the Continue card ("X h played") and in the phone's Games tab.
- Photo frame can open on a specific photo (paused) and jump to a new one while it's already showing.
- Removed unused code.

### 1.7.4
- Fixed: moving the brightness slider quickly could leave the extra-dim layer stuck on.

### 1.7.3
- **Continue card** in the space between the clock and the weather: the last RetroArch game with a picture of
  where you left off (RetroArch's save-state screenshot, or its box art/title picture), the game name and
  "your spot · 2 h ago". Hold OK on it to turn on RetroArch's save-on-quit / load-on-start (keeps a backup of
  RetroArch's settings; only while RetroArch is closed).

### 1.7.2
- **Brightness:** more range at the dim end. 25–100 is the backlight on a curve; below 25 the backlight stays at
  its lowest and a see-through black layer makes the picture up to ~85 % darker. The layer comes back after a reboot.

### 1.7.1
- Photo frame: "← Home" now works with touch / PC clicks; the photo counter moved to the top-right so it no longer
  covers the date.
- More space between the top buttons and the Watch row.

### 1.7.0
- **Tidier top row:** one row of compact buttons under the clock (All apps, Photos, Continue, Sleep, Phone, Settings).
- **Photos button** shows a small thumbnail that cycles through your photos.
- **Photo frame controls:** ← Home, previous / pause / next, a counter; tap the left / middle / right of the
  screen; remote arrows and OK work too.
- **Albums:** each subfolder of the PC's `TV Photo Frame` folder is an album; the phone picks which one shows.
- Frame options from the phone: album, shuffle, slow zoom, fill screen, clock, temperature, time per photo.
- Backlight API for the phone and PC brightness sliders.

### 1.6.x
- **Bedroom features:** bedtime button (night mode, bedtime volume, sleep music, then rest), night mode (dimmer
  backlight + optional warm tint), wake-up alarm with volume ramp, screensaver replacement (rest or photo frame),
  photo frame with two-way PC folder sync and uploads from the phone, storage check and cache cleaner,
  second player gamepad, Continue last game, voice search support.
- 1.6.2: phone key presses are de-duplicated per sender (no double presses).
- 1.6.3: gently animated weather icons.
- 1.6.4: touch support: a tap or click in the PC's live view presses on-screen buttons.
- 1.6.5: touch from the phone's live view (tap, hold, swipe).

### 1.0 – 1.5 — 2026-10-25 to 2026-10-31
- **Phone remote server** (port 8765), every request signed with the pairing key; QR code pairing from the
  TV's Phone screen.
- Remote keys through the TV's own adb connection ("Allow full remote"); fast key presses over UDP (port 8766).
- Virtual **gamepad** for the phone (shows up as "Bedroom Phone Gamepad").
- **Sleep timer** and **Rest** (looks off but stays online so the phone can wake it); screen off with sound on.
- RetroArch helpers: save files and save states to/from the phone, sending games, a file browser limited to
  RetroArch's folders.
- **Live view** of the TV screen for the phone: hardware H.264 video, with snapshots as a fallback.
- What's playing (now playing card, media controls, close apps).

### 0.3.0 — 2026-10-25
- Full-width responsive layout (TV-safe margins); All apps and Settings as top-bar buttons.
- Made Bedroom Home the TV's home screen (step by step, with an undo timer; only the stock launcher was disabled).

### 0.2.0 — 2026-10-25
- Weather panel (Open-Meteo) with a 5-day strip; city set from the PC.
- Favorites row with an Add / remove picker.

### 0.1.1 — 2026-10-25
- Unfocused banners are dimmed (bright white banners glared), more so at night.

### 0.1.0 — 2026-10-25
- First version: clock, greeting and date; Watch row (Hulu, YouTube, YouTube Music); RetroArch, All apps and
  Settings; focus glow and scale; dims automatically at night.

---

## TV Remote (phone app)

### 3.14.0 "Jolly Jackal" — 2027-01-01
- **The shiny hunter is built into the gamepad**: start, watch and stop a hunt on the TV without leaving the pad. The pad is
  locked while the hunter presses the buttons, so a stray thumb can't spoil it.
- **Countdown timer to the shiny frame** on the gamepad, in the Shiny hunter screen and in the notification.
- **Nature and perfect IVs** to choose, with about how long that takes. Needs Bedroom Home 2.6.0 for hunts on the TV.
- A shiny's nature and IVs are shown with it and kept in the "Found" list.

### 3.13.0 "Lucky Lynx" — 2027-01-01
- **Shiny hunter: "RNG timing"** switch for starters and legendaries, on the TV (2.5.0 or newer) and on this phone.

### 3.12.1 "Rumble Raccoon" — 2027-01-01
- **Fixed:** the same for shiny hunts on this phone.

### 3.12.0 "Rumble Raccoon" — 2027-01-01
- **Gamepad: new top.** Exit and Home on the left, the player in the middle, Menu, Continue and RetroArch on the right, and
  the shoulder buttons in the corners below (L and R on the outside). Before, they ran into each other on most phones.
- **Gamepad: "Hold to reset"** where Menu was. Restarts a Pokémon game (A + B + Start + Select) after holding it for 0.8 s.
- **Shiny hunter: "Hunt log"** next to the Start button, with Share. Start hunting is always tappable and says what's missing.

### 3.11.1 "Pocket Possum" — 2027-01-01
- **Fixed: the bottom of full-screen panels was cut off on Android 15 and newer**, so "Start hunting" couldn't be reached.
  Also fixed in Cheat codes, TV info, Files, Photo frame options and Now playing.

### 3.11.0 "Pocket Possum" — 2027-01-01
- **Shiny hunter: "On this phone".** The same hunts in RetroArch on the phone, without the TV. Needs two RetroArch
  settings switched on by hand once (the screen lists them). Count and Stop are in the notification. Not yet tried on a
  real phone.

### 3.10.0 "Glittering Gecko" — 2026-12-31
- **Games tab: Shiny hunter.** Pick starter, legendary, wild or "I play", see the count, time and chance so far, and get
  a buzz when a shiny shows up, also with the phone locked. Needs Bedroom Home 2.4.0.

### 3.9.0 "Homing Pigeon" — 2026-12-31
- **Updates itself from GitHub.** Looks for a new release when you open it, downloads it, and installs it a minute
  after you leave the app. Android may want a tap the first time (and always on Android 11 and older). Turn it off or
  check by hand under the gear. Only updates signed with the key already on the phone are accepted.

### 3.8.4 "Fireside Ferret" — 2026-12-29
- Tailscale removed. The remote only uses the TV's address on your home Wi-Fi, forgets any Tailscale address it had
  saved, and finds out sooner when the TV isn't there.

### 3.8.3 "Fireside Ferret" — 2026-12-29
- The remote keeps working however far behind the TV's clock is. After a power cut the TV can wake up years in the
  past, which was beyond the old 30-day limit. A TV more than 30 days ahead is still refused, for safety.
- It also carries on by itself when the TV's clock gets fixed, and no longer over-corrects when several requests
  are refused at once.

### 3.8.2 "Fireside Ferret" — 2026-12-14
- Works even when the TV's clock is wrong: when the TV says its clock is off, the remote uses the TV's time for
  its requests (still signed, still one-time). A note says how far off the TV's clock is and how to fix it,
  since the TV's alarm and bedtime use that clock.

### 3.8.1 "Fireside Ferret" — 2026-12-14
- When the TV refuses the phone, the app says why and what to do: the TV's clock is wrong (and by how much),
  the pairing key isn't accepted, the TV blocked the phone for a few minutes, or the phone app needs updating.
- "The TV is answering again. Tap Reconnect." is gone: it showed whenever the TV's port was open, even when
  every request was failing. If the port is open but nothing replies, the app now says Bedroom Home is stuck
  and to restart the TV.

### 3.8 "Fireside Ferret" — 2026-11-22
- **Bedroom tab:** Internet speed card (test, verdict for 4K, history chart), TV info (search everything the TV
  reports), Game picture mode switch, photo frame transition picker.
- **Games tab:** Cheat codes (per game: add, on/off, remove, save to the TV).
- **Gamepad:** Auto / Player 1 / Player 2. Auto lets two phones become Player 1 and 2 by themselves.
- **Tablets:** the app turns sideways, and live view puts the picture and the remote side by side on wide
  screens. Phones stay upright as before.

### 3.7 "Roaming Raccoon" — 2026-11-22
- **Works away from home:** with Tailscale on the TV and the phone, the app learns the TV's Tailscale address
  while you're home and switches to it by itself when the home address doesn't answer (and back again). The
  notification controls and the Quick Settings tile try both too. A note shows when you're connected from away.

### 3.6 "Cozy Capybara" — 2026-11-22
- **Quick Settings tile:** "Bedroom TV" in the phone's pull-down shade. Lit = awake, tap to rest / wake;
  long-press opens the app. (Add it with the pencil icon in Quick Settings.)
- **Touchpad:** D-pad | Touchpad switch on the Remote tab. Swipe to move (one step per finger-width, with a
  little buzz), tap for OK, hold for Back.
- **Game covers:** the Games tab shows box art for each game (from RetroArch's thumbnail library, saved on the
  phone after the first download). List | Covers switch next to Refresh.
- **Home screen look** card in the Bedroom tab: weather background on/off and the seasonal theme.
- Release build (not debuggable), same signing key, installs over 3.5.
- The phone's volume buttons already control the TV while the app is open (since 2.x).

### 3.5 "Healthy Hedgehog" — 2026-11-22
- **TV health** card in the Bedroom tab (restarts, memory, what Bedroom Home did overnight) with the
  "Close idle video apps overnight" switch.
- **Clearer "can't reach the TV":** says whether the TV is restarting/starting up, or off the network, and what
  to do; after a restart it says so ("The TV restarted 3 min ago").
- Games tab shows a USB drive's free space when one is plugged into the TV.

### 3.4 "Sharing Shark" — 2026-11-01
- **Bedroom TV in the Share menu:** share a link or photo from any app to the TV.
- **Play time** card in the Games tab (hours per game, bars, last played).

### 3.3 "Gamepad Gecko" — 2026-11-01
- **New look** matching the PC panel: cards with coloured badges and a main card on each tab
  (Remote, Apps & Sleep, Games).
- **Live view gamepad:** Remote | Gamepad switch under the picture; in full screen the pad sits over the picture.
- Brightness slider shows "extra dim" below 25.

### 3.2 "Bright Badger"
- Photo frame options screen (album, shuffle, slow zoom, fill screen, clock, temperature, time per photo, rest after).
- TV brightness slider on the Remote and Bedroom tabs.

### 3.1 "Tappy Tapir"
- Touch the TV from the live view (tap, hold, swipe); full screen no longer exits on tap.

### 3.0 "Night Owl"
- **Bedroom tab:** bedtime, night mode, wake-up alarm, what to do instead of the screensaver, photo frame
  (add / remove photos), TV storage and cache clean-up.
- Gamepad Player 1 / Player 2, Continue last game, voice search.

### 2.8 "Smooth Sloth"
- While a video plays full screen on the TV, the live view shows what's playing instead of mirroring it
  (mirroring made the TV stutter); "Show live video anyway" button.

### 2.7 "Sleepy Walrus"
- Rest the TV / wake the TV, with a banner when it's resting.

### 2.5 "Swift Heron" – 2.6 "Feather Fox"
- Live view quality choice: Light 360p, Smooth 480p, Sharp 720p.

### 2.3 "Neon Falcon"
- **Live video** of the TV screen (hardware H.264), snapshots as a fallback.

### 2.0 "Iron Badger"
- **Secure pairing:** scan the QR code on the TV; replies from the TV are signed, so a fake reply is blocked.
- Full screen live view.

### 1.9 "Cartridge Yeti"
- **Games & saves tab:** send games and saves, back up all saves, saves listed under each game.
- File browser (RetroArch folders): move, delete, new folder, copy to phone.
- First TV screen viewer (snapshots).

### 1.7 "Disco Badger"
- **Apps & Sleep tab:** what's playing with controls, open apps, close an app, skip to the next episode.

### 1.6 "Turbo Raccoon"
- Screen off (sound stays on).

### 1.5 "Pixel Possum"
- Reconnect button; TV Home and RetroArch buttons on the gamepad; keeps a background connection.

### 1.4 "Floppy Goblin"
- RetroArch saves: copy to the phone, send to the TV, back up all.

### 1.2
- **Phone gamepad** for RetroArch.

### 1.1
- TV controls in the notification (volume, play/pause) with the app closed.

### 1.0
- First version: D-pad remote, Back / Home, volume, play/pause, keyboard, apps.

Versions 1.3, 1.8, 2.1, 2.2 and 2.4 were fix releases with no visible changes.

---

## PC tools

### Control panel v4.2.2 — 2026-12-28
- **Fixed: Send games, Games on TV and Undo > RetroArch settings did nothing.** A mistake in the USB drive check
  added in v4.1 stopped `roms.ps1` from loading at all.
- **Disc games:** pick the `.cue` and its `.bin` files are sent with it, into the same folder. A zipped disc is
  unpacked first, and a missing `.bin` is reported.
- **USB drive:** Games on TV lists the games on it, and Browse games & saves has a TV / USB button.
- **Send saves** with several files picked only sent the first one.
- Instant remote buttons again (needs Bedroom Home 2.3.1; until then the panel uses the slower method).
- Open RetroArch says so when the app can't be opened.

### Control panel v4.2.1 — 2026-11-22
- Previous, Next, Play and Pause buttons use the fast link instead of adb's slow `input` command.

### Control panel v4.2 — 2026-11-22
- **Lives in the tray:** closing the window hides it next to the clock. Double-click to open; right-click for
  Bedtime, Rest / Wake, Screen off / on, Back up saves now, and Exit. Optional "Start with Windows (in the tray)".
- **Notifications** when the TV restarts by itself and when game saves are backed up.
- **Saves backed up after playing:** about 90 seconds after you leave RetroArch, new saves are copied to
  Documents\RetroArch Saves\After playing (keeps the last 10). On/off on the Games page or in the tray menu.
- `tools\update.cmd`: one click builds release versions of both apps, installs the TV app over the current one
  and puts the phone APK in `releases\` (log: update-log.txt).
- `tools\probe.cmd`: read-only check of TV features (temperature sensors, Watch next access).

### Control panel v4.1 — 2026-11-22
- **TV health** card on the Bedroom page (refreshes every 2 minutes).
- **"Why did it restart?"** button: runs the read-only restart check (`tools\restart-diag.ps1`) and opens the report.
- `roms.ps1` sends games to a USB drive plugged into the TV when there is one.

### Control panel v4
- Material Dashboard look (cards, stat cards, dark sidebar).
- **Smooth live view** with scrcpy (real video, quality setting), plus a pop-up remote window.
- Mouse clicks in the live view touch the TV; keyboard control.
- Fast key presses (same signed UDP method as the phone app).
- TV brightness slider in the main window and the pop-up remote (they stay in step).
- Photo frame sync button, weekly backup on/off, bedtime / night mode buttons.

### Scripts
- `photos.ps1`: two-way photo frame sync with albums (subfolders); fixed photos being reported as skipped and
  album photos landing in the wrong folder.
- `saves.ps1`, `roms.ps1`, `weekly.ps1`: RetroArch saves and games, weekly backup (keeps the newest 8).
- `home-step.ps1`, `optimize.ps1`, `tune2.ps1`: home screen setup and reversible tune-ups, each with an undo.
- The TV's address now comes from `tools\tv-address.txt` (kept out of git).
