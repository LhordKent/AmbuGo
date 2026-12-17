#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>

#include <esp32-hal-alloc-ble-mem.h>
#include <esp_bt.h>
#include <esp_bt_main.h>
#include <esp_gap_ble_api.h>

// Non-connectable beacon. UUID bytes are little endian on the air.
// 4eec9001-46d5-48ae-b631-30b999df3101
static uint8_t roomPacket[] = {
  2, 0x01, 0x06, 17, 0x07,
  0x01, 0x31, 0xdf, 0x99, 0xb9, 0x30, 0x31, 0xb6,
  0xae, 0x48, 0xd5, 0x46, 0x01, 0x90, 0xec, 0x4e,
  7, 0x09, 'A', 'm', 'b', 'u', 'G', 'o'
};
static esp_ble_adv_params_t roomParams = {};

void roomEvent(esp_gap_ble_cb_event_t event, esp_ble_gap_cb_param_t* data) {
  if (event == ESP_GAP_BLE_ADV_DATA_RAW_SET_COMPLETE_EVT) {
    if (data->adv_data_raw_cmpl.status != ESP_BT_STATUS_SUCCESS ||
        esp_ble_gap_start_advertising(&roomParams) != ESP_OK) {
      Serial.println("Bluetooth beacon setup failed");
    }
  } else if (event == ESP_GAP_BLE_ADV_START_COMPLETE_EVT) {
    Serial.println(data->adv_start_cmpl.status == ESP_BT_STATUS_SUCCESS
                   ? "Bluetooth beacon active" : "Bluetooth beacon failed");
  }
}

void startRoomBeacon() {
  roomParams.adv_int_min = 240; // 150 to 200 ms
  roomParams.adv_int_max = 320;
  roomParams.adv_type = ADV_TYPE_NONCONN_IND;
  roomParams.own_addr_type = BLE_ADDR_TYPE_PUBLIC;
  roomParams.channel_map = ADV_CHNL_ALL;
  roomParams.adv_filter_policy = ADV_FILTER_ALLOW_SCAN_ANY_CON_ANY;
  if (!btStartMode(BT_MODE_BLE) || esp_bluedroid_init() != ESP_OK ||
      esp_bluedroid_enable() != ESP_OK ||
      esp_ble_gap_register_callback(roomEvent) != ESP_OK ||
      esp_ble_gap_config_adv_data_raw(roomPacket, sizeof(roomPacket)) != ESP_OK) {
    Serial.println("Bluetooth beacon unavailable");
  }
}

// Local Wi-Fi credentials stay outside version control.
#if __has_include("secrets.h")
#include "secrets.h"
#else
#include "secrets.example.h"
#endif

// Pin Definitions (matching your physical board wiring):
//   Green  -> Pin 22
//   Yellow -> Pin 23
//   Red    -> Pin 21
//   GND    -> ESP32 GND
constexpr int PIN_GREEN = 22;
constexpr int PIN_YELLOW = 23;
constexpr int PIN_RED = 21;

constexpr unsigned long COMMAND_POLL_INTERVAL_MS = 250;
constexpr unsigned long HEARTBEAT_INTERVAL_MS = 15000;
constexpr unsigned long YELLOW_CLEARANCE_INTERVAL_MS = 2500;
constexpr unsigned long WIFI_CONNECT_TIMEOUT_MS = 20000;
constexpr unsigned long WIFI_RETRY_INTERVAL_MS = 10000;

// Matches app/google-services.json and FirebaseLedRepository.kt.
const char* DEVICE_URL = AMBUGO_DEVICE_URL;

unsigned long lastCommandPollAt = 0;
unsigned long lastHeartbeatAt = 0;
unsigned long lastWifiAttemptAt = 0;
unsigned long yellowStartedAt = 0;
bool emergencyCommandActive = false;
bool hasReportedState = false;
bool requireClearCommand = true;

enum class TrafficPhase {
  NORMAL_RED,
  EMERGENCY_YELLOW,
  EMERGENCY_GREEN
};

TrafficPhase trafficPhase = TrafficPhase::NORMAL_RED;

// One owner (the Arduino loop), one host. Reuse TLS across polls and reports.
WiFiClientSecure secureClient;
HTTPClient https;
bool statusPublished = false;

