package com.example.eldroid_draft

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.eldroid_draft.auth.changepassword.ChangePasswordContract
import com.example.eldroid_draft.auth.changepassword.ChangePasswordModel
import com.example.eldroid_draft.auth.changepassword.ChangePasswordPresenter
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth

class ChangePasswordActivity : AppCompatActivity(), ChangePasswordContract.View {

    private lateinit var presenter: ChangePasswordContract.Presenter
    private lateinit var etCurrent: TextInputEditText
    private lateinit var etNew: TextInputEditText
    private lateinit var etConfirm: TextInputEditText
    private lateinit var tilCurrent: TextInputLayout
    private lateinit var tilNew: TextInputLayout
    private lateinit var tilConfirm: TextInputLayout
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_change_password)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val auth = FirebaseAuth.getInstance()
        val model = ChangePasswordModel(auth)
        setPresenter(ChangePasswordPresenter(this, model))

        etCurrent = findViewById(R.id.etCurrentPassword)
        etNew = findViewById(R.id.etNewPassword)
        etConfirm = findViewById(R.id.etConfirmNewPassword)
        tilCurrent = findViewById(R.id.tilCurrentPassword)
        tilNew = findViewById(R.id.tilNewPassword)
        tilConfirm = findViewById(R.id.tilConfirmNewPassword)
        progressBar = findViewById(R.id.progressBar)

        findViewById<Button>(R.id.btnUpdatePassword).setOnClickListener {
            presenter.changePassword(
                etCurrent.text.toString(),
                etNew.text.toString(),
                etConfirm.text.toString()
            )
        }

        findViewById<TextView>(R.id.tvCancel).setOnClickListener {
            finish()
        }
        
        presenter.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onDestroy()
    }

    override fun setPresenter(presenter: ChangePasswordContract.Presenter) {
        this.presenter = presenter
    }

    override fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun showLoading() {
        progressBar.visibility = View.VISIBLE
    }

    override fun hideLoading() {
        progressBar.visibility = View.GONE
    }

    override fun onSuccess() {
        Toast.makeText(this, "Password updated successfully", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun showCurrentPasswordError(msg: String) {
        tilCurrent.error = msg
    }

    override fun showNewPasswordError(msg: String) {
        tilNew.error = msg
    }

    override fun showConfirmPasswordError(msg: String) {
        tilConfirm.error = msg
    }

    override fun clearErrors() {
        tilCurrent.error = null
        tilNew.error = null
        tilConfirm.error = null
    }
}
