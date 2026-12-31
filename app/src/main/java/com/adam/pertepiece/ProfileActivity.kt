package com.adam.pertepiece

import android.content.Intent
import android.os.Bundle
import android.view.View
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

        ecarterDesBarres(findViewById(R.id.panneau))

        // 1. Initialisation des vues
        val btnRetour = findViewById<ImageButton>(R.id.btnRetour)
        val btnPolitique = findViewById<View>(R.id.btnPolitique)
        val btnLogout = findViewById<Button>(R.id.btnLogout)
        val tvInitiales = findViewById<TextView>(R.id.tvInitiales)
        val tvUserName = findViewById<TextView>(R.id.tvUserName)
        val tvUserEmail = findViewById<TextView>(R.id.tvUserEmail)

        // 2. Actions : retour et politique
        btnRetour.setOnClickListener {
            finish()
        }
        btnPolitique.setOnClickListener {
            startActivity(Intent(this, PolitiqueActivity::class.java))
        }

        // 3. Charger les infos de l'utilisateur connecté
        lifecycleScope.launch {
            val user = SupabaseClient.comptes.utilisateur() ?: return@launch
            tvUserEmail.text = user.email ?: "Email inconnu"

            // Sans nom, le début de l'email
            val nom = user.nomComplet
                ?: user.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
                ?: "Utilisateur"
            tvUserName.text = nom
            tvInitiales.text = initiales(nom)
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
        // La réponse peut prendre plusieurs secondes : ni second appui, ni retour à la liste, ni autre
        // écran : l'app attendrait sa fermeture pour revenir à la connexion
        listOf(R.id.btnLogout, R.id.btnRetour, R.id.btnPolitique).forEach { findViewById<View>(it).isEnabled = false }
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