int firebaseRequest(const String& method, const String& childPath,
                    const String& jsonBody, String* responseBody = nullptr) {
  const String url = String(DEVICE_URL) + childPath + ".json";
  if (!https.begin(secureClient, url)) return -1;

  int statusCode;
  if (method == "GET") {
    statusCode = https.GET();
  } else {
    https.addHeader("Content-Type", "application/json");
    statusCode = https.PUT(jsonBody);
  }
  // Consume PUT responses too. Leftover bytes would corrupt the next HTTP response.
  const String body = statusCode > 0 ? https.getString() : String();
  if (responseBody != nullptr) *responseBody = body;
  if (statusCode <= 0) {
    Serial.printf("[HTTP] %s failed: %s\n", method.c_str(),
                  HTTPClient::errorToString(statusCode).c_str());
  } else if (statusCode < 200 || statusCode >= 300) {
    Serial.printf("[Firebase] %s returned HTTP %d: %s\n", method.c_str(), statusCode,
                  body.c_str());
  }
  https.end();
  if (statusCode <= 0) secureClient.stop();
  return statusCode;
}

bool putValue(const String& childPath, const String& jsonValue) {
  const int statusCode = firebaseRequest("PUT", childPath, jsonValue);
  return statusCode >= 200 && statusCode < 300;
}

bool reportHeartbeat() {
  if (!statusPublished) statusPublished = putValue("/status", "\"online\"");
  if (!statusPublished || !putValue("/lastUpdate", "{\".sv\":\"timestamp\"}")) return false;
  lastHeartbeatAt = millis();
  return true;
}

void setPhysicalLeds(bool green, bool yellow, bool red) {
  digitalWrite(PIN_GREEN, green ? HIGH : LOW);
  digitalWrite(PIN_YELLOW, yellow ? HIGH : LOW);
  digitalWrite(PIN_RED, red ? HIGH : LOW);
}

void reportTrafficState() {
  const bool greenIsActive = trafficPhase == TrafficPhase::EMERGENCY_GREEN;
  const char* signalState = "\"RED - NORMAL TRAFFIC\"";
  if (trafficPhase == TrafficPhase::EMERGENCY_YELLOW) {
    signalState = "\"YELLOW - CLEARING INTERSECTION\"";
  } else if (greenIsActive) {
    signalState = "\"GREEN - EMERGENCY PRIORITY\"";
  }

  switch (trafficPhase) {
    case TrafficPhase::NORMAL_RED:
      Serial.println("\n--- [AMBUGO] RED: normal traffic stopped at the intersection. ---");
      break;
    case TrafficPhase::EMERGENCY_YELLOW:
      Serial.println("\n>>> [AMBUGO] YELLOW: clearing the intersection for the ambulance. <<<");
      break;
    case TrafficPhase::EMERGENCY_GREEN:
      Serial.println("\n>>> [AMBUGO] GREEN: emergency priority route is clear. <<<");
      break;
  }
  // The reset acknowledgement timestamp must follow both physical state fields.
  hasReportedState = putValue("/trafficSignal", signalState) &&
                     putValue("/actualLedState", greenIsActive ? "true" : "false") &&
                     reportHeartbeat();
}

void enterNormalRed() {
  trafficPhase = TrafficPhase::NORMAL_RED;
  setPhysicalLeds(false, false, true);
  reportTrafficState();
}

void beginEmergencyTransition() {
  trafficPhase = TrafficPhase::EMERGENCY_YELLOW;
  yellowStartedAt = millis();
  setPhysicalLeds(false, true, false);
  reportTrafficState();
}

void grantEmergencyGreen() {
  trafficPhase = TrafficPhase::EMERGENCY_GREEN;
  setPhysicalLeds(true, false, false);
  reportTrafficState();
}

void applyCommand(const String& command) {
  if (command == "ON") {
    if (requireClearCommand) {
      if (!hasReportedState) reportTrafficState();
      return;
    }
    if (!emergencyCommandActive) {
      emergencyCommandActive = true;
      beginEmergencyTransition();
    } else if (!hasReportedState) {
      reportTrafficState();
    }
  } else if (command == "OFF") {
    requireClearCommand = false;
    if (emergencyCommandActive || !hasReportedState || trafficPhase != TrafficPhase::NORMAL_RED) {
      emergencyCommandActive = false;
      enterNormalRed();
    }
  }
}

void resetAfterConnectionLoss() {
  if (secureClient.connected()) secureClient.stop();
  statusPublished = false;
  emergencyCommandActive = false;
  requireClearCommand = true;
  hasReportedState = false;
  trafficPhase = TrafficPhase::NORMAL_RED;
  setPhysicalLeds(false, false, true);
}

