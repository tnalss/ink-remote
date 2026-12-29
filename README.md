[English](README.md) | [한국어](README.ko.md)

# InkRemote

**Minimal wireless page-turner for Android e-readers & tablets (`Bluetooth HID` + `Wi-Fi Volume-Key Remote` + `QR Web Remote`)**

[![Release](https://img.shields.io/github/v/release/tnalss/ink-remote)](https://github.com/tnalss/ink-remote/releases)

Forgot your Bluetooth page turner? **InkRemote** is an ultra-lightweight (~150–220 KB) native Android app that turns your smartphone into a wireless page-turning remote for almost any e-reader or tablet.

- **Bluetooth-capable readers / tablets / iPad**: Turn an **Android 9+ phone** into a genuine Bluetooth HID keyboard — **no app, no Wi-Fi, and no root needed on the reader.**
- **Wi-Fi-only e-readers / iPhone users**: Use **Wi-Fi mode** to turn pages from the phone app (using volume keys or touch) or scan the built-in QR code from any mobile browser.

---

## Google Play Closed Testing (Phone Remote)

Closed testing is underway ahead of the public Google Play release (12 testers × 14 days):

1. **Join the Tester Google Group**: https://groups.google.com/g/inkremote
2. **Opt-in & Install on Google Play**: https://play.google.com/apps/testing/com.reoitapp.inkremote

> - Open step 2 with the **exact same Google account** used to join the group in step 1.
> - If initial store review is still pending when you see this, joining the Google Group in advance lets you install immediately once approved.
> - **Edition note**: The Play Store build is the **Phone Remote edition** (Bluetooth HID + Local Wi-Fi client). For non-Bluetooth readers that need the reader-side Wi-Fi server, install `InkRemote.apk` (full edition) on your e-reader from [GitHub Releases](https://github.com/tnalss/ink-remote/releases).

---

## Which Mode Should I Use?

| Reader Device | Phone (Remote) | Mode | What You Need on the Reader |
|---|---|---|---|
| **Bluetooth E-Reader / Tablet / iPad** | Android 9+ | **Bluetooth** | **Nothing** (pair via Bluetooth only) |
| **Wi-Fi E-Reader (Android 7–16)** | Android / iPhone | **Wi-Fi** | Install `InkRemote` + enable Accessibility once |
| **Legacy E-Reader (Android 4.4.2, rooted)** | Android / iPhone | **Wi-Fi** | Install `InkRemote` + grant root (`su`) access |

---

## Highlights (v1.3.4)

- **Fixed Reader Connect Code (PIN) & PC Hotkey Auto-Discovery**: Optionally set a fixed 4-digit PIN in Reader **Settings → Remote Controls → Fixed Connect Code (PIN)** (random by default; applies immediately while running), and use the new UDP (`8766`) **Auto-Discover** button/tray action in the Windows PC hotkey app (`pc-hotkey/`) to auto-fill IP and PIN in one click.

- **Haptic Feedback Toggle**: Turn short vibration on page turns ON or OFF anytime in **Settings → Controls → Haptic Feedback**.
- **Themed Code & URL Input Modals**: Replaced legacy popup input dialogs for the 4-digit connect code and manual URL entry with custom modal cards matching your active Dark (OLED) or E-Ink (Light) theme.

- **Themed In-App Settings Screen**: Replaced legacy popup dialogs with a dedicated, flicker-free full-screen settings view featuring section cards, `ON / OFF` pill toggles, and segmented controls that seamlessly match your active Dark (OLED) or E-Ink (Light) theme.
- **Improved Auto Theme Detection**: Fixed an issue where Samsung Galaxy and other smartphones could be mistakenly detected as E-Ink devices in Auto theme mode, and refined Bluetooth device sorting hints.

- **E-Ink High-Contrast Remote Theme (`Auto` / `E-Ink` / `Dark`) & Page-Key Support**: Remote mode now automatically switches to a crisp white-background, black-border E-Ink theme on detected e-readers (Onyx Boox, Palma, Hisense, InkPalm, Moaan, Hanvon, Supernote, RIDI, Crema, Meebook, Bigme, Kobo, etc.) and can be toggled manually in **Settings → Remote Theme**. Physical **`PageUp / PageDown`** keys now turn pages alongside volume keys, and the web remote footer includes a **`Theme`** toggle (saved in `localStorage`).

- **4-Digit Connect Code (No Server · QR Optional)**: The reader now displays a large 4-digit pairing code above the QR code. Enter the 4 digits in the phone app (`Remote` → `Wi-Fi` → **`Code`**) to auto-connect via last IP fast-check → UDP broadcast → parallel `/24` subnet HTTP scan fallback (works even on routers/hotspots that block UDP broadcast).

- **Clean Minimal UI & Adaptive Icon**: Distraction-free OLED pure-black remote (`‹ Prev` / `Next ›`) and high-contrast E-Ink reader mode with a crisp adaptive icon, with all advanced options tucked neatly into **Settings**.
- **Android 15+ (`targetSdk 35`) Ready & Smart Auto-Reconnect**: Supports Android 15+ edge-to-edge system bars cleanly while preserving Android 4.4.2 KitKat compatibility, defaults to Bluetooth mode on Android 9+ phones, and auto-reconnects to your last paired device.
- **English & Korean Support**: Switch live between **Auto**, **English**, and **한국어** anytime in **Settings** (defaults to English on non-Korean devices).
- **True Bluetooth HID Keyboard (`Android 9+`)**:
  - Zero reader-side installation — works offline on flights, subways, or cafes.
  - 4 key presets in Settings: `PageUp / PageDn` *(default)* · `Left / Right Arrows` · `Volume Up / Down` · `Up / Down Arrows`.
- **Wi-Fi & QR Web Remote (`Android 4.4+` / `iPhone`)**:
  - **Rootless Android 7.0–16**: Uses Accessibility gestures (`InkRemote Page Turn`) — works across Kindle, Kobo, Moon+ Reader, Libby, Ridibooks, Millie, and manga apps.
  - **Rooted Android 4.4.2**: Automatically parses `/vendor/usr/keylayout/` and `/system/usr/keylayout/` (`imx-keypad.kl`, `gpio-keys.kl`) for device-specific `PAGE_UP`/`PAGE_DOWN` scan codes and injects them via a persistent `su` pipe.
  - **4-Digit Code, UDP Auto-Discovery & Built-in QR Code**: Android clients connect via 4-digit code (with `/24` subnet scan fallback when UDP broadcast is blocked) or auto-discover on port `8766`; iPhone/browser clients scan the generated QR code (pure Java, zero external libraries) to open a code-protected controller on port `8765`.
  - **Volume-Key Control & Convenience**: Use physical volume keys (`Down = Next`, `Up = Prev`, reversible in Settings), keep-screen-on toggle, optional front-light/warmth controls, auto Wi-Fi toggle, and idle auto-stop timer.

---

## Installation & Quick Start

Download **`InkRemote.apk`** (`minSdkVersion 19`, `targetSdkVersion 26`, v1+v2 signed) from [GitHub Releases](https://github.com/tnalss/ink-remote/releases):

```bash
adb install -r ./InkRemote.apk
```

### A. Bluetooth Mode *(No Wi-Fi · Nothing installed on reader)*
1. Install `InkRemote` on your **Android 9+ phone** only and select **`Remote`** → **`Bluetooth`**.
2. Tap **`Connect`** (or **`Settings` → `Make Discoverable`**) and pair with the phone from your e-reader's Bluetooth settings.
3. Tap **`Connect`** and pick your reader. Turn pages with your phone's **Volume Down / Up** keys or the touch pad. *(If a reading app prefers arrows or volume keys, change `Key Preset` in **Settings**.)*

### B. Wi-Fi Mode *(Wi-Fi-only readers · iPhone remote)*
1. On the **e-reader**, open `InkRemote` (`Reader` tab) and tap **`Start`**, then **`Home`** and open your book. *(On Android 7.0+ without root, enable Accessibility when prompted.)*
2. On your **Android phone**, switch to **`Remote` → `Wi-Fi`** and tap **`Find`** to auto-connect, or tap **`Code`** and enter the 4-digit code shown on the reader. On **iPhone**, scan the QR code with the camera to open the web remote.

### C. Windows PC Hotkey Remote *(Optional · Same Wi-Fi)*
A lightweight Windows system-tray companion app ([`pc-hotkey/`](pc-hotkey/README.md)) lets you turn pages on the reader using global PC hotkeys (`PageUp` / `PageDown`, customizable) without keeping a browser open.
1. Start Wi-Fi mode on your e-reader.
2. Run `inkremote-hotkey.exe`, click the tray icon, and enter the reader address (IP:port or URL) and PIN.

---

## Building from Source

Requires Python 3 + Android SDK CLI tools (`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`) for the full APK (no Gradle required):

```bash
python scripts/build.py
```

Outputs a v1+v2 signed APK (`dist/InkRemote.apk`) including the E-Ink reader Wi-Fi server.

For the **Google Play Store remote-only App Bundle** (`playstore/AndroidManifest.xml`, without Accessibility/foreground server permissions):

```bash
./gradlew bundleRelease
```

For the **Windows PC global-hotkey tray app** (`pc-hotkey/`), build with Rust:

```bash
cd pc-hotkey
cargo build --release
```

Outputs a standalone executable at `pc-hotkey/target/release/inkremote-hotkey.exe`.

---

## Companion Kit & Privacy Policy

- **Privacy Policy**: [PRIVACY_POLICY.md](PRIVACY_POLICY.md) (Zero data collection, local-only Bluetooth / Wi-Fi)
- **Legacy E-Ink Companion Kit**: Looking for lightweight standalone utilities (sleep clock, minimal Bluetooth manager, background app cleaner) and Android 4.4.2 E-Ink tuning guides? Check out [ridipaper-eink-kit](https://github.com/tnalss/ridipaper-eink-kit).

## License

[MIT License](LICENSE) — Unofficial personal open-source project, not affiliated with any hardware or bookstore vendor.
