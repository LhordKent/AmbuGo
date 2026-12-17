package com.example.eldroid_draft.driver

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.eldroid_draft.R
import com.example.eldroid_draft.SignInActivity
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class DriverActivity : AppCompatActivity(), DriverContract.View {

    private lateinit var presenter: DriverContract.Presenter
    private lateinit var tvStatusHeader: TextView
    private lateinit var tvDistanceMetric: TextView
    private lateinit var tvConnectionText: TextView
    private lateinit var ivConnectionIcon: ImageView
    private lateinit var cvEmergencyToggle: MaterialCardView
    private lateinit var tvCoordinates: TextView

    private val LOCATION_PERMISSION_REQUEST_CODE = 1001
    private var room: RoomSession? = null
    private val roomPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (missingPermissions().isEmpty()) prepareTracking()
        else explainPermissions()
    }

    private val enableBluetooth = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) prepareTracking()
        else showError("Bluetooth is off. Tap Start Proximity Tracking to try again.")
    }

    private val locationSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (getSystemService(LocationManager::class.java).isLocationEnabled) prepareTracking()
        else showError("Turn on Location before starting tracking.")
    }

    private fun missingPermissions(): List<String> {
        fun missing(name: String) = ContextCompat.checkSelfPermission(this, name) != PackageManager.PERMISSION_GRANTED
        return buildList {
            if (missing(Manifest.permission.ACCESS_FINE_LOCATION)) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 31) {
                if (missing(Manifest.permission.BLUETOOTH_SCAN)) add(Manifest.permission.BLUETOOTH_SCAN)
                if (missing(Manifest.permission.BLUETOOTH_CONNECT)) add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
    }

    private fun explainPermissions(tracking: Boolean = true) {
        val nearby = if (tracking && Build.VERSION.SDK_INT >= 31)
            " Allow Nearby devices so AmbuGo can find the intersection over Bluetooth." else ""
        AlertDialog.Builder(this)
            .setTitle("Permissions needed")
            .setMessage("Allow precise location while using the app to share the driver's position during priority.$nearby Open Permissions in Settings, then return and try again.")
            .setPositiveButton("App settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Cancel", null).show()
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun prepareTracking() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) return roomPermissions.launch(missing.toTypedArray())
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        when {
            adapter == null -> showError("This phone does not support Bluetooth.")
            !adapter.isEnabled -> enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            !getSystemService(LocationManager::class.java).isLocationEnabled ->
                AlertDialog.Builder(this)
                    .setTitle("Turn on Location")
                    .setMessage("Enable Location for Bluetooth tracking and GPS. Return here to continue.")
                    .setPositiveButton("Location settings") { _, _ ->
                        locationSettings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                    .setNegativeButton("Cancel", null).show()
            else -> startRoom()
        }
    }

    private fun startRoom() {
        val driver = presenter as DriverPresenter
        if (room != null || driver.isBroadcasting || TabletopDemoService.state.value.blocksManual) return
        val status = findViewById<TextView>(R.id.tvRoom)
        val session = RoomSession(this, { status.text = it }, {
            updateStatusHeader(true)
            findViewById<TextView>(R.id.tvToggleLabel).text = "PROXIMITY PRIORITY ACTIVE"
            findViewById<TextView>(R.id.tvToggleSubtext).text = "Move out of range or tap Stop Tracking."
            tvDistanceMetric.text = "In range"
        }) { reason ->
            room = null
            updateStatusHeader(false)
            status.text = reason
            updateDistanceMetric(-1f)
            renderDemo(TabletopDemoService.state.value, driver.isBroadcasting)
        }
        room = session
        renderDemo(TabletopDemoService.state.value, false)
        session.start()
    }

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "LOCATION_UPDATE") {
                val lat = intent.getDoubleExtra("LATITUDE", 0.0)
                val lon = intent.getDoubleExtra("LONGITUDE", 0.0)
                
                presenter.onLocationUpdated(lat, lon)
                tvCoordinates.text = String.format("GPS: %.5f, %.5f", lat, lon)
            } else if (intent?.action == "MQTT_CONNECTION_STATUS") {
                val isConnected = intent.getBooleanExtra("IS_CONNECTED", false)
                presenter.onConnectionStateChanged(isConnected)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        
        setContentView(R.layout.activity_driver)
        window.statusBarColor = ContextCompat.getColor(this, R.color.dark_charcoal)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.dark_charcoal)

        tvStatusHeader = findViewById(R.id.tvStatusHeader)
        tvDistanceMetric = findViewById(R.id.tvDistanceMetric)
        tvConnectionText = findViewById(R.id.tvConnectionText)
        ivConnectionIcon = findViewById(R.id.ivConnectionIcon)
        cvEmergencyToggle = findViewById(R.id.cvEmergencyToggle)
        tvCoordinates = findViewById(R.id.tvCoordinates)
        
        val tvUserEmail = findViewById<TextView>(R.id.tvUserEmail)
        tvUserEmail.text = FirebaseAuth.getInstance().currentUser?.email
            ?.takeUnless { it.endsWith("@example.test", ignoreCase = true) } ?: "Emergency Driver"

        val ivSettings = findViewById<ImageView>(R.id.ivSettings)
        ivSettings.setOnClickListener { view ->
            val popup = android.widget.PopupMenu(this, view)
            popup.menu.add(0, 1, 0, "Change Password")
            popup.menu.add(0, 2, 0, "Signal Control").isEnabled = !TabletopDemoService.state.value.blocksManual
            popup.menu.add(0, 3, 0, "Sign Out")
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> {
                        startActivity(Intent(this, com.example.eldroid_draft.ChangePasswordActivity::class.java))
                        true
                    }
                    2 -> {
                        startActivity(Intent(this, com.example.eldroid_draft.led.view.LedControlActivity::class.java))
                        true
                    }
                    3 -> {
                        if (TabletopDemoService.state.value.canStop) {
                            startService(Intent(this, TabletopDemoService::class.java)
                                .setAction(TabletopDemoService.ACTION_STOP))
                        }
                        (presenter as? DriverPresenter)?.stopManualEmergency()
                        FirebaseAuth.getInstance().signOut()
                        startActivity(Intent(this, SignInActivity::class.java))
                        finish()
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }

        val model = DriverModel()
        val driverPresenter = DriverPresenter(this, model)
        setPresenter(driverPresenter)

        findViewById<Button>(R.id.btnRoom).setOnClickListener {
            if (room != null) {
                room?.stop("Stopped.")
                return@setOnClickListener
            }
            prepareTracking()
        }

        // Direct tap on big emergency card toggles preemption immediately
        cvEmergencyToggle.setOnClickListener {
            if (!driverPresenter.isBroadcasting &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED
            ) {
                requestLocationPermissions()
                return@setOnClickListener
            }
            presenter.toggleEmergencyMode()
            renderDemo(TabletopDemoService.state.value, driverPresenter.isBroadcasting)
        }

        findViewById<Button>(R.id.btnSimulateApproach).setOnClickListener {
            val demo = TabletopDemoService.state.value
            if (driverPresenter.isBroadcasting || demo.phase == DemoPhase.RESETTING) return@setOnClickListener
            val action = when {
                demo.canStop -> TabletopDemoService.ACTION_STOP
                demo.phase == DemoPhase.RESET_FAILED -> TabletopDemoService.ACTION_RETRY
                else -> TabletopDemoService.ACTION_START
            }
            val intent = Intent(this, TabletopDemoService::class.java).setAction(action)
            if (demo.canStop) startService(intent) else ContextCompat.startForegroundService(this, intent)
            if (action == TabletopDemoService.ACTION_START && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED &&
                !getPreferences(MODE_PRIVATE).getBoolean("demo_notification_requested", false)
            ) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("demo_notification_requested", true).apply()
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
            }
        }
        renderDemo(TabletopDemoService.state.value, driverPresenter.isBroadcasting)
        lifecycleScope.launch {
            TabletopDemoService.state.collect { renderDemo(it, driverPresenter.isBroadcasting) }
        }

        presenter.start()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction("LOCATION_UPDATE")
            addAction("MQTT_CONNECTION_STATUS")
        }
        ContextCompat.registerReceiver(this, locationReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onPause() {
        room?.stop("Tracking stopped when you left the driver screen.")
        super.onPause()
        unregisterReceiver(locationReceiver)
    }

    override fun onDestroy() {
        if (isFinishing) (presenter as? DriverPresenter)?.stopManualEmergency()
        super.onDestroy()
        presenter.onDestroy()
    }

    private fun renderDemo(demo: DemoState, manualActive: Boolean) {
        val button = findViewById<Button>(R.id.btnSimulateApproach)
        button.text = when {
            demo.canStop -> "Stop Approach"
            demo.phase == DemoPhase.RESET_FAILED -> "Retry Reset"
            demo.phase == DemoPhase.RESETTING -> "Resetting…"
            else -> "Start Timed Approach"
        }
        val scanning = room != null
        if (scanning) {
            findViewById<TextView>(R.id.tvToggleLabel).text = "PROXIMITY TRACKING"
            findViewById<TextView>(R.id.tvToggleSubtext).text = "Priority starts when the beacon is detected."
        }
        findViewById<Button>(R.id.btnRoom).apply {
            isEnabled = !manualActive && !demo.blocksManual
            text = if (scanning) "Stop Tracking" else "Start Proximity Tracking"
        }
        findViewById<ImageView>(R.id.ivSettings).isEnabled = !scanning
        button.isEnabled = !scanning && !manualActive && demo.phase != DemoPhase.RESETTING
        cvEmergencyToggle.isEnabled = !scanning && !demo.blocksManual
        cvEmergencyToggle.alpha = if (cvEmergencyToggle.isEnabled) 1f else 0.6f
        findViewById<TextView>(R.id.tvDemoStatus).text = if (scanning) {
            "Stop tracking before starting a timed approach."
        } else if (manualActive) {
            "End manual priority before starting an approach."
        } else {
            demo.status
        }
    }

    override fun setPresenter(presenter: DriverContract.Presenter) {
        this.presenter = presenter
    }

    override fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun showLoading() {}
    override fun hideLoading() {}

    override fun updateStatusHeader(isBroadcasting: Boolean) {
        val tvToggleSubtext = findViewById<TextView>(R.id.tvToggleSubtext)
        val tvToggleLabel = findViewById<TextView>(R.id.tvToggleLabel)
        val ivPowerIcon = findViewById<ImageView>(R.id.ivPowerIcon)
        val tvOverrideMetric = findViewById<TextView>(R.id.tvSpeedMetric)

        if (isBroadcasting) {
            tvStatusHeader.text = "EMERGENCY PREEMPTION ACTIVE"
            tvStatusHeader.setTextColor(ContextCompat.getColor(this, R.color.accent_active)) // Neon Green
            cvEmergencyToggle.strokeColor = ContextCompat.getColor(this, R.color.accent_active)
            ivPowerIcon.setColorFilter(ContextCompat.getColor(this, R.color.accent_active))
            tvToggleLabel.setTextColor(ContextCompat.getColor(this, R.color.accent_active))
            tvToggleLabel.text = "STOP EMERGENCY"
            tvToggleSubtext?.text = "Priority requested • signal clears red → yellow → green"
            tvOverrideMetric.text = "ACTIVE"
            tvOverrideMetric.setTextColor(ContextCompat.getColor(this, R.color.accent_active))
        } else {
            tvStatusHeader.text = "EMERGENCY PREEMPTION"
            tvStatusHeader.setTextColor(ContextCompat.getColor(this, R.color.text_sub)) // Gray
            cvEmergencyToggle.strokeColor = ContextCompat.getColor(this, R.color.primary) // Bright Crimson
            ivPowerIcon.setColorFilter(ContextCompat.getColor(this, R.color.primary))
            tvToggleLabel.setTextColor(ContextCompat.getColor(this, R.color.primary))
            tvToggleLabel.text = "ACTIVATE EMERGENCY"
            tvToggleSubtext?.text = "Tap to request emergency priority at this intersection"
            tvOverrideMetric.text = "INACTIVE"
            tvOverrideMetric.setTextColor(ContextCompat.getColor(this, R.color.text_sub))
            
            val serviceIntent = Intent(this, LocationService::class.java)
            stopService(serviceIntent)
        }
    }

    override fun updateDistanceMetric(distance: Float) {
        if (distance < 0) {
            tvDistanceMetric.text = "---"
            tvCoordinates.text = "Intersection 01"
        } else {
            tvDistanceMetric.text = String.format("%.0fm", distance)
            tvCoordinates.text = "Distance to Intersection: ${String.format("%.0fm", distance)}"
        }
    }

    override fun updateTrafficSignalStatus(signalState: String) {
        val tvSignalMetric = findViewById<TextView>(R.id.tvSignalMetric)
        val signal = signalState.substringBefore(' ')
        val color = when (signal) {
            "GREEN" -> R.color.accent_active
            "YELLOW" -> R.color.warning_yellow
            "RED" -> R.color.primary
            else -> R.color.text_sub
        }
        tvSignalMetric.text = if (color == R.color.text_sub) "—" else signal
        tvSignalMetric.contentDescription = signalState
        tvSignalMetric.setTextColor(ContextCompat.getColor(this, color))
    }

    override fun updateConnectionStatus(isConnected: Boolean) {
        if (isConnected) {
            tvConnectionText.text = "Signal Online"
            ivConnectionIcon.setColorFilter(ContextCompat.getColor(this, R.color.accent_active))
        } else {
            tvConnectionText.text = "Signal Offline"
            ivConnectionIcon.setColorFilter(ContextCompat.getColor(this, R.color.text_sub))
        }
    }

    override fun performHapticFeedback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
            val vibrator = vibratorManager.defaultVibrator
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        } else {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(50)
            }
        }
    }

    override fun requestLocationPermissions() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                LOCATION_PERMISSION_REQUEST_CODE
            )
        } else {
            startLocationService()
        }
    }
    
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                val driverPresenter = presenter as DriverPresenter
                if (!driverPresenter.isBroadcasting) {
                    driverPresenter.toggleEmergencyMode()
                    renderDemo(TabletopDemoService.state.value, driverPresenter.isBroadcasting)
                }
            } else {
                explainPermissions(tracking = false)
            }
        }
    }

    private fun startLocationService() {
        val serviceIntent = Intent(this, LocationService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }
}
