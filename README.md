<p align="center"><img src="assets/banner.svg" alt="VTLoutput_HQ - made for Pixel 8 Pro, Android 17 (CP4A.261105.040.A1)" width="100%"></p>

# VTLoutput USB HQ Audio Module

> **Built for Pixel 8 Pro - Android 17 (build CP4A.261105.040.A1).** Other devices/ROMs are untested.

High-quality USB-C audio on rooted Android: a Magisk module, a companion app (**VTLoutput_HQ**) and a Termux toolkit.

## Contents
- `module/` - Magisk module `vtlo_usb_audio_hq` (v2.0): one "apply all" script - best Android resampler (stopband 194 dB, half-length 520, quality 7), audioserver restart, ALSA analog gain forced to maximum on the USB DAC, output-impedance report, and persistence (boot + re-plug watcher). Properties only; nothing in /system is modified. Includes `vtlo-alsactl`.
- `app/` - VTLoutput_HQ Android app (v2.0, pure Java): a single **Apply all** switch with a detailed report. No service, no notification. The module zip is bundled in `app/app/src/main/assets/module.zip`.
- `installer/` - overlay files used to build the all-in-one Magisk zip (module + app); the ready zip is in `releases/`.
- `tools/` - `vtlo-alsactl`: tiny static aarch64 ALSA mixer tool (C source + binary).
- `termux-usbaudio.sh` - Termux all-in-one playback script.
- `releases/` - `VTLO_USB_Audio_HQ_Installer_v2.0.zip` (flash in Magisk: module + app), `VTLoutput_HQ_v2.0.apk`, `vtlo_usb_audio_hq_v2.0.zip`.

Notes: the headphone impedance cannot be read over USB-C, so the report gives results for common loads from the DAC's source impedance. Analog gain at maximum is loud: lower the Android volume before wearing headphones.

## Build the app
```
cd app
echo "sdk.dir=/path/to/Android/sdk" > local.properties
gradle assembleRelease      # JDK 17+, AGP 8.7
gradle testDebugUnitTest    # Robolectric tests
```
Without a `keystore.properties` (storeFile, storePassword, keyAlias, keyPassword) the release build is signed with the debug key.

## Limits
- Output impedance is not readable from Android: the app identifies the USB DAC and uses a small list of measured dongles (Apple A2155) or a typical 1 ohm assumption.
- Hardware gain only works for DACs that expose a USB volume control to the kernel; untested on real hardware.
- Affects Android's system resampler only; not bit-perfect, cannot force the DAC sample rate.
- Android cannot read or change a USB DAC's output impedance: the impedance card is a calculator fed with spec-sheet values.
- Verified with unit tests only; the spectrum view depends on ROM support.
