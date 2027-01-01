# MotoTrack 2.0.0

Android app for GPS trip recording, Gojek-order notification-assisted tracking, fuel logging, daily work summary, and local journey replay.

## Defaults
- Honda Supra X 125 FI (2018)
- Pertalite, default price Rp10,000/L (editable)
- Local-only storage; no account/server required

## Included in 2.0.0
- Smart Theme: Automatic (Light 06:00–17:59, Dark 18:00–05:59), Light, Dark.
- Foreground GPS recording, speed, trip distance, duration, odometer, pause/resume/finish.
- Separate manual Start Trip and Start Order controls.
- Notification Listener integration: when Android notification access is enabled, MotoTrack checks notifications from package names containing `gojek` against configurable accepted-order and completed-order keywords.
- Route point persistence and local animated route replay for saved trips/orders; replay is a schematic GPS trace, not a street-map/3D map.
- Daily result: distance from saved order/trip sessions, duration, detected/manual order count, manually entered income and consumed fuel, estimated fuel cost, net after fuel, and km/L. Non-order kilometers are included only when a separate manual trip is recorded; the app does not continuously track the full 12-hour workday between orders.
- Fuel purchase log (liters and amount) stored separately from fuel consumed.
- CSV sharing of trip history.

## Important limitations — real-device verification required
- Gojek does not provide MotoTrack with a public order-state API. Notification formats vary by app version, driver app package, language, and status. Automatic start/finish is therefore keyword-based and cannot be guaranteed. Manual Start Order/Finish remains the fallback. Adjust keywords in `mototrack_data` SharedPreferences keys `order_accept_keywords` and `order_finish_keywords` if required (comma-separated).
- Android notification access must be explicitly enabled by the user in system settings. Notification access is sensitive; MotoTrack only checks Gojek-package notification title/text locally and does not upload it.
- Android location permission and notification permission must be granted. Battery optimization and device-vendor background restrictions may still interrupt GPS.
- Route replay is a local schematic polyline with a moving marker. It does not use Google Maps tiles, live road matching, satellite imagery, or a 3D vehicle model. Those require a map provider/SDK and likely an API key/network.
- Daily consumed liters are entered manually. Fuel purchases are logged separately and are not automatically assumed to be consumed. Use full-to-full measurements for reliable km/L.
- Weekly/monthly distance totals are available, but weekly/monthly km/L is not calculated because matching consumed-liter totals for those periods are not yet tracked.
- Data is stored locally in SharedPreferences/JSON. No cloud backup, Room database, or cross-device sync.
- A stable debug keystore is included so future APKs built from this repository can update this 2.0.0 installation. It is a development signing key only and must never be used for a Play Store/release build. Earlier APKs signed with a different debug key may require a one-time uninstall before installing this build; uninstalling erases local app data.
- Existing active GPS recording may be interrupted by OS process kill/reboot; test on the actual phone before relying on it for accounting.

## Build
Push the repository to GitHub `main`, then open Actions → Build MotoTrack APK. Download the `MotoTrack-debug-apk` artifact. The workflow uses Gradle 8.9 and JDK 17.

## Test checklist
1. Install APK and grant precise location and notification permission.
2. Open Android Settings → Special app access → Notification access → enable MotoTrack.
3. Start a manual trip, drive a short known route, finish, and confirm distance/history/replay.
4. Verify screen-off tracking and battery restrictions on the target device.
5. Observe actual Gojek driver notifications. Confirm the accepted/completed phrases before relying on automatic order detection. If they differ, update the keyword preferences or use manual controls.
6. Verify fuel consumed using a full-to-full measurement and compare the reported km/L.
7. Confirm automatic theme changes at 18:00 and 06:00.
