package com.adam.pertepiece

import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import kotlinx.coroutines.launch

class ProfileActivity : AppCompatActivity() {

    private var deconnexionDemandee = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        // 1. Initialisation des vues (Avec les nouveaux IDs du design Pro)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnLogout = findViewById<Button>(R.id.btnLogout)
        val tvUserName = findViewById<TextView>(R.id.tvUserName)
        val tvUserEmail = findViewById<TextView>(R.id.tvUserEmail)

        // (Optionnel) Si tu veux gérer l'avatar plus tard
        // val imgAvatar = findViewById<ImageView>(R.id.imgAvatar)

        // 2. Action : Retour
        btnBack.setOnClickListener {
            finish()
        }

        // 3. Charger les infos de l'utilisateur connecté
        lifecycleScope.launch {
            val user = SupabaseClient.comptes.utilisateur() ?: return@launch
            tvUserEmail.text = user.email ?: "Email inconnu"

            // On essaie de récupérer le nom depuis les métadonnées, sinon on met "Utilisateur"
            // Note: Cela dépend de comment tu as géré l'inscription.
            // Si tu n'as pas de métadonnées, on peut afficher la partie gauche de l'email.
            val name = user.userMetadata?.get("full_name")?.toString()?.removeSurrounding("\"")

            if (!name.isNullOrBlank()) {
                tvUserName.text = name
            } else {
                // Astuce : Utiliser le début de l'email comme nom par défaut
                tvUserName.text = user.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() } ?: "Utilisateur"
            }
        }

        // 4. Action : Déconnexion
        btnLogout.setOnClickListener { seDeconnecter() }
        // Écran recréé pendant une déconnexion (rotation) : la terminer
        if (savedInstanceState?.getBoolean(DECONNEXION_DEMANDEE) == true) seDeconnecter()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(DECONNEXION_DEMANDEE, deconnexionDemandee)
    }

    private fun seDeconnecter() {
        deconnexionDemandee = true
        // La réponse peut prendre plusieurs secondes : ni second appui, ni retour à la liste
        findViewById<Button>(R.id.btnLogout).isEnabled = false
        findViewById<ImageButton>(R.id.btnBack).isEnabled = false
        onBackPressedDispatcher.addCallback(this) { }

        lifecycleScope.launch {
            SupabaseClient.comptes.deconnecter()
            // Android peut refuser d'ouvrir un écran quand l'app est en arrière-plan
            withResumed {
                // MainActivity ouvre l'écran de connexion
                startActivity(MainActivity.intentionDeLancement(this@ProfileActivity))
            }
        }
    }

    private companion object {
        const val DECONNEXION_DEMANDEE = "deconnexion_demandee"
    }
}
