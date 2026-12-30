package com.adam.pertepiece

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Choix du nouveau mot de passe. Se ferme si aucun code n'a été accepté juste avant dans [CodeActivity]. */
class ResetPasswordActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reset_password)
        ecarterDesBarres(findViewById(R.id.panneau))

        val inputNewPassword = findViewById<EditText>(R.id.inputNewPassword)
        val inputConfirmPassword = findViewById<EditText>(R.id.inputConfirmPassword)
        val btnResetPassword = findViewById<Button>(R.id.btnResetPassword)

        findViewById<TextView>(R.id.tvAideMotDePasse).text = "$LONGUEUR_MIN_MOT_DE_PASSE caractères au moins"
        findViewById<View>(R.id.btnRetour).setOnClickListener { finish() } // Mène à la connexion

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // Android a pu fermer l'app depuis la saisie du code
                if (!SupabaseClient.comptes.peutChangerMotDePasse() && !SupabaseClient.comptes.suivreConnexion().first()) {
                    afficher("Votre code n'est plus valable. Demandez-en un nouveau.")
                    finish()
                    return@repeatOnLifecycle
                }
                // Lu ici plutôt qu'après l'appui : l'écran a pu être recréé pendant le changement
                SupabaseClient.comptes.suivreConnexion().first { it }
                afficher("Mot de passe modifié avec succès !")
                startActivity(MainActivity.intentionDeLancement(this@ResetPasswordActivity))
                finish()
            }
        }

        btnResetPassword.setOnClickListener {
            val nouveau = inputNewPassword.text.toString()
            when {
                nouveau.isBlank() -> afficher("Veuillez entrer un nouveau mot de passe")
                nouveau != inputConfirmPassword.text.toString() -> afficher("Les mots de passe ne correspondent pas")
                else -> changer(nouveau, btnResetPassword)
            }
        }
    }

    private fun changer(nouveau: String, bouton: Button) {
        bouton.isEnabled = false
        lifecycleScope.launch {
            try {
                SupabaseClient.comptes.changerMotDePasse(nouveau)
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                afficher(messagePour(e, "Modification impossible. Vérifiez votre connexion puis réessayez."))
                journaliser("Changement du mot de passe", e)
                if (!SupabaseClient.comptes.peutChangerMotDePasse()) finish() // Il faut un nouveau code
            } finally {
                bouton.isEnabled = true
            }
        }
    }

    private fun afficher(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
