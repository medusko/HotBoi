# HotBoi

**HotBoi** is an ultra-lightweight, standalone native Android telemetry monitor, home screen widget, and thermal watchdog for network gateways, switches, and **SFP+ / SFP28 optical transceivers** (UniFi Cloud Gateway, MikroTik, OpenWrt, EdgeOS, Debian/Linux routers, and XGS-PON sticks), built with the Medusko Dark OLED, Dark Obsidian, and Warm Linen design system shared by [Keyboardy](https://github.com/medusko/Keyboardy), [Lagatron](https://github.com/medusko/Lagatron), [Hallstat](https://github.com/medusko/Hallstat), and [Rivla](https://github.com/medusko/Rivla).

![HotBoi Feature Graphic](store_assets/feature_graphic_1024x500.png)

## Screenshots

<table>
  <tr>
    <td align="center">
      <img src="store_assets/screenshots/Screenshot_20261104-231437.png" width="220" alt="SFP+ Telemetry Dashboard" /><br />
      <sub><b>SFP+ Telemetry Dashboard</b></sub>
    </td>
    <td align="center">
      <img src="store_assets/screenshots/Screenshot_20261104-231509.png" width="220" alt="Thermal & Latency History Charts" /><br />
      <sub><b>Thermal & Latency History</b></sub>
    </td>
    <td align="center">
      <img src="store_assets/screenshots/Screenshot_20261104-231530.png" width="220" alt="Settings & Setup" /><br />
      <sub><b>Settings & Setup</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="store_assets/screenshots/Screenshot_20261104-231444.png" width="220" alt="System Diagnostics & Telemetry Log" /><br />
      <sub><b>System Diagnostics Log</b></sub>
    </td>
    <td align="center">
      <img src="store_assets/screenshots/Screenshot_20261104-231544.png" width="220" alt="Thermal Alert Push Notification" /><br />
      <sub><b>Thermal Trip Notification</b></sub>
    </td>
    <td></td>
  </tr>
</table>

## Live Links

- **Releases (v1.2.0):** [github.com/medusko/HotBoi/releases/tag/v1.2.0](https://github.com/medusko/HotBoi/releases/tag/v1.2.0)
- **Changelog:** [CHANGELOG.md](CHANGELOG.md)
- **Privacy Policy:** [medusko.github.io/privacy/#hotboi](https://medusko.github.io/privacy/#hotboi)
- **Google Play Closed Testing (Web Opt-In):** [play.google.com/apps/testing/com.medusko.hotboi](https://play.google.com/apps/testing/com.medusko.hotboi)
- **Google Play Store (Android):** [play.google.com/store/apps/details?id=com.medusko.hotboi](https://play.google.com/store/apps/details?id=com.medusko.hotboi)
- **Tester Group (Join First):** [groups.google.com/g/medusko-app-testers](https://groups.google.com/g/medusko-app-testers)

### Closed Testing Instructions

1. Join the **Medusko App Testers** Google Group above using your Google account.
2. Open the Web Opt-In link and select **Become a tester**.
3. Download **HotBoi** from the Android Play Store link and keep it installed for 14 days.
4. No SFP+ router on hand? Tap **Try Live Demo** in Setup to explore simulated optical and CPU telemetry, charts, and the Home Screen widget.

## Features (v1.2.0)

1. **Pooled On-Device SSH Telemetry Engine (`Zero Python Dependency`):**
   - Connects directly from your Android phone over SSH (`Ed25519`, `RSA`, or password) via `JSch` + `BouncyCastle` with strict `0600` TOFU `ssh_known_hosts` fingerprint pinning.
   - Runs a pure POSIX `/bin/sh` + `awk` probe (`ethtool -m`, `/sys/class/thermal`, concurrent ICMP `ping`), collecting laser optics temperature, dual-core CPU temperatures, Rx/Tx optical power (dBm), laser bias current (mA), and latency in ~150 ms.
   - Live **Gateway Port Scanner** discovers optical DOM interfaces (`eth6`, `eth7`, `sfp1`, etc.) automatically with isolated per-port JSONL history.
2. **Medusko Home Screen Thermal Widget & Dark OLED Mode:**
   - Resizable `4x2` Android Home Screen widget displaying **Optic Temp**, **CPU 0 Temp**, **Rx Power (dBm)**, **Ping Latency**, active link/PLOAM state pill, and **1-tap live refresh** with an inline spinner.
   - Pin directly in 1 tap from **Settings -> Appearance & Units -> Pin Home Screen Thermal Widget**.
   - **True Black Dark OLED Mode (`#000000`)** alongside Dark Obsidian (`#101216`), Warm Linen (`#F6F1E8`), and System Default, switchable from Settings or the 1-tap top-bar theme pill across the app, charts, widget, and Web collector dashboard.
3. **Live Demo Mode:**
   - Pre-seeded historical samples and 5-second simulated optical, CPU, and ping telemetry across the main dashboard, charts, background worker, and Home Screen widget.
4. **Automated Background Watchdog & Thermal Trip Push Alerts:**
   - Periodic Android **`WorkManager`** polling (`1m` to custom intervals) with network constraints and high-priority push notifications whenever optical or CPU temperature crosses your configured threshold (default `79°C` / `174.2°F`).
5. **Security & Battery Efficiency by Default:**
   - **AES-256-GCM Hardware Keystore:** Fail-closed credential encryption for SSH passwords, private keys, and server API tokens.
   - **WAN HTTPS Enforcement:** Blocks cleartext HTTP to public hosts while supporting authenticated (`X-HotBoi-Token`) RFC1918/loopback/Tailscale LAN collector servers (`macOS`, `Windows`, `Linux`).
   - **Append-Only JSONL + `WebViewAssetLoader`:** O(1) single-line disk writes and ~300-byte `WebMessageCompat` chart deltas with automatic screen-off and background timer suspension.

## Build & Run

- **Compile / Target SDK:** `36`
- **Min SDK:** `26` (Android 8.0)

```bash
./gradlew testDebugUnitTest assembleRelease
```

- **Release APK:** `app/build/outputs/apk/release/app-release.apk` (~4.6 MB R8 full-mode minified)

## Contact

- **Website:** [medusko.com](https://medusko.com)
- **Support:** [support@medusko.com](mailto:support@medusko.com)
- **Privacy:** [privacy@medusko.com](mailto:privacy@medusko.com)
- **Social:** [@meduskodev](https://twitter.com/meduskodev)
