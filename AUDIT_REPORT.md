# AmbuGo system audit

## Current status

**Dec 18, 2026** · New-phone handoff build passed 15 unit tests and Android 15 first-use testing against local Firebase with permissions and both switches off initially. Confirmed location and nearby access prompts, Bluetooth enable prompt, location settings and scan startup. Lint reported 0 errors and 173 warnings. Firmware compiled with ESP32 3.3.12. Wi-Fi and Firebase configuration now live in ignored secrets.h. No board upload or new network test. New APK prepared separately. The earlier physical tests below predate the permission update.

## Earlier physical verification

**Dec 18, 2026** · Installed and hash-verified the TECNO APK. Tracking requests priority on the first fresh matching beacon once the controller is ready. This supersedes the signal rise requirement. Three stationary phone and ESP32 runs passed. Board logs recorded yellow in 0.73–2.01 s and green in 3.40–4.77 s from the start command. All returned to red after stopping. Fifteen unit tests and local replay passed. Even distant beacons can trigger. No vehicle-speed testing. Board identity and operator approval remain open.

Received 28 readings from -76 to -72 dBm, average -73.86 dBm. Timing includes ADB tap dispatch. ESP32 serial output verified software transitions. No optical measurement. Lint had 0 errors and 173 warnings.

## Superseded approach logic

**Dec 17, 2026** · Earlier proximity request installed and SHA-256 verified on TECNO. Driver screen reopened. Four of five fresh readings including the latest must rise at least 5 dB. Same synthetic approach triggered at 1.2 s instead of 3.2 s. Eleven unit tests and emulator replay passed. Yellow minimum remains 2.5 s. Real approach timing and false triggers need a walk check. Firebase rules deployed earlier. Board identity and operator approval remain open.

User observed late yellow. Changed Android detection only to preserve controller timing. At 200 ms sample spacing the same ramp triggered 2 s earlier. Short bursts, gaps, 1,000 bounded-noise traces, departure, lost beacon and stale controller covered. These times exclude Firebase and hardware latency. Bluetooth cannot determine vehicle speed or arrival time.

## Earlier backend rollout

**Dec 17, 2026** · Deployed Realtime Database rules to the team project and verified live rules match database.rules.json. Local emulator checks passed. Live anonymous GPS reads and command writes denied. Both accounts verified for login, own role, device read and conditional OFF writes. Command remained OFF. The installed ESP32 still needs public ON/OFF reads and constrained unauthenticated telemetry writes. Any signed-in account can access the device. Trusted operator approval and device identity remain open. Latest APK installed on TECNO. Board offline at last check, post-rollout walk and visual LED verification pending.

The previous rules are backed up in tmp/rules-20261217/before.json. The emulator passed 45 requests including board reports, GPS cleanup and invalid command rejection. An initial live probe with a mismatched ETag returned 412 before authorization. Using the current ETag confirmed denial for anonymous writes and acceptance for both signed-in accounts without changing OFF. No other Firebase services were deployed.

## Before rollout

**Dec 17, 2026** · Firebase access confirmed after earlier 403. CLI listed Eldroid, read live Realtime Database rules and passed the instance update permission check. Device record allows public reads and writes. No deployment. Review board compatibility and restrict public access before rollout. Latest APK installed and hash-verified on TECNO, test logins verified. Physical walk and LED inspection remain open.

## Earlier installation check

**Dec 17, 2026** · Installed the latest Dec 15 debug APK on the TECNO LE6h, matched its SHA-256 and opened Sign In. Wi-Fi reconnected. Both test logins and roles verified against live Firebase from the PC. Controller last seen about 55 hours earlier. No fresh physical run or firmware upload. The sole CLI account received 403 listing database instances. No backend deployment. Next, power the board for a walk test and obtain authorized Firebase project access to review rules. The private guide still uses earlier labels.

## Earlier results

