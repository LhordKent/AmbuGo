# AmbuGo handoff

Use this with the three-light model only. Anyone with a working account can control this board and see shared locations. Keep the install package, accounts and private configuration within the team.

## New Android phone

1. Install the team's APK on Android 9 or newer. If prompted, allow installation from your file manager for this install, then switch that permission back off.
2. Connect the phone to the internet. Open AmbuGo and sign in as Driver with the login from the private guide.
3. Tap **Start Proximity Tracking**. Choose **Precise** and **While using the app**. On Android 12 or newer, allow **Nearby devices**. Accept the Bluetooth prompt and turn on Location if asked. Return to AmbuGo. No Bluetooth pairing is needed.
4. If you denied access, open **App settings > Permissions** and allow Location with precise access and, where available, Nearby devices. Return and tap **Start Proximity Tracking** again. If notifications are offered during a timed approach, they are optional.
5. Keep the driver screen open. The phone requests priority on first detection when the controller is ready. GPS shares location during priority. The phone and board can use different internet connections.

## Moving the board to a different network

The board remembers one Wi-Fi network. Changing Wi-Fi on the phone alone does not update it. If the saved network is unavailable, the light can stay red and the dashboard can show Signal Offline.

- For a handoff with no laptop on site, have the owner program the board ahead of time for a dedicated 2.4 GHz WPA2 hotspot. Match its exact name and password on the new phone and enable mobile data. Use a dedicated password that you do not reuse elsewhere.
- To change the board yourself, use a laptop with Arduino IDE, ESP32 board support (tested with 3.3.12), and a USB data cable. Stop tracking, restore red and disconnect any serial monitor first.

### Reprogram Wi-Fi using the laptop

1. Extract the ZIP before opening the sketch. Open AmbuGo_Traffic_Node.ino in its matching folder.
2. In the team's private sketch, open secrets.h and change only WIFI_SSID and WIFI_PASSWORD to the new network. Keep the double quotes and the existing AMBUGO_DEVICE_URL. Public source users must copy secrets.example.h to secrets.h and set all three values first. The URL is the Realtime Database address followed by /devices/esp32_01 with no trailing slash.
3. In Arduino IDE select **ESP32 Dev Module**, **4 MB**, **Minimal SPIFFS**, and the board's USB port. Upload. If the upload stalls at Connecting, hold BOOT, tap EN, then release BOOT when writing starts. After upload, tap EN if the board does not restart.
4. Wait for **Signal Online** and red. A red LED alone does not prove the board has internet. Check the 2.4 GHz network, password and mobile data if the board stays offline. Avoid networks with a browser sign-in page.
5. Test **Start Proximity Tracking**. Confirm yellow, then green, then tap **Stop Tracking** and confirm red. If needed use **Signal Control > RESTORE RED**. Stop if red cannot be confirmed.

Keep secrets.h out of Git. Do not share logs or screenshots containing credentials or coordinates.
