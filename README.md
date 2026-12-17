# AmbuGo

AmbuGo Android project with Firebase integration and an ESP32 traffic-light node.

AmbuGo demonstrates ambulance priority at a model intersection. The Android app has driver and traffic-enforcer dashboards, Firebase shares the request and signal state, and the ESP32 controls three tabletop LEDs. See [AUDIT_REPORT.md](AUDIT_REPORT.md) for verification results and deployment limits.

**New phone or Wi-Fi network?** Read the [teammate setup guide](docs/HANDOFF.md). The existing board needs its saved Wi-Fi until you update it. Test logins, private guides and live configuration are distributed separately.

## Bluetooth tracking

Keep the ESP32 powered. The phone can run on battery or a second USB cable. Both devices need internet for Firebase. Enable Bluetooth and location on the phone. No Bluetooth pairing or external sensor is required.

Build for the 4 MB ESP32 Dev Module with **Minimal SPIFFS**. The default app partition is too small for Bluetooth plus Wi-Fi. Copy secrets.example.h to secrets.h first. Enter Wi-Fi settings and the Firebase device URL.

```powershell
arduino-cli compile --fqbn esp32:esp32:esp32:PartitionScheme=min_spiffs --output-dir tmp/room-build esp32/AmbuGo_Traffic_Node
arduino-cli upload -p COM4 --fqbn esp32:esp32:esp32:PartitionScheme=min_spiffs --input-dir tmp/room-build esp32/AmbuGo_Traffic_Node
```

Use the board's actual COM port. Look for "Bluetooth beacon active" at 115200 baud. Wait for the driver dashboard to show online and red. Use one driver and one board. Leave manual controls idle.

1. Tap **Start Proximity Tracking**. Allow location and nearby devices if prompted. Keep the dashboard open.
2. Once the controller is ready, the first fresh matching beacon requests priority even at a distance. Watch for yellow then green. Check the enforcer view for shared location when available.
3. Tap **Stop Tracking** and verify red and a cleared alert.

The phone uses signal strength only to recognize departure after a sustained approach. If it never sees that approach, moving away within radio range may leave priority active. Six seconds without a beacon ends tracking. Priority is limited to 60 seconds in the app. Leaving the screen stops the run. Check the physical red LED after cancellation, especially during network loss.

Walls and body position can change these readings. This demonstrates proximity only. It cannot establish distance, direction or a completed crossing. The beacon identifier is public. Use only on the model LEDs.

### Room test coverage

Run `RoomProximityTest` for deterministic noisy signal traces. `RoomBeaconTest` listens for twelve actual packets with the instrumentation argument `roomBeacon=true`. Use an unlocked test device with Bluetooth and location enabled and app permissions granted.

`RoomReplayTest` takes an explicit `roomReplay` instrumentation argument. It stops the real scan and feeds timed Bluetooth readings to the app's scan callback. It intercepts GPS service startup. Separate GPS tests cover the location service.

- `local` uses the Android emulator and local Firebase emulators on ports 9099 and 9000.
- `usb` uses the same Firebase emulators over USB. Reverse those two TCP ports with adb first and remove the forwards afterward.
- `live` creates a temporary Firebase account and operates the real model controller. Run only with permission, a signed-out test device and an idle board. Check for red afterward.

The opt-in live tabletop test accepts `manualDiagnostics=true` to isolate manual controls and log response times with a 45-second diagnostic window. The standard timed approach and its timeouts are unchanged.

With permission and an idle model, `BoardTimingTest` with `liveBoardTiming=true` measures ten real cycles plus cancellation during yellow. It uses a temporary account and reports milliseconds from command submission to matching Firebase feedback. Watch the board for the actual light colors. To check the driver screen on a physical phone, add `roomGps=true` to the isolated `RealPhoneGpsTest` run. This uses real beacon detection and location, keeps the signal alive with injected readings, and checks cleanup on exit.

The controller reuses its Firebase connection and polls every 250 ms when the network permits. It holds yellow for at least 2.5 seconds and checks ON again before green. A failed command read forces red and requires a cleared command. The timed approach waits for red, a disabled green output and a newer controller timestamp after clearing priority. Keep Wi-Fi connected on both devices throughout the demonstration.

