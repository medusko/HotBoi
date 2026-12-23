# Changelog

All notable changes to the **HotBoi** project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [v1.2.1] - 2026-12-22

### Android 15+ Edge-to-Edge Compliance & Inset Hardening
- **Backward-Compatible Edge-to-Edge Display**:
  - Migrated `MainActivity` to `enableEdgeToEdge()` (`SystemBarStyle.dark` and `SystemBarStyle.light` with transparent system bars) and migrated the full-screen Settings dialog to `WindowCompat.enableEdgeToEdge()` for consistent edge-to-edge rendering and icon contrast across Android 8.0 through Android 16+.
  - Removed deprecated Android 15 window and theme parameters (`android:statusBarColor`, `android:navigationBarColor`, `Window.setStatusBarColor`, `Window.setNavigationBarColor`, and `SOFT_INPUT_ADJUST_RESIZE`).
- **System Bar, Cutout, WebView, and IME Insets**:
  - Applied combined `systemBars()` and `displayCutout()` insets across the top bar, collapsible AdMob container, and `viewport-fit=cover` WebView dashboard, and replaced legacy dialog keyboard resizing with `WindowInsetsCompat.Type.ime()` inset handling.
  - Updated modal dialog sizing to `WindowManager.currentWindowMetrics` safe bounds and refreshed `androidx.activity`, `androidx.core`, `androidx.appcompat`, `com.google.android.material`, `play-services-ads`, and Kotlin dependencies.

---

## [v1.2.0] - 2026-12-21

### Dark OLED Mode & Repository Cleanup
- **Dark OLED Mode (Pure Black `#000000`)**:
  - Added a dedicated **Dark OLED Mode (Pure Black)** theme (`#000000` background and card surfaces, `#0D1016` elevated controls, `#384152` high-contrast slate borders) engineered for AMOLED and OLED panels across the native app chrome, Chart.js telemetry dashboard, About and Diagnostics dialogs, full-screen Settings, standalone Web collector dashboard, and the **4x2 Medusko Home Screen Thermal Widget**.
  - Upgraded the top-bar theme pill to a 3-way quick cycle (**Light -> Dark -> Dark OLED -> Light**) with a custom crescent-and-stars OLED icon (`ic_oled_mode`) and added **Dark OLED Mode (Pure Black)** under **Settings -> Appearance & Units**.
- **Repository & Release Housekeeping**:
  - Pruned stale pre-release branches locally and on GitHub so `main` remains the single canonical production branch.
  - Updated About dialog release notes and added unit tests covering theme resolution and 3-way theme cycling.

---

## [v1.1.1] - 2026-12-13

### ✨ Live Demo Mode & Closed Testing Improvements
- **Live Demo Mode (Simulated SFP+ Gateway)**:
  - Added `DemoTelemetryGenerator` with 24 pre-seeded realistic historical samples and live 5-second simulated SFP+ optical temperature, dual-core CPU temperature, optical Rx/Tx power (dBm), laser bias current (mA), and ping latency updates.
  - Added a 1-tap **Launch Live Demo Mode** card at the top of **Settings & Setup** and a **Live Demo Mode (Simulated SFP+ Gateway)** collection option so testers and users without an SFP+ gateway on hand can explore live charts, °C/°F switching, themes, and thermal alerts immediately.
  - Wired Demo Mode across the **4x2 Medusko Home Screen Thermal Widget** (`DEMO` emerald badge + 1-tap refresh), background `ThermalWorker`, and top-bar status pill.
- **Unit Tests**: Added unit test coverage for `DemoTelemetryGenerator` history seeding and live sample bounds.

---

## [v1.1.0] - 2026-12-11