2026-12-15 updated system wording to Proximity Tracking, Timed Approach and Signal Control. Dashboard role labels replace example-domain addresses. Preset distances are hidden during timed sequences. Live GPS and Bluetooth logic, accounts and database keys unchanged. Updated serial wording. Nine unit tests, four Android emulator tests, Android build/lint and ESP32 build passed. Phone and board disconnected, so these builds are not installed. User requested system wording only. Original guide text and logins restored, so it still uses the old labels.

2026-12-15 created two reusable demo accounts with approval. Verified Firebase sign-in and Driver/Enforcer role reads. Private three-page setup, walk and controls guide in output/pdf/AmbuGo_Test_Guide.pdf, excluded locally from Git. Logins are in the PDF only. Keep it private.

### Controller and reset fixes, 2026-12-15

**The original timed approach, manual controls, enforcer override and room replay passed with the updated physical ESP32.** The debug APK is installed on the TECNO. I turned on its Wi-Fi and verified that it reconnected. Final command OFF, COM4 reported red, temporary live test accounts removed, phone at sign-in. No production Firebase configuration changed.

The board now keeps one TLS connection open across reads and writes, drains every response, skips redundant status writes, polls at 250 ms when possible and checks ON again after at least 2.5 seconds of yellow. A failed read still forces red and requires a clear. The Android demo now checks actual green output before crossing and waits for red, green output off and a newer heartbeat after clearing priority. This fixes the partial reset report observed after the speed improvement.

| Ten physical cycles from TECNO command to matching Firebase feedback | Mean | Range |
|---|---|---|
| Yellow | 351 ms | 235–476 ms |
| Green, including yellow | 3,063 ms | 2,905–3,255 ms |
| Red after OFF | 453 ms | 396–704 ms |

All ten cycles and cancel during yellow passed. Six intermittent command-read errors were logged outside this timing sample. The board recovered and reported red. Network delays and disconnections can still interrupt a run. Timing is measured from command submission, after proximity detection. These are dashboard and serial results, not optical measurements.

- Real TECNO GPS publication and cleanup passed with isolated Firebase over USB. A combined screen test used the real beacon for calibration and real phone location, injected stronger readings and verified room mode suppresses the unrelated distance and clears both location and priority on exit. I dismissed the test runner's empty activity with Back. Its teardown now calls finish directly. That harness-only adjustment was compiled but not rerun on the phone.
- Nine unit tests passed, including 1,000 noisy traces and partial reset reports. Android 15 emulator passed isolated account/manual/mock GPS and timed recovery tests. Build and lint passed with 174 warnings and no lint errors.
- After a cached sign-in blocked the TECNO live suite, Android 15 emulator ran the final live suite against COM4 with standard timeouts, including account cleanup. The separate live room replay passed with simulated signal strength. Manual walking, actual light visibility and room-specific tuning remain unverified.
- ESP32 3.3.12 Minimal SPIFFS compiled and flashed on COM4, four hashes verified. Local evidence in tmp/fast-*. Full timings in milliseconds, yellow/green/red in order:
  235/3097/510, 382/3054/410, 362/3025/396, 343/3010/397, 308/3255/432, 476/3150/409, 238/2905/425, 406/3058/426, 384/3046/421, 375/3028/704.

## Earlier results before fixes


### Room hard tests, 2026-12-15

**The physical board completed priority cycles, but timing was unreliable.** No app behavior, firmware or production timeout changed during this test pass.

| Check | Result |
|---|---|
| Unit and build | Eight tests passed including 1,000 seeded runs of 85 readings with bounded noise and brief spikes. Android test APK built. Lint had zero errors and 174 warnings. |
| Isolated Android 15 | Account creation, login, change and reset, missing profile, manual commands, injected GPS publishing and clearing, timed simulation, cancellation, timeout, reset retry, enforcer GPS and offline state passed. |
| Room replay | Injected readings at the Android scan callback. Local Firebase tests passed on the emulator and TECNO over USB. Weak calibration, brief spike rejection, approach, departure, beacon loss and stale board checks passed. GPS service launch was intercepted during replay. |
| Real TECNO | Actual Bluetooth reception passed. Real location failed to reach isolated Firebase within 75 s. Location was enabled. Phone had no active internet connection and live signup failed. |
| Live Firebase and ESP32 | From the emulator, standard timed approach failed reset confirmation. First live room replay rejected an unavailable board. After a fresh heartbeat, replay passed. From confirmed ON to yellow took about 3.1 s, green 10.3 s. Red was confirmed about 19.4 s after green including the departure hold. COM4 confirmed yellow, green and red. |
| Separate live manual diagnostics | With an extended 45 s test wait, manual green took 25.5 s, red 9.8 s. Enforcer green took 7.1 s, clear 3.9 s. Account flows, password change, cleared alert, sign-out and temporary account cleanup passed. |
| Final state | Verified live OFF and controller serial RED. USB forwards removed. Physical LED visibility and a real walking trial remain unverified. |

