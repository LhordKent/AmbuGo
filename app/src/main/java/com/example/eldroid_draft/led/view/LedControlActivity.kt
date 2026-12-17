package com.example.eldroid_draft.led.view

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.eldroid_draft.R
import com.example.eldroid_draft.led.contract.LedControlContract
import com.example.eldroid_draft.led.model.FirebaseLedRepository
import com.example.eldroid_draft.led.presenter.LedControlPresenter

/** View layer. It binds widgets and forwards user events; it contains no Firebase logic. */
class LedControlActivity : AppCompatActivity(), LedControlContract.View {
    private lateinit var presenter: LedControlContract.Presenter
    private lateinit var requestedCommand: TextView
    private lateinit var actualState: TextView
    private lateinit var deviceStatus: TextView
    private lateinit var progress: ProgressBar
    private lateinit var onButton: Button
    private lateinit var offButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_led_control)
        window.statusBarColor = ContextCompat.getColor(this, R.color.dark_charcoal)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.dark_charcoal)

        requestedCommand = findViewById(R.id.tvRequestedCommand)
        actualState = findViewById(R.id.tvActualLedState)
        deviceStatus = findViewById(R.id.tvDeviceStatus)
        progress = findViewById(R.id.progressLed)
        onButton = findViewById(R.id.btnLedOn)
        offButton = findViewById(R.id.btnLedOff)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        onButton.setOnClickListener { presenter.requestLedState(true) }
        offButton.setOnClickListener { presenter.requestLedState(false) }
        setPresenter(LedControlPresenter(this, FirebaseLedRepository()))
    }

    override fun onStart() {
        super.onStart()
        presenter.start()
    }

    override fun onStop() {
        presenter.stop()
        super.onStop()
    }

    override fun onDestroy() {
        presenter.onDestroy()
        super.onDestroy()
    }

    override fun setPresenter(presenter: LedControlContract.Presenter) {
        this.presenter = presenter
    }

    override fun showRequestedCommand(command: String) {
        requestedCommand.text = command
    }

    override fun showActualLedState(state: String) {
        actualState.text = state
        actualState.setTextColor(
            ContextCompat.getColor(
                this,
                if (state.equals("ON", ignoreCase = true)) R.color.accent_active
                else if (state.equals("OFF", ignoreCase = true)) R.color.primary
                else R.color.text_sub
            )
        )
    }

    override fun showDeviceStatus(status: String) {
        deviceStatus.text = status.uppercase()
        val isOnline = status.equals("online", ignoreCase = true)
        deviceStatus.setTextColor(
            ContextCompat.getColor(this, if (isOnline) R.color.accent_active else R.color.text_sub)
        )
    }

    override fun setControlsEnabled(enabled: Boolean) {
        onButton.isEnabled = enabled
        offButton.isEnabled = enabled
        onButton.alpha = if (enabled) 1f else 0.55f
        offButton.alpha = if (enabled) 1f else 0.55f
    }

    override fun showSuccess(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    override fun showError(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    override fun showLoading() { progress.visibility = View.VISIBLE }
    override fun hideLoading() { progress.visibility = View.GONE }
}
