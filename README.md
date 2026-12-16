# RedDesk — consent-first Android client and signaling server

RedDesk is an original native Android app. This **1.0 prototype** implements onboarding, installation-scoped identity, configurable server registration, real status polling, authenticated connection requests, explicit approval/rejection, request expiry and revocation, saved IDs and local request history. It is **NOT** a usable remote-desktop or file-transfer client yet. No screen, input, audio or file data is captured or transmitted. Disabled functionality is labeled as such in the UI.

## Android

Build with Gradle 8.13 and Java 17: `gradle assembleDebug`. Install `app/build/outputs/apk/debug/app-debug.apk` on Android 7+ (API 24+). Unique application ID: `com.itzcyrus.reddesk`. Debug keystore is for testing only. To publish, provision a private release keystore and configure signing outside source control; do not publish using the included debug key. App backups are disabled to avoid restoring an identity credential onto another device. Cleartext traffic is enabled for LAN testing; production should disable it and require TLS.

## Server setup

Requires Node.js 20+. From `backend/`, run `npm install` then `npm start`. Set `PORT=8787` and `DATA_FILE=/secure/volume/devices.json` as needed. The server binds to all interfaces. Place it behind a TLS reverse proxy (HTTPS + WSS), restrict the origin/firewall and limit access to the data file. **Do not expose plain HTTP over the internet.** A single server process is assumed; the JSON file stores hashed credentials and device IDs while requests, presence and WebSocket connections live in memory. For production add a transactional database, multi-instance coordination, abuse protection at the reverse proxy, server monitoring and backups. No STUN/TURN is bundled because media is not implemented.

## Two-phone signaling test

Connect both phones to the same trusted Wi-Fi. Run the server on a reachable computer and allow port 8787 through its firewall. Complete the introduction on each phone. Under Settings, set the same `http://<computer-LAN-IP>:8787` URL. Wait until both devices say ONLINE. On phone B, enter the 9-digit ID displayed on phone A and tap Request connection. On A open the shield icon, then Approve or Reject. B's request status refreshes about every 4 seconds. Both parties can revoke/disconnect under Security. **Approval only enables signaling; it does not open a screen-sharing session.** When running in an emulator, use the host's reachable LAN IP or emulator-specific host address.

## API

The backend provides authenticated device registration/status, connection requests, recipient approval/rejection, participant disconnect, and authenticated WebSocket signaling that only relays messages after approval.

## Tested and limitations

Backend automated tests cover registration, ID assignment, authorization isolation, explicit approval, blocked pre-approval signaling, approved signal relay, and disconnect. No physical two-device test, real public server test, WebRTC/MediaProjection test, file-transfer test, audio test, background delivery test or Play Store review has been completed. Android status polling only works while the UI process remains active; there are no push notifications. Device credentials are stored with DataStore rather than hardware-backed encrypted storage; production hardening is required.

The prototype does **not** implement screen sharing, remote input, audio, or file transfer. None of these are represented as completed features.
