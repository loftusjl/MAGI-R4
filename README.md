# MAGI-R4

Custom firmware for the **HiBy R4 Standard**: Android 16 (LineageOS 23.2) with its own audio app, themes, lock
screens and wallpapers, inspired by the control rooms of Evangelion. It runs on HiBy's own vendor partition.

<p>
<img src="screenshots/home.png" width="24%" alt="Home screen with the panel clock and octagon icons">
<img src="screenshots/lock-tape-deck.png" width="24%" alt="Tape deck lock screen">
<img src="screenshots/lock-at-field.png" width="24%" alt="A.T. field lock screen">
<img src="screenshots/quick-settings.png" width="24%" alt="Quick settings with octagon tiles">
</p>

> **Work in progress. Flashing can brick your player, and there is no warranty.**
> There are no ready-made downloads. Never flash without a full, verified EDL backup of your own player.
> Only the HiBy R4 Standard is supported, not the R4 EVA or other models.

## What you get

- **HiBy's audio hardware controls:** gain, DAC filter, balance, DSD, MQA, amp class, timbre, power mode, line out,
  and MSEB / PEQ / graphic EQ sound tuning
- **Three ways to play:** normal Android, USB DAC (charging or not) and Bluetooth receiver
- **Player habits:** hold switch, knob direction, gain and volume locks, charge limit, status light colours and effects
- **18 themes** and matching wallpapers, with choices of icon frame, top bar, battery shape and clock widget
- **Lock screens** that follow your theme
- **Earbud controls** for AirPods, Galaxy Buds and Soundcore Liberty 4 NC (the newest feature, least tested)

## Using it

<p>
<img src="screenshots/audio-app.png" width="24%" alt="MAGI-R4 Audio home screen">
<img src="screenshots/work-mode.png" width="24%" alt="Work mode screen">
<img src="screenshots/themes.png" width="24%" alt="Themes app">
<img src="screenshots/top-bar.png" width="24%" alt="Top bar choices">
</p>

| To | Do this |
|---|---|
| Change sound settings | Open **MAGI-R4 Audio**, or tap the **Audio Settings** tile |
| Use the R4 as a USB DAC or Bluetooth speaker | **Mode** on the app's home screen, or the **Work Mode** tile |
| Tune the sound | MAGI-R4 Audio → **Sound tuning**; save what you like as a preset |
| Change the look | Open **MAGI-R4 Themes**: Theme, Icons, Top bar and Lock tabs |
| Preview a lock screen | Themes → Lock → **Try it** |
| Add a clock | Long-press the home screen → Widgets → **MAGI-R4 clock** |

Quick settings also has tiles for gain mode and screen flip.

### Lock screens

| Lock screen | Unlock with |
|---|---|
| MAGI consensus | Slide: three computers vote you in |
| Sync ratio | Slide: two waves lock into one |
| A.T. field | Push up: the barrier shatters |
| Cage bulkhead | Slide: the locks release and the doors part |
| M4RT33 tape deck | Drag the latch: the clamps pull back and the deck ejects |

A PIN or pattern, if you set one, is still asked for afterwards.

The tape deck appears when **M4RT33**, a separate music app that is not part of this repository, is installed. Tap the
top, middle or bottom reel for previous, play/pause or next; hold an outer reel to seek.

<p>
<img src="screenshots/lock-cage.png" width="24%" alt="Cage bulkhead lock screen">
</p>

## Building

A fresh clone is not enough to build yet. The scripts also need a synced LineageOS GSI tree in `build/lineage23`,
the toolchain environment in `build/lineage23-tools/env.sh` and the Lawnchair release APK in `build/apps/`.

`MAGIR4_PUBLIC=true` leaves out Google apps and Widevine. No proprietary HiBy files are included here.

| Folder | Contents |
|---|---|
| `vendor/magir4/` | MAGI-R4 Audio, themes, lock screens, system settings |
| `patches/` | changes to LineageOS and Android |
| `tools/` | asset generators (icons, clocks, lock screen art) |
| `upstream/` | third-party GSI patches |
| `licenses/` | font licences |

## Credits

- [LineageOS](https://lineageos.org) and the Android Open Source Project
- [MisterZtr's LineageOS GSI](https://github.com/MisterZtr/LineageOS_gsi) (commit 7bf212f), which includes TrebleDroid's
  patches: `upstream/misterztr-patches/`
- [AndryTheBeast's HiBy R4 firmware](https://github.com/AndryTheBeast/SongateOS-HiBy_R4) (Apache License 2.0):
  wired-output registration, hold switch behaviour, bit-perfect audio and earbud support are adapted from it, with
  changes
- [LibrePods](https://github.com/kavishdevar/librepods): published protocol notes behind the AirPods support
- [Lawnchair](https://lawnchair.app), the launcher
- Fonts under the SIL Open Font License; see [`licenses/`](licenses/) and [`NOTICE`](NOTICE)

An unofficial fan project. Not affiliated with or endorsed by HiBy, LineageOS, Google or the owners of Evangelion.

<sub>Home, quick settings and cage lock screenshots are from an R4; the others are from an emulator.</sub>
