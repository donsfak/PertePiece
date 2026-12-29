package com.adam.pertepiece

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        val inputEmail = findViewById<EditText>(R.id.inputEmail)
        val inputPassword = findViewById<EditText>(R.id.inputPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvSignUpLink = findViewById<TextView>(R.id.tvSignUpLink)
        val tvForgotPassword = findViewById<TextView>(R.id.tvForgotPassword)
        val cbRemember = findViewById<android.widget.CheckBox>(R.id.cbRemember)

        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val savedEmail = prefs.getString("saved_email", null)
        if (savedEmail != null) {
            inputEmail.setText(savedEmail)
            cbRemember.isChecked = true
        }

        // 1. Connexion
        btnLogin.setOnClickListener {
            val email = inputEmail.text.toString()
            val pwd = inputPassword.text.toString()

            if (email.isNotBlank() && pwd.isNotBlank()) {
                lifecycleScope.launch {
                    try {
                        SupabaseClient.comptes.connecter(email, pwd)

                        if (cbRemember.isChecked) {
                            prefs.edit().putString("saved_email", email).apply()
                        } else {
                            prefs.edit().remove("saved_email").apply()
                        }

                        Toast.makeText(this@LoginActivity, "Connexion réussie !", Toast.LENGTH_SHORT).show()
                        startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                        finish()
                    } catch (e: CancellationException) {
                        throw e // Écran quitté : rien à afficher
                    } catch (e: Exception) {
                        val message = messagePour(e, "Connexion impossible. Vérifiez votre connexion internet puis réessayez.")
                        Toast.makeText(this@LoginActivity, message, Toast.LENGTH_LONG).show()
                        journaliser("Connexion", e)
                    }
                }
            } else {
                Toast.makeText(this, "Remplissez tous les champs", Toast.LENGTH_SHORT).show()
            }
        }

        // 2. Inscription
        tvSignUpLink.setOnClickListener {
            startActivity(Intent(this, SignUpActivity::class.java))
        }

        // 3. Mot de passe oublié
        tvForgotPassword.setOnClickListener {
            showResetPasswordDialog()
        }
    }

    private fun showResetPasswordDialog() {
        val inputResetEmail = EditText(this)
        inputResetEmail.hint = "Entrez votre email"
        val padding = 50
        inputResetEmail.setPadding(padding, padding, padding, padding)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Mot de passe oublié")
            .setMessage("Nous allons vous envoyer un lien pour réinitialiser votre mot de passe.")
            .setView(inputResetEmail)
            .setPositiveButton("Envoyer") { _, _ ->
                val email = inputResetEmail.text.toString()
                if (email.isNotBlank()) {
                    sendResetEmail(email)
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun sendResetEmail(email: String) {
        lifecycleScope.launch {
            try {
                SupabaseClient.comptes.demanderReinitialisation(email)

                Toast.makeText(
                    this@LoginActivity,
                    "Si cet email a un compte, un lien lui est envoyé. Vérifiez vos spams.",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                val message = messagePour(e, "Envoi impossible. Vérifiez votre connexion puis réessayez.")
                Toast.makeText(this@LoginActivity, message, Toast.LENGTH_LONG).show()
                journaliser("Demande de réinitialisation", e)
            }
        }
    }
}

