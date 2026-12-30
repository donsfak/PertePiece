package com.adam.pertepiece

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable // Nécessaire pour la recherche
import android.text.TextWatcher // Nécessaire pour la recherche
import android.view.View
import android.widget.EditText // Nécessaire pour le nouveau champ recherche
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: DeclarationAdapter
    private lateinit var ecran: View
    private lateinit var zoneMessage: View
    private lateinit var tvMessage: TextView
    private lateinit var btnReessayer: View

    private var chargement: Job? = null

    private var etatSession = EtatSession.CHARGEMENT

    /** Une session absente dès le lancement n'a pas expiré : aucun message dans ce cas. */
    private var sessionVue = false

    // Store all declarations for filtering
    private var allDeclarations: List<Declaration> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 1. Initialisation des vues
        ecran = findViewById(R.id.ecranListe)
        zoneMessage = findViewById(R.id.zoneMessage)
        tvMessage = findViewById(R.id.tvMessage)
        btnReessayer = findViewById(R.id.btnReessayer)
        recyclerView = findViewById(R.id.recyclerView)
        val fabAdd = findViewById<FloatingActionButton>(R.id.fabAdd)
        val btnProfile = findViewById<View>(R.id.btnProfile)
        val searchEditText = findViewById<EditText>(R.id.searchEditText)

        // 2. Configuration de base du RecyclerView
        adapter = DeclarationAdapter(emptyList()) { declaration ->
            val intent = Intent(this, DeclarationDetailsActivity::class.java)
            val json = Json.encodeToString(declaration)
            intent.putExtra("DECLARATION_JSON", json)
            startActivity(intent)
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        // 3. Action : Nouvelle déclaration
        fabAdd.setOnClickListener {
            val intent = Intent(this, DeclarationFormActivity::class.java)
            startActivity(intent)
        }

        // 4. Action : Profile
        btnProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            startActivity(intent)
        }

        // 5. Search Logic (CORRIGÉ : Ajout des accolades manquantes)
        searchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterList(s.toString())
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        // 6. Action : Réessayer
        btnReessayer.setOnClickListener {
            afficherMessage("Chargement...")
            fetchDeclarations()
        }

        // 7. Écran selon la session, à chaque retour ici : la liste est aussi relue après un ajout
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                SupabaseClient.comptes.suivreSession().collect { afficherSession(it) }
            }
        }
    }

    private fun afficherSession(etat: EtatSession) {
        etatSession = etat
        if (etat != EtatSession.OUVERTE) chargement?.cancel()
        if (etat == EtatSession.ABSENTE) {
            goToLogin()
            return
        }

        sessionVue = true
        ecran.visibility = View.VISIBLE
        when (etat) {
            EtatSession.OUVERTE -> fetchDeclarations()
            EtatSession.HORS_LIGNE -> afficherMessage("Pas de connexion.", reessayer = true)
            else -> annoncerChargement()
        }
    }

    private fun afficherMessage(message: String, reessayer: Boolean = false) {
        tvMessage.text = message
        btnReessayer.visibility = if (reessayer) View.VISIBLE else View.GONE
        zoneMessage.visibility = View.VISIBLE
    }

    /** Une liste déjà affichée le reste pendant sa relecture. */
    private fun annoncerChargement() {
        if (allDeclarations.isEmpty()) afficherMessage("Chargement...")
    }

    private fun filterList(query: String?) {
        if (query.isNullOrBlank()) {
            adapter.updateList(allDeclarations)
            recyclerView.visibility = if (allDeclarations.isNotEmpty()) View.VISIBLE else View.GONE
            return
        }

        val lowerQuery = query.lowercase().trim()

        val filteredList = allDeclarations.filter { declaration ->
            val docId = declaration.documentTypeId ?: 0L
            val docName = getDocName(docId).lowercase()
            val location = (declaration.incidentLocation ?: "").lowercase()

            docName.contains(lowerQuery) || location.contains(lowerQuery)
        }

        adapter.updateList(filteredList)

        // Gestion de l'affichage (Sans emptyStateView pour l'instant)
        if (filteredList.isEmpty()) {
            recyclerView.visibility = View.GONE
        } else {
            recyclerView.visibility = View.VISIBLE
        }
    }

    private fun getDocName(id: Long): String {
        return when (id) {
            1L -> "Carte Nationale d'Identité"
            2L -> "Passeport Biométrique"
            3L -> "Permis de Conduire"
            4L -> "Extrait de Naissance"
            else -> "Autre Document"
        }
    }

    private fun fetchDeclarations() {
        chargement?.cancel()
        chargement = lifecycleScope.launch {
            try {
                annoncerChargement()

                if (etatSession == EtatSession.HORS_LIGNE) {
                    // La session passe alors à OUVERTE, ce qui charge la liste
                    SupabaseClient.comptes.renouvelerSession()
                    return@launch
                }

                val userId = SupabaseClient.client.auth.currentUserOrNull()?.id ?: return@launch

                val list = SupabaseClient.client.from("declarations")
                    .select {
                        filter {
                            eq("user_id", userId)
                        }
                        order(column = "created_at", order = Order.DESCENDING)
                    }.decodeList<Declaration>()

                zoneMessage.visibility = View.GONE
                allDeclarations = list
                adapter.updateList(list)

                // Mise à jour simple de la visibilité
                if (list.isEmpty()) {
                    recyclerView.visibility = View.GONE
                } else {
                    recyclerView.visibility = View.VISIBLE
                }

            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                afficherMessage(
                    if (estPanneReseau(e)) "Pas de connexion." else "Chargement impossible pour le moment.",
                    reessayer = true
                )
                journaliser("Chargement des déclarations", e)
            }
        }
    }

    private fun goToLogin() {
        if (sessionVue) {
            Toast.makeText(applicationContext, "Votre session a expiré. Reconnectez-vous.", Toast.LENGTH_LONG).show()
        }
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }

    companion object {
        /** Repart de cet écran, sans retour possible aux précédents. */
        fun intentionDeLancement(contexte: Context): Intent =
            // Même intention que l'icône de l'app : sinon, l'icône empilerait un second écran sur celui-ci
            Intent.makeMainActivity(ComponentName(contexte, MainActivity::class.java))
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
