# DS4 LED Studio (PS4 LED Controller)

Modern Android root studio app for controlling the RGB lightbar of a **DualShock 4** controller via the Linux sysfs LED interface.

## Highlights & Features

- **OLED Gaming Console UI** — Deep obsidian theme with dynamic lightbar glow & 4 focused tabs (`Studio`, `Presets`, `Effects`, `System`).
- **Interactive DualShock 4 Preview** — Live animated back-silhouette showing real-time lightbar glow and reflection.
- **3 Color Picking Modes**:
  - **HSV Pad** — Fixed hue-to-touch mapping, density-independent (`dp`) scaling, rounded corners, and glowing reticle.
  - **Color Wheel** — Smooth radial HSV wheel.
  - **RGB & HEX** — Precision gradient sliders, direct RGB numeric inputs, and `#HEX` input with tap-to-copy.
- **True Brightness Control** — Smooth `1%–100%` HSV brightness slider with fine `-5 / +5` steppers and live hardware output (`HW r,g,b`) readout.
- **18 Curated Presets + Custom Profiles**:
  - Categories: PlayStation Classics, Neon & Cyberpunk, Calm & Ambient.
  - Save, rename, delete custom profiles & **Export/Import JSON** via clipboard.
  - Recent Colors strip + live **Color Harmonies** (Complementary, Analogous, Triadic, Shades).
- **9 Dynamic Lighting Effects** (powered by foreground service with a lightweight persistent `su` pipe):
  - Static, Breathing, Rainbow, Siren (Police), Ember Fire, Ocean Wave, Cyberpunk, Strobe, and Battery Sync.
  - Adjustable speed (`0.2x–3.0x`) and max brightness.
- **Smart Automation & Power**:
  - Auto-apply on reconnect & after boot (`BootReceiver`).
  - Live drag sync (throttled), reconnect confirmation flash, auto-dim on low battery (`≤ 20%`), and low-battery red warning pulse (`≤ 15%`).
  - Notification quick actions (**Apply**, **Dim**, **Stop**).
- **Controller Diagnostics**:
  - Supports Bluetooth (`0005:054C:*`) and USB (`0003:054C:*`) DS4 LED paths + multi-controller selector.
  - Battery telemetry (`sony_cont*` and `ps-controller-battery-*` fallback).
  - Test Flash, live sysfs value reader, and command log.
- **Hardware Brightness Scale Toggle**:
  - **Standard (1–128)** — Default, matches the original app formula `(value * 128) / 255` (now unified across both `MainActivity` and `LedMonitorService`!).
  - **Full Range (1–255)** — Optional full sysfs range.
- **Bilingual**: Instant in-app switch between **العربية (RTL)**, **English (LTR)**, and **System**.
- **R8 Shrunk Release Build**: `isMinifyEnabled`, `isShrinkResources`, full-mode R8, and locale filtering (`en`, `ar`).

## Required

- Root access via `su` (KernelSU / Magisk / etc.).
- DualShock 4 exposing LED entries under `/sys/class/leds/0005:054C:*` (or `0003:054C:*` via USB).

## Build with GitHub Actions

Push to `main` (or trigger **Actions → Build Release APK** manually), then download the `DS4-LED-Studio-release` artifact (`app-release.apk`).

Optional repository secrets for custom release signing:
- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

If not set, the workflow signs the R8-shrunk release APK with the debug key so it remains directly installable.
