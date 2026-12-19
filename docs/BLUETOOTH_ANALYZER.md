# Bluetooth Protocol Analyzer

Version introduced: 0.3.0

## What it captures

The in-app analyzer can:

- scan nearby BLE advertisements and record device name, address, RSSI, advertised service UUIDs and manufacturer-specific advertisement bytes;
- connect to a selected BLE peripheral from this app;
- enumerate GATT services and characteristics and their declared properties;
- issue GATT reads for characteristics declaring `READ`;
- subscribe to `NOTIFY` and `INDICATE` characteristics where the peripheral permits it;
- log connection state, discovered characteristics, read responses, notifications and CCCD descriptor writes;
- export the current in-memory event log to CSV through Android's document picker.

The analyzer does not capture all Bluetooth traffic on the phone. Android apps are sandboxed: this module observes only advertisements visible to its scanner and GATT operations performed by its own connection. It cannot transparently inspect Huawei Health's private connection, other apps' sockets, controller-level traffic, or decrypt protected traffic.

## Watch Fit investigation procedure

1. Keep the watch and phone under the owner's control and obtain consent for the diagnostic session.
2. Open the analyzer and scan. Select a candidate that can reasonably be identified as the Watch Fit; do not rely on the advertised name alone.
3. Attempt GATT exploration only if the watch accepts a separate connection. Huawei Health may already own a connection or the watch may not expose a general-purpose GATT profile.
4. Save the CSV and note the watch firmware and Huawei Health version separately.
5. Repeat while idle and during a workout, without attempting to bypass pairing, authentication, encryption or access controls.
6. Compare accessible observations with an activity export to identify which physiological fields can be supported.

A failed connection or empty GATT list is a valid result; it does not mean the watch has no Bluetooth traffic. The proprietary link may be inaccessible to third-party apps.

## HCI-level diagnostics

For lower-level diagnostics, Android's Developer Options may expose **Enable Bluetooth HCI snoop log**. Availability and exact menu wording depend on the Realme firmware. This is a system diagnostic facility, not an API that an ordinary app can silently read. The user should enable it manually, reproduce a test, then use Android's bug-report/export workflow if the OS provides the log. HCI captures may contain device identifiers and private data; redact before sharing. Encryption may still prevent payload interpretation.

## Permissions

Android 12+ requires runtime `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT`. Earlier Android versions require location permission for BLE scanning. The app requests only the permissions needed for its own scan/connection.

## Limitations

- Scan results are advertisements, not a complete packet capture.
- GATT values are captured only when this app can connect and has permission to read/subscribe.
- This version does not perform arbitrary characteristic writes.
- The CSV log is held in memory until exported; it is not a background system-wide recorder.
- No Watch Fit original firmware has yet been physically tested. UUIDs and data formats remain unverified.
