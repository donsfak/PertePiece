package com.adam.pertepiece

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Patterns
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
                        try {
                            SupabaseClient.comptes.connecter(email, pwd)
                        } catch (e: EmailNonConfirme) {
                            // L'app a pu être fermée avant la saisie du code : le précédent a peut-être expiré
                            startActivity(
                                CodeActivity.intention(this@LoginActivity, UsageCode.INSCRIPTION, email, envoyer = true)
                            )
                            return@launch
                        }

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
        inputResetEmail.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val padding = 50
        inputResetEmail.setPadding(padding, padding, padding, padding)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Mot de passe oublié")
            .setMessage("Nous allons vous envoyer un code pour changer votre mot de passe.")
            .setView(inputResetEmail)
            .setPositiveButton("Envoyer") { _, _ ->
                // Un espace ajouté par le clavier suffirait pour que le code ne parte jamais, sans erreur
                val email = inputResetEmail.text.toString().trim()
                if (Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    startActivity(CodeActivity.intention(this, UsageCode.MOT_DE_PASSE, email, envoyer = true))
                } else {
                    Toast.makeText(this, "Vérifiez l'adresse email.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
