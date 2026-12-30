package com.adam.pertepiece

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Saisie du code reçu par email, pour confirmer une inscription ou changer un mot de passe oublié. */
class CodeActivity : AppCompatActivity() {

    private lateinit var usage: UsageCode
    private lateinit var email: String
    private lateinit var tvRenvoyer: TextView

    /** Heure de la dernière demande : le serveur refuse d'envoyer deux codes en moins d'une minute. */
    private var dernierEnvoi = 0L
    private var attente: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_code)

        usage = UsageCode.valueOf(intent.getStringExtra(USAGE)!!)
        email = intent.getStringExtra(EMAIL)!!
        dernierEnvoi = savedInstanceState?.getLong(DERNIER_ENVOI) ?: SystemClock.elapsedRealtime()

        val inputCode = findViewById<EditText>(R.id.inputCode)
        val btnValider = findViewById<Button>(R.id.btnValider)
        tvRenvoyer = findViewById(R.id.tvRenvoyer)

        // Ces textes ne disent pas si l'adresse a un compte
        val titre = findViewById<TextView>(R.id.tvTitle)
        val explication = findViewById<TextView>(R.id.tvSubtitle)
        when (usage) {
            UsageCode.INSCRIPTION -> {
                titre.text = "Confirmez votre email"
                explication.text = "Entrez le code demandé pour $email. Regardez aussi vos spams.\n" +
                    "Aucun code reçu ? Vous avez peut-être déjà un compte."
            }
            UsageCode.MOT_DE_PASSE -> {
                titre.text = "Mot de passe oublié"
                explication.text = "Si $email a un compte, un code lui est envoyé. Regardez aussi vos spams."
                findViewById<View>(R.id.tvDejaCompte).visibility = View.GONE
                findViewById<TextView>(R.id.tvLoginLink).text = "Retour à la connexion"
            }
        }

        btnValider.setOnClickListener {
            btnValider.isEnabled = false
            lifecycleScope.launch {
                try {
                    SupabaseClient.comptes.verifierCode(usage, email, inputCode.text.toString())
                } catch (e: CancellationException) {
                    throw e // Écran quitté : rien à afficher
                } catch (e: Exception) {
                    afficherErreur(e, "Vérification impossible. Vérifiez votre connexion puis réessayez.")
                    journaliser("Vérification du code", e)
                } finally {
                    btnValider.isEnabled = true
                }
            }
        }

        tvRenvoyer.setOnClickListener { envoyer("Demande envoyée. Utilisez le dernier code reçu.") }
        attendreAvantRenvoi()
        // Envoyé d'ici plutôt que depuis la connexion : une rotation ne fait pas perdre l'écran du code
        if (savedInstanceState == null && intent.getBooleanExtra(ENVOYER, false)) envoyer(confirmation = null)

        findViewById<TextView>(R.id.tvLoginLink).setOnClickListener { finish() }

        // Lu ici plutôt qu'après l'appui : l'écran a pu être recréé pendant la vérification
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                SupabaseClient.comptes.suivreCode(usage).first { it }
                when (usage) {
                    UsageCode.INSCRIPTION -> startActivity(MainActivity.intentionDeLancement(this@CodeActivity))
                    UsageCode.MOT_DE_PASSE ->
                        startActivity(Intent(this@CodeActivity, ResetPasswordActivity::class.java))
                }
                finish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(DERNIER_ENVOI, dernierEnvoi)
    }

    private fun envoyer(confirmation: String?) {
        dernierEnvoi = SystemClock.elapsedRealtime()
        attendreAvantRenvoi()
        lifecycleScope.launch {
            try {
                SupabaseClient.comptes.envoyerCode(usage, email)
                if (confirmation != null) Toast.makeText(this@CodeActivity, confirmation, Toast.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                afficherErreur(e, "Envoi impossible. Vérifiez votre connexion puis réessayez.")
                journaliser("Envoi du code", e)
                dernierEnvoi -= ATTENTE_RENVOI * 1000 // Rien n'est parti : réessayer tout de suite
                attendreAvantRenvoi()
            }
        }
    }

    /** Même attente pour tous : un refus du serveur révélerait que le compte existe. */
    private fun attendreAvantRenvoi() {
        attente?.cancel()
        attente = lifecycleScope.launch {
            tvRenvoyer.isEnabled = false
            tvRenvoyer.setTextColor(ContextCompat.getColor(this@CodeActivity, R.color.text_secondary))
            while (true) {
                val ecoule = (SystemClock.elapsedRealtime() - dernierEnvoi) / 1000
                // Négatif si le téléphone a redémarré depuis
                if (ecoule !in 0 until ATTENTE_RENVOI) break
                tvRenvoyer.text = "Renvoyer le code dans ${ATTENTE_RENVOI - ecoule} s"
                delay(1000)
            }
            tvRenvoyer.text = "Renvoyer le code"
            tvRenvoyer.setTextColor(ContextCompat.getColor(this@CodeActivity, R.color.brand_blue))
            tvRenvoyer.isEnabled = true
        }
    }

    private fun afficherErreur(erreur: Exception, parDefaut: String) {
        Toast.makeText(this, messagePour(erreur, parDefaut), Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val USAGE = "usage"
        private const val EMAIL = "email"
        private const val ENVOYER = "envoyer"
        private const val DERNIER_ENVOI = "dernier_envoi"
        private const val ATTENTE_RENVOI = 60L

        /** [envoyer] : demande un code à l'ouverture. Faux si le serveur vient déjà d'en envoyer un. */
        fun intention(contexte: Context, usage: UsageCode, email: String, envoyer: Boolean): Intent =
            Intent(contexte, CodeActivity::class.java)
                .putExtra(USAGE, usage.name).putExtra(EMAIL, email).putExtra(ENVOYER, envoyer)
    }
}