### 🚀 Production Release (Out of Beta Testing)
HotBoi graduates from closed beta testing to its first stable production release (**v1.1.0**, Build 9), consolidating all RC3 architecture, UI, security, and widget upgrades:
- **Medusko Home Screen Thermal Widget**: Resizable `4x2` Day/Night widget with a spacious 2x2 KPI grid (Optic Temp, CPU 0 Temp, Rx Power dBm, Ping Latency), emerald green live link/PLOAM status pill, 1-tap refresh with inline spinner, and 1-tap pinning from Settings.
- **Flexible Background Polling (`1m` to Custom)**: Configurable `1m`, `5m`, `10m`, `15m`, `30m`, and custom minute intervals with high-priority thermal trip alerts.
- **Pooled SSH Engine & Pure POSIX `/bin/sh` Probe**: ~150 ms zero-Python telemetry polling compatible with UniFi, MikroTik, OpenWrt, BusyBox, EdgeOS, and Linux gateways.
- **Security & Performance Hardening**: Fail-closed AES-256-GCM Hardware Keystore encryption, strict `0600` TOFU SSH host-key verification with Reset Host Keys control, WAN HTTPS enforcement, O(1) append-only JSONL history, and R8 full-mode optimization (~4.6 MB APK).
- **Production Release Polish**: Replaced beta/RC3 badges in the About dialog with dynamic version headers, updated GitHub release automation for stable production tags, and finalized Play Store release bundle packaging.

---

## [v1.0.2-RC3] - 2026-11-28

### 🌟 Release Candidate 3 Highlights
- **Android Home Screen Thermal Widget**:
  - Added a resizable `4x2` Medusko-themed home screen widget (`HotBoiWidgetProvider`) arranged in a spacious **2×2 KPI grid** with large, auto-scaling hero measurements (`44.3°C`, `58.0°C`, `-22.1 dBm`, `7.4 ms`), an emerald green live link/PLOAM status pill (`O5.1`, `CONNECTED`, `HOT!`, `CACHED`), and **1-tap live refresh** with an inline progress spinner.
  - Added **1-tap "Pin Home Screen Thermal Widget"** button in **Settings → Appearance & Units** via `AppWidgetManager.requestPinAppWidget`, plus automatic widget synchronization across °C/°F toggles, Light/Dark theme changes, foreground refreshes, and background `ThermalWorker` runs.
- **Flexible Background Polling (`1m` to Custom)**:
  - Updated **Settings → Background Interval** with `1 minute`, `5 minutes`, `10 minutes`, `15 minutes (Recommended)`, `30 minutes`, and `Custom...` (with a dedicated custom minutes input field), backed by self-chaining `OneTimeWorkRequest` scheduling for sub-15-minute intervals.
- **Unified Medusko Design System & Chart Refinements**:
  - Aligned Light Mode (Warm Cream / Linen `#F6F1E8` & `#FFFDF9`) and Dark Mode (Dark Obsidian `#101216` & `#191C23`) with **Medusko Cobalt Blue (`#2E6BD9`)**, **Sky Blue (`#60A5FA`)**, **Warm Gold (`#FBBF24` / `#B45309`)**, **Violet**, and **Lagatron Orange (`#FF9100`)**, while preserving **Emerald Green** strictly for active `State O5.1 (Connected)` link indicators.
  - Disabled accidental Chart.js legend click dataset toggling so chart legend labels (`CPU Core 0`, `Trip Limit`, etc.) never show strikethrough lines in Light or Dark mode.
- **Pooled SSH Engine & Pure POSIX `/bin/sh` Probe**:
  - Replaced remote `python3` scripts with an injection-sanitized POSIX `/bin/sh` + `awk` probe (`ping -c 1 -W 1` overlapped with `ethtool -m`), cutting probe latency to ~150 ms and supporting `python3`-less switches and OpenWrt/BusyBox gateways.
  - Added authenticated `JSch` session pooling for foreground polling with automatic cleanup on `Activity.onStop()`.
- **Security Hardening**:
  - Added `network_security_config.xml` and `CollectorHttpClient` host validation enforcing HTTPS on all public/WAN endpoints while restricting cleartext HTTP strictly to private RFC1918/loopback/Tailscale/mDNS LAN collectors.
  - Hardened `CryptoHelper` to fail closed (never falling back to plaintext storage on Keystore errors) and zeroed temporary key/password `ByteArray` buffers in `finally` blocks.
  - Enforced strict `0600` TOFU `ssh_known_hosts` verification with live fingerprint inspection and a **Reset Host Keys** button in Settings, and gated `192.168.1.2/24` PON-stick IP assignment behind an explicit opt-in toggle (`cbPonStickAutoIp` / `--pon-stick-subnet`).
  - Hardened companion servers (`hotboi_collector.py`, `hotboi_server.py`) to bind to `127.0.0.1` by default, reject cross-origin browser `POST` mutations, and verify optional `X-HotBoi-Token` (`HOTBOI_API_TOKEN`) headers using `hmac.compare_digest`.