COM4 recorded intermittent GET and PUT failures and a read timeout. The firmware opens a fresh TLS connection per request and sends four sequential writes per signal change. The 2.5-second yellow interval is a minimum. Investigate network quality and blocking requests before relying on short demo timings. Logs are local under tmp/hard-*. See README for replay modes.

### Earlier setup


2026-12-15 — Bluetooth room mode added. Installed the debug APK on the TECNO LE6h. Seven unit tests passed, lint had 0 errors and 174 warnings. ESP32 firmware compiled with Minimal SPIFFS (87% flash, 19% RAM). Both devices connected using two cables. Uploaded firmware on COM4 after manual BOOT + EN. Four flash hashes verified. Serial confirmed the beacon, Wi-Fi and red startup. Added and passed RoomBeaconTest on the TECNO (12 advertisements in about 3 seconds, no sign-in or commands). A physical walk and threshold tuning remain unverified. Earlier hardware results below predate Bluetooth.

## Previous checks

On 2026-12-15, AmbuGo compiled successfully after reinstalling Arduino IDE 2.3.11 and ESP32 board support 3.3.12. The ESP32 Dev Module build used 78% of program storage and 14% of memory. This check did not include a board upload.

The debug Android APK and tabletop ESP32 firmware build successfully. The app has been tested on an Android 15 emulator and a TECNO LE6h running Android 11. The physical ESP32 completed local and live Firebase priority cycles. The updated database rules have only been applied locally. Visual inspection of the LEDs and live password-reset email delivery remain outside verification.

## What AmbuGo does

AmbuGo demonstrates giving an ambulance priority at one model intersection. The driver can request priority and share GPS location, or run a timed virtual approach without GPS. A traffic enforcer can see the request, distance, signal color, and board status and request a manual override. Firebase Authentication signs users in, while Firebase Realtime Database shares the request and device reports. The ESP32 reads the request and changes the tabletop LEDs from red through yellow to green. The approach demo waits for feedback from the board and asks it to return to red after crossing or cancellation.

## Fixed

- Returning users now open the dashboard for their saved role. A missing or invalid profile produces a sign-in error. Successful registration returns the user to sign-in with no active session, and the password screens preserve entered whitespace.
- Manual driver priority waits for precise location permission. Stopping the request clears published coordinates and distance. Android no longer automatically restarts the location service after killing it.
- The GPS broadcast uses AndroidX receiver registration across supported Android versions.
- LED Control now updates the command and emergency flag together. Turning the board off after an enforcer override clears the dashboard's emergency state.
- The enforcer screen now applies Android's system-bar padding from the original layout values. Repeated system-bar updates no longer add extra padding.
- The Realtime Database rules require sign-in to read the shared device record or change the command and vehicle data. The board can still read the command and report its four device status fields. The unused Firestore rules now deny client access by default.
- The ESP32 resets the local LEDs to red when it detects a connection or command-read failure. At startup and after such a failure, it waits to observe a cleared command before accepting another priority request.

## Verification

- Gradle built the debug app and test APK, passed all four local unit tests, and reported zero lint errors and 170 warnings. Most lint warnings concern hard-coded UI text and dependency versions.
- Four tests passed on an Android 15 emulator. They covered the app package, registration, rejected and successful sign-in, password change and reset, manual LED commands and feedback, simulated GPS reporting and cleanup, saved enforcer routing, crossing, cancellation, timeout and retry, the enforcer override, and the offline fallback.
- The local Realtime Database emulator rejected unauthenticated device-record reads and command and GPS writes. It accepted unauthenticated command reads and valid board status and server-timestamp writes.
- Arduino CLI compiled for the generic ESP32 Dev Module with ESP32 core 3.3.12. The build uses 78% of program storage and 14% of dynamic memory.

