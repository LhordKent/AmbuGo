package com.example.eldroid_draft.enforcer

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.eldroid_draft.R
import com.example.eldroid_draft.SignInActivity
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth

class EnforcerActivity : AppCompatActivity(), EnforcerContract.View {

    private lateinit var presenter: EnforcerContract.Presenter
    private lateinit var tvIncomingAlert: TextView
    private lateinit var cvEmergencyVehicle: MaterialCardView
    private lateinit var tvVehicleDistance: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvEta: TextView
    private lateinit var tvTrafficSignal: TextView
    private lateinit var tvCoordinates: TextView
    private lateinit var tvTrackingSource: TextView
    private lateinit var tvDeviceStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        
        enableEdgeToEdge()
        setContentView(R.layout.activity_enforcer)
        val dashboardRoot = findViewById<View>(R.id.dashboardRoot)
        val topPadding = dashboardRoot.paddingTop
        val bottomPadding = dashboardRoot.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(dashboardRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, systemBars.top + topPadding, v.paddingRight, systemBars.bottom + bottomPadding)
            insets
        }

        val tvUserEmail = findViewById<TextView>(R.id.tvUserEmail)
        tvUserEmail.text = FirebaseAuth.getInstance().currentUser?.email
            ?.takeUnless { it.endsWith("@example.test", ignoreCase = true) } ?: "Traffic Enforcer"

        val ivSettings = findViewById<ImageView>(R.id.ivSettings)
        ivSettings.setOnClickListener { view ->
            val popup = android.widget.PopupMenu(this, view)
            popup.menu.add(0, 1, 0, "Change Password")
            popup.menu.add(0, 2, 0, "Signal Control")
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

        tvIncomingAlert = findViewById(R.id.tvIncomingAlert)
        cvEmergencyVehicle = findViewById(R.id.cvEmergencyVehicle)
        tvVehicleDistance = findViewById(R.id.tvVehicleDistance)
        progressBar = findViewById(R.id.progressBar)
        tvEta = findViewById(R.id.tvEta)
        tvTrafficSignal = findViewById(R.id.tvTrafficSignal)
        tvCoordinates = findViewById(R.id.tvCoordinates)
        tvTrackingSource = findViewById(R.id.tvTrackingSource)
        tvDeviceStatus = findViewById(R.id.tvDeviceStatus)

        findViewById<Button>(R.id.btnOverride).setOnClickListener {
            presenter.overrideTrafficLights()
        }

        val model = EnforcerModel()
        setPresenter(EnforcerPresenter(this, model))

        presenter.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onDestroy()
    }

    override fun setPresenter(presenter: EnforcerContract.Presenter) {
        this.presenter = presenter
    }

    override fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun showLoading() {
        progressBar.visibility = View.VISIBLE
    }

    override fun hideLoading() {
        progressBar.visibility = View.GONE
    }

    override fun renderDashboard(state: CctoDashboardState) {
        val isEmergency = state.emergencyActive
        val distance = state.distanceMeters
        val simulation = state.trackingSource == "simulation" && (state.vehicleActive || !isEmergency)
        val room = state.trackingSource == "room" && isEmergency
        val distanceText = when {
            room -> "Near"
            simulation -> "—"
            else -> distance?.let { String.format("%.0f m", it) } ?: "Awaiting GPS"
        }
        val etaText = when {
            room -> "Bluetooth proximity detected"
            simulation -> when (state.demoStage) {
                "approaching" -> "Timed approach started"
                "waiting" -> "Waiting for green"
                "crossing" -> "Green confirmed"
                "passed", "resetting" -> "Waiting for red"
                "complete" -> "Approach complete"
                "stopped" -> "Approach stopped"
                "green_timeout" -> "Green was not confirmed"
                "reset_failed" -> "Reset not confirmed"
                else -> "Intersection priority"
            }
            distance == null -> "Tracking will begin when the driver shares location"
            distance <= 25 -> "Ambulance is arriving now"
            distance <= 100 -> "Estimated arrival: under 30 seconds"
            else -> "Estimated arrival: under 1 minute"
        }

        tvIncomingAlert.text = when {
            simulation -> "INTERSECTION PRIORITY"
            isEmergency -> "EMERGENCY INBOUND"
            else -> "INTERSECTION STANDBY"
        }
        val demoControlsLight = simulation && (
            state.vehicleActive || state.demoStage in setOf("passed", "resetting", "reset_failed")
        )
        findViewById<Button>(R.id.btnOverride).isEnabled = !demoControlsLight
        tvIncomingAlert.setTextColor(
            getColor(if (isEmergency) R.color.primary else R.color.text_main)
        )
        cvEmergencyVehicle.strokeColor = getColor(
            if (isEmergency) R.color.primary else R.color.divider_dark
        )

        tvVehicleDistance.text = distanceText
        tvEta.text = etaText
        tvTrafficSignal.text = state.trafficSignal
        tvTrafficSignal.setTextColor(
            getColor(
                when {
                    state.trafficSignal.contains("GREEN", ignoreCase = true) -> R.color.accent_active
                    state.trafficSignal.contains("YELLOW", ignoreCase = true) -> R.color.warning_yellow
                    state.trafficSignal.startsWith("RED") -> R.color.primary
                    else -> R.color.text_sub
                }
            )
        )
        tvCoordinates.visibility = if (simulation) View.GONE else View.VISIBLE
        tvCoordinates.text = if (state.latitude != null && state.longitude != null) {
            String.format("Vehicle GPS: %.5f, %.5f", state.latitude, state.longitude)
        } else {
            "Vehicle GPS: awaiting a location update"
        }
        tvTrackingSource.text = when {
            room -> "PROXIMITY TRACKING"
            simulation -> "TIMED APPROACH"
            !state.vehicleActive && isEmergency -> "PRIORITY COMMAND RECEIVED"
            !state.vehicleActive -> "NO ACTIVE VEHICLE"
            state.trackingSource?.lowercase() == "gps" -> "LIVE GPS TRACKING"
            else -> "VEHICLE TRACKING"
        }
        tvDeviceStatus.text = if (state.deviceOnline) "SIGNAL ONLINE" else "SIGNAL OFFLINE"
        tvDeviceStatus.setTextColor(getColor(if (state.deviceOnline) R.color.accent_active else R.color.text_sub))
    }

    private var overrideCount = 0

    override fun showTrafficOverrideSuccess() {
        overrideCount++
        findViewById<TextView>(R.id.tvOverrideCount).text = "CCTO commands sent: $overrideCount"
        Toast.makeText(this, "Priority requested. Check the signal for confirmation.", Toast.LENGTH_LONG).show()
    }
}
