package com.example.eldroid_draft.driver

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.example.eldroid_draft.R
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue

class LocationService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private val NOTIFICATION_ID = 12345
    private val CHANNEL_ID = "LocationServiceChannel"

    private val driverModel = DriverModel()
    private var roomMode = false
    private var stopped = false

    override fun onCreate() {
        super.onCreate()
        // A foreground service must promote itself immediately. Do this before
        // any location or network setup that could delay service initialization.
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createForegroundNotification())

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        
        val deviceRef = FirebaseDatabase.getInstance().reference
            .child("devices").child("esp32_01")

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (stopped) return
                locationResult.lastLocation?.let { location ->
                    val lat = location.latitude
                    val lon = location.longitude
                    
                    val distance = driverModel.calculateDistanceToIntersection(lat, lon)
                    // GPS is written beside the command in the same Firebase node.
                    // CCTO can therefore render the exact location and distance the
                    // driver sees, without a second database path or MQTT broker.
                    val updates = hashMapOf<String, Any?>(
                        "distance" to distance.takeUnless { roomMode },
                        "vehicle/latitude" to lat,
                        "vehicle/longitude" to lon,
                        "vehicle/distanceMeters" to distance.takeUnless { roomMode },
                        "vehicle/source" to if (roomMode) "room" else "gps",
                        "vehicle/active" to true,
                        "vehicle/updatedAt" to ServerValue.TIMESTAMP
                    )
                    deviceRef.updateChildren(updates)
                    
                    // Broadcast location back to DriverActivity
                    val intent = Intent("LOCATION_UPDATE").setPackage(packageName)
                    intent.putExtra("LATITUDE", lat)
                    intent.putExtra("LONGITUDE", lon)
                    sendBroadcast(intent)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        roomMode = intent?.getBooleanExtra("room", false) == true
        requestLocationUpdates()
        return START_NOT_STICKY
    }

    private fun createForegroundNotification(): Notification {
        val notificationIntent = Intent(this, DriverActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AmbuGo Broadcasting")
            .setContentText("Actively sending emergency location.")
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun requestLocationUpdates() {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000)
            .setMinUpdateIntervalMillis(1000)
            .build()

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper()
        )
    }

    override fun onDestroy() {
        stopped = true
        super.onDestroy()
        fusedLocationClient.removeLocationUpdates(locationCallback)

        val deviceRef = FirebaseDatabase.getInstance().reference
            .child("devices").child("esp32_01")
        deviceRef.updateChildren(
            hashMapOf(
                "vehicle/active" to false,
                "vehicle/updatedAt" to ServerValue.TIMESTAMP
            )
        )
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "AmbuGo Location Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }
}