- **R8 Full-Mode, JSONL Storage & WebView Runtime Optimization**:
  - Enabled R8 full mode, added Baseline Profile rules (`baseline-prof.txt`), and stripped unused BouncyCastle Post-Quantum lookup tables, shrinking the release APK to **4.6 MB** (`-25%` compressed / `-2.26 MB` uncompressed).
  - Migrated local sample persistence to O(1) append-only `.jsonl` files and upgraded the dashboard to `WebViewAssetLoader` + `WebMessageCompat` single-sample incremental deltas (~300 bytes per poll).

---

## [v1.0.0-RC2] - 2026-11-10

### 🌟 Release Candidate 2 Highlights
- **AdMob SDK & Google Ads Integration**:
  - Integrated official Google Mobile Ads SDK with test banner support.
  - Declared `AD_ID` permission and configured official AdMob application ID.
- **Android 15 / API 36 Target**:
  - Upgraded compileSdk and targetSdk to 36.
  - Added fail-fast release signing verification.
- **Penguin Mascot & Clean Production Icons**:
  - Redesigned Linux server mascot vector art with distinct penguin features (beak, flippers, belly).
  - Removed temporary RC2 branding badges from launcher drawables.
- **Security & Privacy Hardening**:
  - Removed default private key and scrubbed private key material from repository history.

---

### 🌟 Release Candidate 1.1 Highlights
- **Dual-Distribution & Play Store Compliance Foundation**:
  - Integrated compile-time `BuildConfig` flags (`SHOW_ADS`) supporting dual distribution flavors (Ad-supported Google Play vs. free & open-source GitHub builds).
- **Resource & Support Quick Links**:
  - Enhanced About HotBoi dialog with dedicated **Sponsor / Support ☕ ↗** link pointing directly to GitHub Sponsors alongside Changelog, Releases, and Source Code.
- **Build & Automation Modernization**:
  - Incremented version to **v1.0.0-RC1.1 (Build 3)**.
  - Added automated `/mass-update` pipeline (`scripts/mass_update.sh`) with wireless ADB deployment.

---

## [v1.0.0-RC1] - 2026-11-04

### 🌟 Release Candidate 1 Highlights
- **Information & Diagnostic Screens (Lagatron & Keyboardy Parity)**:
  - Added dedicated custom **About HotBoi Dialog** (`showAboutHotBoiDialog`) matching Medusko app design standards.
  - **Hero Identity Card** with launcher icon badge, dynamic version tag (`v1.0.0-RC1`), build number (`Build 2`), and target environment (`Built for Android 15 / Pixel`).
  - **Interactive Resource Quick Links**: *Full Changelog ↗*, *All Releases ↗*, and *Source Code ↗* launching GitHub.
- **Top App Bar Modernization & Quick Theming**:
  - Replaced legacy Android framework drawables with crisp custom Vector Drawables (`ic_info`, `ic_settings`, `ic_refresh`, `ic_light_mode`, `ic_dark_mode`, `ic_warning`).
  - Added **1-Tap Quick Light / Dark Theme Toggle** directly in the top app bar.
- **Haptic Tactile Feedback**:
  - Added subtle tactile vibrations (`KEYBOARD_TAP`) on pull-to-refresh, manual refresh, °C / °F unit toggle, theme switch, and dialog button interactions.
- **Performance, Battery & Radio Optimization**:
  - **Screen-Off Radio Power Awareness**: `autoRefreshRunnable` checks `PowerManager.isInteractive` and suspends network polling when device screen is turned off.
  - **R8 Minification & Resource Shrinking**: Enabled code shrinking and resource optimization on release builds (`isMinifyEnabled = true`, `isShrinkResources = true`).

---

## [v1.0.0-beta] - 2026-11-02

### Added
- Initial beta release of HotBoi.
- Standalone on-device SFP+ optical telemetry monitor.
- Direct SSH engine via JSch with BouncyCastle Ed25519 private key authentication.
- Real-time laser optics temperature, CPU Core 0/1 temps, optical Rx/Tx power, laser bias current, and gateway ping latency.
- Automated background WorkManager polling with high-priority thermal trip push notifications.
- Multi-mode server fallback (macOS, Windows, Linux), one-tap °C / °F conversion, and System / Light / Dark theme modes.
