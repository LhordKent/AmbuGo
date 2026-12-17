package com.example.eldroid_draft

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.os.ParcelUuid
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Passive hardware check. Never requests priority or changes the Firebase session. */
class RoomBeaconTest {
    @Test
    @SuppressLint("MissingPermission")
    fun receivesAmbuGoAdvertisements() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("roomBeacon") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scanner = requireNotNull(context.getSystemService(BluetoothManager::class.java)
            .adapter.bluetoothLeScanner)
        val received = CountDownLatch(12)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (result.rssi in -120..-1) {
                    android.util.Log.i("AmbuGoProbe", "RSSI: ${result.rssi} dBm")
                    received.countDown()
                }
            }
            override fun onScanFailed(errorCode: Int) {
                android.util.Log.e("AmbuGoProbe", "Scan failed: $errorCode")
            }
        }
        val uuid = ParcelUuid.fromString("4eec9001-46d5-48ae-b631-30b999df3101")
        scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(uuid).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        try {
            assertTrue("Missing beacon packets: ${received.count}", received.await(15, TimeUnit.SECONDS))
        } finally {
            scanner.stopScan(callback)
        }
    }
}