## Project contents

- `app/`: Android application, resources, and tests.
- `esp32/AmbuGo_Traffic_Node/`: ESP32 Arduino firmware.
- `docs/`: project setup and implementation notes.
- `gradle/`, `gradlew`, and `gradlew.bat`: Gradle wrapper and dependency configuration.
- Firebase configuration, database rules, and Firestore indexes are included at the project root.
- The setup guide and historical development plans are in docs/. Use the setup guide for the current implementation.

## Open the Android project

1. Clone this repository or choose **Code > Download ZIP** and extract it.
2. Open the project folder in Android Studio.
3. Use JDK 17 and install Android SDK 34. Android Studio will create your local SDK configuration.
4. Register Android package com.example.eldroid_draft with your Firebase project. Enable email/password sign-in and Realtime Database, then download the matching Android configuration to app/google-services.json. Review database.rules.json before applying it to your own isolated project. The model rules allow all signed-in accounts access and permit unauthenticated controller telemetry. Do not use them for sensitive deployments.
5. Allow Gradle to sync, then run the `app` configuration on an Android 9 (API 28) or newer device or emulator.

The phone and ESP32 must use the same Firebase project. Never commit private configuration or service account keys.

The legacy MQTT integration still contains placeholder connection settings in `MqttManager.kt`; configure these locally if you need that feature.

## Run the isolated Android tests

Start the Firebase Authentication and Realtime Database emulators with the Firebase CLI:

```powershell
firebase emulators:start --only auth,database --project demo-ambugo-tests
```

With an Android emulator running, install the debug app and run the device tests:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.ambugoLocalDatabasePort=9000 -Pandroid.testInstrumentationRunnerArguments.ambugoLocalAuthPort=9099
```

The connected test uses a simulated board and a local test account. Use a separate Android emulator for the test because it replaces the app's Firebase session during the run.

## Run the physical tabletop test locally

With the Firebase emulators running, set `$pcLanIp` to the PC's LAN address. The PC and the tabletop ESP32 must be on the same LAN. From the repository root, run:

```powershell
python esp32/tests/lan_test.py prepare $pcLanIp
python esp32/tests/verify_lan.py seed
python esp32/tests/lan_test.py serve $pcLanIp
```

Flash the generated `tmp/ambugo-hardware/LanBoardTest` sketch. The relay carries only the board's command and status fields and uses a separate local database namespace. In another terminal, run the signal cycle and failure recovery checks:

```powershell
python esp32/tests/verify_lan.py verify
```

To include the app, keep the relay and board running and run the physical Android test:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.example.eldroid_draft.PhysicalTabletopTest" "-Pandroid.testInstrumentationRunnerArguments.ambugoPhysicalBoard=true" "-Pandroid.testInstrumentationRunnerArguments.ambugoLocalDatabasePort=9000" "-Pandroid.testInstrumentationRunnerArguments.ambugoLocalAuthPort=9099"
```

Restore the regular sketch after the tests and stop the relay. The generated sketch and its copy of the local Wi-Fi settings are under the Git-ignored `tmp/` folder.

## Configure the ESP32

1. Open `esp32/AmbuGo_Traffic_Node/AmbuGo_Traffic_Node.ino` in Arduino IDE with ESP32 board support installed.
2. Copy `secrets.example.h` to `secrets.h` in the same sketch folder.
3. Enter your 2.4 GHz Wi-Fi name, password and device URL in `secrets.h`, select your board and port, and upload.
4. Wire the green, yellow, and red LEDs to GPIO 22, 23, and 21 respectively, with a common ground and suitable resistors.

`secrets.h` is ignored by Git. Without that file, the sketch uses the placeholder settings from `secrets.example.h`.

## Files kept local

Wi-Fi credentials, signing keys, machine-specific Android/IDE settings, SDK and Gradle caches, temporary files, and debug logs are excluded from version control. Gradle recreates build outputs and caches when needed.

## Sharing

This repository is public. Anyone with its GitHub link can view, clone, or download all committed files without being added as a collaborator.
