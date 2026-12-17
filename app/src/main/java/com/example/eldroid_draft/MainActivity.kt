package com.example.eldroid_draft

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth

class MainActivity : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser

        val tvWelcome = findViewById<TextView>(R.id.tvWelcome)
        val tvSubtitle = findViewById<TextView>(R.id.tvSubtitle)
        val btnContinue = findViewById<Button>(R.id.btnContinue)

        if (currentUser != null) {
            tvWelcome.text = "Welcome to AmbuGo"
            tvSubtitle.text = "You are signed in."
            btnContinue.text = "Sign out"
            
            btnContinue.setOnClickListener {
                auth.signOut()
                startActivity(Intent(this, SignInActivity::class.java))
                finish()
            }
        } else {
            btnContinue.setOnClickListener {
                startActivity(Intent(this, SignInActivity::class.java))
            }
        }
    }
}