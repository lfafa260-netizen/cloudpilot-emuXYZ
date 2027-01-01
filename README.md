# CloudpilotEmu for Android

A Palm OS emulator for Android phones and tablets — fully native, built with
Kotlin and Jetpack Compose over the original C++ emulator cores.

**by Sawyer**

> **A fork, developed with gratitude.** This project is a fork of the
> original [CloudpilotEmu](https://github.com/cloudpilot-emu/cloudpilot-emu)
> by Sven Peter (Cloudpilot). It gradually evolved from the web version into
> a native Android application. The emulator cores, device definitions, and
> Palm OS handling all originate from Sven's work, from Dmitry Grinberg's
> [uARM](https://github.com/uARM-Palm/uARM) and rePalm, and from the original
> POSE emulator. All respect and credit for that foundational work belongs to
> its authors — this fork simply brings the same beloved emulator to native
> Android with a modern interface. Upstream development continues at
> [cloudpilot-emu/cloudpilot-emu](https://github.com/cloudpilot-emu/cloudpilot-emu),
> and we encourage everyone to support it.

## About

CloudpilotEmu for Android runs original Palm OS ROMs (versions 1.0 through
5.4) and rePalm, the open-source reimplementation of Palm OS 5, directly on
your Android device. There is no WebView and no web wrapper: the POSE
(Dragonball) and uARM (ARM) emulator cores are compiled with the Android NDK
and run as native libraries under a fully native Kotlin / Jetpack Compose
interface.

## Features

- **Native performance** — emulator cores in C++ via NDK/JNI, no browser
  overhead
- **Palm OS 1–4** (Dragonball) and **Palm OS 5 / rePalm** (ARM) emulation
- **38+ device profiles** — PalmPilot to Tungsten TX, Sony CLIÉ, Visor,
  HandEra, Acer, and more, each with its correct screen, silkscreen, and
  hardware buttons
- **Faithful controls** — tap/drag pen input, Graffiti silkscreen zones,
  hardware buttons and 5-way navigator, on-screen keyboard
- **Multiple sessions** — run several devices side by side, each with its
  own ROM, memory image, and savestate
- **Memory cards** — attach, create, and export SD / Memory Stick images
- **App management** — install `.prc` / `.pdb` files, back up databases to
  ZIP, export memory and ROM images
- **Networking** — optional tunnel proxy for Palm OS networking (see
  [doc/networking.md](doc/networking.md))
- **Audio** — Palm OS sound through the native audio stack
- **17 color theme presets** — from the classic Indigo to Sakura Pink,
  Bubblegum, and Cyber Neon, each with light and dark variants; plus a
  "Dynamic You" preset that follows your wallpaper on Android 12+
- **Clipboard sync** and a configurable proxy server

## Requirements

- Android 7.0 (API 24) or newer
- ARM device (arm64-v8a or armeabi-v7a — both are provided)
- A Palm OS ROM image, dumped from your own device (no ROMs are included)

## Installation

1. Download the APK for your device from the
   [Releases page](https://github.com/lfafa260-netizen/cloudpilot-emuXYZ/releases):
   `cloudpilot-emu-android-<version>-arm64-v8a.apk` for modern devices, or
   `cloudpilot-emu-android-<version>-armeabi-v7a.apk` for older 32-bit ones.
2. Allow installation from unknown sources for your browser/file manager
   (Android will offer this when you open the APK).
3. Open the APK to install, then launch **CloudpilotEmu**.
4. In the setup wizard, pick a device profile and provide your Palm OS ROM.

A suitable rePalm ROM can be downloaded from the
[CloudpilotEmu website](https://cloudpilot-emu.github.io) or from
[PalmDB](https://palmdb.net/app/palm-roms-complete). For other Palm OS
versions, please dump the ROM from a device you own.

## Emulated devices

- Pilot, Palm Pilot
- Palm III, IIIx, IIIxe, IIIe, IIIc
- Palm V, Vx
- Palm VII, VII EZ, VIIx
- Palm m100, m105, m125, m130
- Palm m500, m505, m515, m520 (unreleased prototype)
- Palm i705
- Tungsten W
- Tungsten E2, E3 (DM-grinberg widescreen E2), and the rePalm paravirtualized
  platform with selectable resolutions and RAM sizes
- HandEra 330, 330c
- Sony PEG-S300, S320, S500C, T400, T600C, T650C, N600C, N700C, NR70
- Acer S1x
- Legend P168 (no SD card support)

## Emulation notes

### Palm OS 4 and earlier (POSE base)

CloudpilotEmu is derived from the original POSE sources, adapted over years
of development: 32/64-bit clean, timing close to real hardware, usable full
16 MB on the m515, working 2bpp grayscale, SD card and Memory Stick
emulation, rewritten savestates, and MQ11xx video acceleration on CLIÉ
devices, among many other fixes.

### Palm OS 5 (uARM base)

OS 5 emulation is based on Dmitry Grinberg's uARM, extended with direct
m68k execution on the host, accurate timing, audio, savestates, and database
install/export. OS 5 was designed for ARM CPUs at several hundred MHz;
modern phones handle most software comfortably, but demanding native ARM
titles may still vary by device.

### rePalm paravirtualization

The paravirtualized rePalm platform replaces real hardware with a minimal
host interface and runs roughly 40% faster than an emulated E2, with a
choice of resolutions and RAM sizes when creating a session.

## Known limitations

- Audio timing follows the emulator refresh rate; sound effects that rapidly
  modulate the signal may not be reproduced perfectly.
- On rare occasions, installing files or changing the HotSync name can catch
  Palm OS at a bad moment and crash the session (this is inherited from
  upstream; a Palm IIIc with Palm OS 3.5 and the launcher category menu open
  is the classic trigger).
- Tungsten W, i705, PEG-T650C, and PEG-NR70 cannot sleep correctly; sleep is
  disabled for them.
- On CLIÉ devices, audio goes beyond beeps only where the hardware does; the
  PEG-NR70's MQ-1168 2D acceleration is not emulated beyond framebuffer
  support.
- Formatting an unformatted Memory Stick in a Palm OS 3.x CLIÉ locks up the
  guest.
- On OS 5, keyboard input, clipboard, and network integration are limited;
  changing the HotSync user name is not supported (use MultiUserHack or
  similar).
- The emulated Tungsten W does not provide a full 5-way D-pad, even though
  the device suggests one.

## Building from source

### Android app

Requirements: JDK 17, the Android SDK (platform 35), an NDK (27.x works
well), and CMake 3.22+.

```bash
git clone https://github.com/lfafa260-netizen/cloudpilot-emuXYZ.git
cd cloudpilot-emuXYZ/android
./gradlew assembleRelease
```

The APKs are produced in `app/build/outputs/apk/release/`, split per ABI
(`arm64-v8a` and `armeabi-v7a`). If the `ANDROID_KEYSTORE_*` /
`ANDROID_KEY_*` environment variables are set, the release is signed with
your key; otherwise the debug key is used for local builds. CI release
builds are driven by pushing a version tag (see
`.github/workflows/android-release.yaml`).

### Project layout

- `src/` — the original C++ emulator cores (POSE Dragonball, uARM ARM,
  rePalm support, skins, networking proxy protocol)
- `android/app/src/main/cpp/` — CMake glue and the JNI bridges
  (`libcpemu.so`, `libuarm.so`)
- `android/app/src/main/java/` — the native Kotlin / Jetpack Compose app:
  session management, emulation screen, settings, networking proxy client

The upstream web and desktop builds described in the original project remain
in this tree (`web/`, `src/Makefile`) for reference; this fork's releases
ship the Android app only.

## Reporting issues

Please open an issue on this repository's
[issue tracker](https://github.com/lfafa260-netizen/cloudpilot-emuXYZ/issues).
For bugs in the emulator cores themselves, the upstream project at
[cloudpilot-emu/cloudpilot-emu](https://github.com/cloudpilot-emu/cloudpilot-emu)
is the authoritative place — and the friendliest place to say thank you.

## Credits

- Original CloudpilotEmu (POSE adaptation, web app, device work): **Sven
  Peter (Cloudpilot)** and contributors
- OS 5 ARM emulation (uARM) and rePalm: **Dmitry Grinberg**, with Palm OS
  wisdom throughout
- SDCTL emulation enabling the full 16 MB of RAM on the m515: taken from
  [Mu](https://github.com/meepingsnesroms/Mu)
- Artwork for the original project: Paolo Lazatin
- Zipfile I/O: the [zip library](https://github.com/kuba--/zip)
- Protobuf (de)serialization in C++: the [NanoPB](https://github.com/nanopb/nanopb) library
- FAT support: built on [dosfstools](https://github.com/dosfstools/dosfstools)
  and [FatFs](http://elm-chan.org/fsw/ff)
- This Android-native fork, its Compose interface, and its theme system:
  **Sawyer**

### Dependencies of the Android app

- [Jetpack Compose](https://developer.android.com/jetpack/compose) (Material 3)
- [OkHttp](https://square.github.io/okhttp/) for the networking proxy client

## License

This program is free software: you can redistribute it and/or modify it under
the terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. See [LICENSE](LICENSE) for the full text.

Palm OS is a trademark of Palm, Inc. This project is not affiliated with or
endorsed by Palm, Inc. or ACCESS. You will need a Palm OS ROM image to use
the emulator — please dump it from your own device.
