package com.adam.pertepiece

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.handleDeeplinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Activity to handle password reset after user clicks the email link.
 * This activity is opened via deep link: pertepiece://login-callback
 */
class ResetPasswordActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reset_password)

        val inputNewPassword = findViewById<EditText>(R.id.inputNewPassword)
        val inputConfirmPassword = findViewById<EditText>(R.id.inputConfirmPassword)
        val btnResetPassword = findViewById<Button>(R.id.btnResetPassword)

        // Handle the deep link to extract session
        handleDeepLink(intent)

        btnResetPassword.setOnClickListener {
            val newPassword = inputNewPassword.text.toString()
            val confirmPassword = inputConfirmPassword.text.toString()

            when {
                newPassword.isBlank() -> {
                    Toast.makeText(this, "Veuillez entrer un nouveau mot de passe", Toast.LENGTH_SHORT).show()
                }
                newPassword.length < LONGUEUR_MIN_MOT_DE_PASSE -> {
                    Toast.makeText(this, "Le mot de passe doit contenir au moins $LONGUEUR_MIN_MOT_DE_PASSE caractères", Toast.LENGTH_SHORT).show()
                }
                newPassword != confirmPassword -> {
                    Toast.makeText(this, "Les mots de passe ne correspondent pas", Toast.LENGTH_SHORT).show()
                }
                else -> {
                    updatePassword(newPassword)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        if (intent != null) {
            try {
                SupabaseClient.client.handleDeeplinks(intent)
            } catch (e: Exception) {
                journaliser("Lecture du lien de réinitialisation", e)
            }
        }
        // L'écran reste ouvert sans session : l'envoi vérifie qu'il y en a une
        Toast.makeText(this, "Entrez votre nouveau mot de passe", Toast.LENGTH_SHORT).show()
    }

    private fun updatePassword(newPassword: String) {
        lifecycleScope.launch {
            try {
                // Check if user is authenticated
                val session = SupabaseClient.client.auth.currentSessionOrNull()
                if (session == null) {
                    Toast.makeText(this@ResetPasswordActivity, 
                        "Vous devez d'abord cliquer sur le lien dans votre email.\nSi vous l'avez déjà fait, veuillez réessayer.", 
                        Toast.LENGTH_LONG).show()
                    return@launch
                }

                SupabaseClient.comptes.changerMotDePasse(newPassword)
                
                Toast.makeText(this@ResetPasswordActivity, 
                    "Mot de passe modifié avec succès !", Toast.LENGTH_LONG).show()
                
                // Go to main activity
                startActivity(Intent(this@ResetPasswordActivity, MainActivity::class.java))
                finishAffinity() // Clear the back stack
                
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                val message = messagePour(e, "Modification impossible. Vérifiez votre connexion puis réessayez.")
                Toast.makeText(this@ResetPasswordActivity, message, Toast.LENGTH_LONG).show()
                journaliser("Changement du mot de passe", e)
            }
        }
    }
}