void pollCommand() {
  String response;
  const int statusCode = firebaseRequest("GET", "/command", "", &response);
  if (statusCode < 200 || statusCode >= 300) {
    resetAfterConnectionLoss();
    return;
  }
  response.trim();
  if (response == "\"ON\"") {
    // Require a fresh ON after the yellow interval, even if a write was slow.
    if (trafficPhase == TrafficPhase::EMERGENCY_YELLOW && emergencyCommandActive &&
        millis() - yellowStartedAt >= YELLOW_CLEARANCE_INTERVAL_MS) {
      grantEmergencyGreen();
    } else {
      applyCommand("ON");
    }
  }
  else if (response == "\"OFF\"" || response == "null") applyCommand("OFF");
  else {
    resetAfterConnectionLoss();
    reportTrafficState();
  }
}

const char* wifiStatusLabel(wl_status_t status) {
  switch (status) {
    case WL_NO_SSID_AVAIL:
      return "network name not found";
    case WL_CONNECT_FAILED:
      return "connection rejected (check password/security)";
    case WL_CONNECTION_LOST:
      return "connection lost";
    case WL_DISCONNECTED:
      return "disconnected";
    case WL_IDLE_STATUS:
      return "still connecting";
    default:
      return "unknown Wi-Fi state";
  }
}

bool connectWifi() {
  lastWifiAttemptAt = millis();
  WiFi.persistent(false);
  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);

  const int networkCount = WiFi.scanNetworks();
  bool hotspotFound = false;
  for (int index = 0; index < networkCount; index++) {
    if (WiFi.SSID(index) == WIFI_SSID) {
      hotspotFound = true;
      Serial.printf("Configured hotspot found (RSSI %d dBm).\n", WiFi.RSSI(index));
      break;
    }
  }
  WiFi.scanDelete();

  if (!hotspotFound) {
    Serial.println("Configured hotspot is not visible to the ESP32 right now.");
    return false;
  }

  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.print("Connecting to Wi-Fi");

  const unsigned long startedAt = millis();
  while (WiFi.status() != WL_CONNECTED &&
         millis() - startedAt < WIFI_CONNECT_TIMEOUT_MS) {
    delay(300);
    Serial.print(".");
  }

  if (WiFi.status() == WL_CONNECTED) {
    Serial.printf("\nWi-Fi connected! IP address: %s\n", WiFi.localIP().toString().c_str());
    return true;
  }

  Serial.printf("\nWi-Fi connection failed: %s. Retrying in 10 seconds.\n",
                wifiStatusLabel(WiFi.status()));
  Serial.println("Use a 2.4 GHz WPA2/WPA2-WPA3-compatible hotspot; WPA3-only hotspots can reject an ESP32.");
  return false;
}

void setup() {
  Serial.begin(115200);
  delay(700);
  Serial.setDebugOutput(false);
  Serial.println("\n=== AmbuGo Traffic Node boot ===");
  
  pinMode(PIN_GREEN, OUTPUT);
  pinMode(PIN_YELLOW, OUTPUT);
  pinMode(PIN_RED, OUTPUT);

  // Initial state: Normal (Red ON, Green/Yellow OFF)
  setPhysicalLeds(false, false, true);

  secureClient.setInsecure();
  secureClient.setHandshakeTimeout(5);
  https.setReuse(true);
  https.setConnectTimeout(3000);
  https.setTimeout(2500);
  startRoomBeacon();
  const bool isConnected = connectWifi();
  Serial.println("AmbuGo Traffic Node initialized.");
  // The ESP32 creates the initial device state in Firebase. No manual
  // starting data is required in Realtime Database.
  if (isConnected) {
    pollCommand();
  }
}

void loop() {
  const unsigned long now = millis();
  if (WiFi.status() != WL_CONNECTED) {
    resetAfterConnectionLoss();
    if (now - lastWifiAttemptAt >= WIFI_RETRY_INTERVAL_MS) {
      connectWifi();
    }
    delay(20);
    return;
  }

  if (now - lastCommandPollAt >= COMMAND_POLL_INTERVAL_MS) {
    lastCommandPollAt = now;
    pollCommand();
  }
  if (hasReportedState && millis() - lastHeartbeatAt >= HEARTBEAT_INTERVAL_MS) {
    if (!reportHeartbeat()) hasReportedState = false;
  }
  delay(20);
}