## Physical bench test on 2026-12-09

- The connected ESP32-D0WD-V3 on COM4 required manual download mode. The flash tool verified the written data.
- Board telemetry over Wi-Fi confirmed the online heartbeat, red on an already-active request at boot, three priority cycles, and red after clearing priority. The observed yellow intervals were 2.47 to 2.57 seconds. A deliberately failed command read cleared green, rejected the stale request when communication resumed, and allowed a new request after clearing.
- The Android driver app completed an end-to-end approach with the physical ESP32 over Wi-Fi and local Firebase. Android received green confirmation and reported completion after the ESP32 went back to red.
- The Android LED control screen now labels GPIO 22, which drives the green output reported by the firmware.
- The regular firmware was restored and flash-verified with the local Wi-Fi settings. Its USB log confirmed Wi-Fi connection and the red state, and the configured live Firebase endpoint returned a fresh board heartbeat. The priority-cycle and failure tests used the isolated database.

## Connected phone and live Firebase tests on 2026-12-09

| Function | Evidence |
|---|---|
| Driver and enforcer registration and sign-in | Temporary accounts were created from the TECNO, opened the correct dashboards, and were removed after the test. |
| Passwords and sessions | Live password change and enforcer sign-out passed. Local tests covered incorrect passwords, mismatched signup passwords, password reset and new-password sign-in, and rejecting a saved session with a missing profile. |
| Driver approach and enforcer override | The phone and regular ESP32 firmware exchanged live Firebase commands. The board confirmed green and red, and the driver approach completed. |
| LED control and emergency clearing | The phone sent LED Off after a live enforcer override. Firebase recorded the cleared emergency flag, the board reported red, and the enforcer screen cleared its active alert. |
| Real device location | The TECNO published a real device location and distance to isolated Firebase over USB. Stopping tracking cleared both coordinates and marked the vehicle inactive. Separate emulator checks used a known location to verify the enforcer's coordinates, distance, three arrival estimates, and offline status for an expired heartbeat. |
| Access rules and failure recovery | Local rules isolated account profiles and rejected malformed commands and unauthorized GPS access. Local app and bench tests covered no controller, failed reads, stale priority commands, cancellation, timeout, and retry. |

The phone initially had Wi-Fi disabled, blocking live sign-in and the first device-location run. Both passed after connecting it to the saved network. The real coordinates were tested only in an isolated local database and removed afterward. The app's legacy MQTT class and unused welcome screen have no path in the current user flow.

One live approach attempt timed out waiting for green. The final live run passed after the test waited for the driver dashboard to report the board online before starting. The USB log recorded the physical board's signal transitions, and the final live read confirmed command OFF, signal red, and no active emergency. The phone was left on Wi-Fi at the AmbuGo sign-in screen.

## Remaining findings

1. **Authorization is still shared across all signed-in accounts.** People can select the enforcer role at signup, and the server rules let any signed-in user read device GPS data or send commands. The board has no device identity, so its allowed telemetry fields can still be forged. See `database.rules.json` and `SignUpActivity.kt`.
2. **The board skips TLS certificate validation.** It cannot verify the identity of the Firebase endpoint it connects to. The firmware uses blocking network requests, so the time between a connection failure and the LEDs returning to red has not been characterized on a board. See `AmbuGo_Traffic_Node.ino`.
3. **The demo has a single shared intersection and command.** The app uses fixed demonstration coordinates and has no way to assign competing requests to distinct vehicles or owners. A signed-in session can overwrite another session's request. See `DriverModel.kt` and `EnforcerModel.kt`.

Use this build for a tabletop prototype. A field deployment would require authenticated hardware, server-enforced operator roles, verification on the target controller, and a traffic safety review.
