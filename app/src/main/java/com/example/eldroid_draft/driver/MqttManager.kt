package com.example.eldroid_draft.driver

import android.util.Log
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import java.util.UUID

class MqttManager {

    private var mqttClient: Mqtt3AsyncClient? = null
    private val TAG = "MqttManager"
    
    // TODO: Replace with actual HiveMQ Cloud details
    private val HOST = "YOUR_CLUSTER_URL.hivemq.cloud"
    private val USERNAME = "YOUR_MQTT_USERNAME"
    private val PASSWORD = "YOUR_MQTT_PASSWORD"
    private val PORT = 8883
    private val TOPIC = "ambugo/intersection/1/override"

    fun connect(onConnectionChanged: (Boolean) -> Unit) {
        if (HOST.startsWith("YOUR_") || USERNAME.startsWith("YOUR_") || PASSWORD.startsWith("YOUR_")) {
            Log.w(TAG, "MQTT is not configured; reporting the legacy traffic feature as offline.")
            onConnectionChanged(false)
            return
        }

        mqttClient = MqttClient.builder()
            .useMqttVersion3()
            .identifier(UUID.randomUUID().toString())
            .serverHost(HOST)
            .serverPort(PORT)
            .sslWithDefaultConfig()
            .buildAsync()

        mqttClient?.connectWith()
            ?.simpleAuth()
            ?.username(USERNAME)
            ?.password(PASSWORD.toByteArray())
            ?.applySimpleAuth()
            ?.send()
            ?.whenComplete { _, throwable ->
                if (throwable != null) {
                    Log.e(TAG, "MQTT Connection failed", throwable)
                    onConnectionChanged(false)
                } else {
                    Log.d(TAG, "MQTT Connected successfully")
                    onConnectionChanged(true)
                }
            }
    }

    fun publishOverrideTrigger() {
        publishMessage("OVERRIDE_TRIGGER")
    }

    fun publishOverrideClear() {
        publishMessage("OVERRIDE_CLEAR")
    }

    private fun publishMessage(message: String) {
        mqttClient?.publishWith()
            ?.topic(TOPIC)
            ?.payload(message.toByteArray())
            ?.qos(MqttQos.AT_LEAST_ONCE)
            ?.send()
            ?.whenComplete { _, throwable ->
                if (throwable != null) {
                    Log.e(TAG, "Failed to publish message: $message", throwable)
                } else {
                    Log.d(TAG, "Successfully published message: $message")
                }
            }
    }

    fun disconnect() {
        mqttClient?.disconnect()
    }
}
