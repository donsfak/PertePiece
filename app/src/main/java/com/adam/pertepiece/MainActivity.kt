package com.adam.pertepiece

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
    private lateinit var defilement: NestedScrollView
    private lateinit var enTeteListe: View
    private lateinit var btnRecherche: ImageButton
    private lateinit var searchEditText: EditText

    private var chargement: Job? = null

    private var etatSession = EtatSession.CHARGEMENT

    /** Une session absente dès le lancement n'a pas expiré : aucun message dans ce cas. */
    private var sessionVue = false

    private val accueil = EtatAccueil()

    private val ouverture = OuvertureUnique(this)

    /** Gardé à la rotation, comme le texte du champ : une recherche active ne doit jamais être cachée. */
    private var rechercheOuverte = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ecarterDesBarres(findViewById(R.id.panneau))

        // 1. Initialisation des vues
        ecran = findViewById(R.id.ecranListe)
        zoneMessage = findViewById(R.id.zoneMessage)
        tvMessage = findViewById(R.id.tvMessage)
        btnReessayer = findViewById(R.id.btnReessayer)
        recyclerView = findViewById(R.id.recyclerView)
        defilement = findViewById(R.id.defilement)
        enTeteListe = findViewById(R.id.enTeteListe)
        btnRecherche = findViewById(R.id.btnRecherche)
        searchEditText = findViewById(R.id.searchEditText)
        val btnDeclarer = findViewById<View>(R.id.btnDeclarer)
        val btnProfile = findViewById<View>(R.id.btnProfile)

        // 2. Configuration de base du RecyclerView
        adapter = DeclarationAdapter(emptyList()) { declaration ->
            val intent = Intent(this, DeclarationDetailsActivity::class.java)
            val json = Json.encodeToString(declaration)
            intent.putExtra("DECLARATION_JSON", json)
            ouverture.ouvrir { startActivity(intent) }
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
        // Avant Android 9, elle prendrait le focus et la page défilerait jusqu'à elle
        recyclerView.isFocusableInTouchMode = false

        // 3. Action : Nouvelle déclaration
        btnDeclarer.setOnClickListener {
            val intent = Intent(this, DeclarationFormActivity::class.java)
            ouverture.ouvrir { startActivity(intent) }
        }

        // 4. Action : Profile
        btnProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            ouverture.ouvrir { startActivity(intent) }
        }

        // 5. Recherche
        montrerRecherche(savedInstanceState?.getBoolean(RECHERCHE_OUVERTE) == true)
        btnRecherche.setOnClickListener { if (rechercheOuverte) fermerRecherche() else ouvrirRecherche() }
        searchEditText.doOnTextChanged { texte, _, _, _ ->
            accueil.recherche = texte.toString()
            afficherLignes()
        }
        // Le clavier réduit la page : sur un petit écran, le gros bouton couvrirait alors les résultats
        val panneau = findViewById<View>(R.id.panneau)
        ecran.addOnLayoutChangeListener { _, _, haut, _, bas, _, ancienHaut, _, ancienBas ->
            if (bas - haut != ancienBas - ancienHaut) ecran.post {
                val clavierOuvert = ViewCompat.getRootWindowInsets(ecran)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                panneau.isVisible = !clavierOuvert
                if (clavierOuvert) monterLaRecherche()
            }
        }

        // 6. Action : Réessayer
        btnReessayer.setOnClickListener {
            afficherMessage("Chargement...")
            fetchDeclarations()
        }

        // 7. Nom du citoyen, lu sur le téléphone
        lifecycleScope.launch {
            val nom = SupabaseClient.comptes.utilisateur()?.nomComplet ?: return@launch
            findViewById<TextView>(R.id.tvBonjour).text = "Bonjour $nom"
        }

        // 8. Écran selon la session, à chaque retour ici : la liste est aussi relue après un ajout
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
        // Le message défile avec la page : en paysage ou en bas de la liste, « Réessayer » serait hors de l'écran
        if (reessayer) zoneMessage.doOnLayout { zone ->
            zone.post { zone.requestRectangleOnScreen(Rect(0, 0, zone.width, zone.height)) }
        }
    }

    /** Une liste déjà affichée le reste pendant sa relecture. */
    private fun annoncerChargement() {
        if (accueil.lignes.isNullOrEmpty()) afficherMessage("Chargement...")
    }

    private fun afficherLignes() {
        val visibles = accueil.visibles
        adapter.updateList(visibles)

        val aucuneDeclaration = accueil.lignes?.isEmpty() == true
        enTeteListe.isVisible = !aucuneDeclaration
        searchEditText.isVisible = rechercheOuverte && !aucuneDeclaration
        findViewById<View>(R.id.tvAucunResultat).isVisible = !accueil.lignes.isNullOrEmpty() && visibles.isEmpty()
    }

    private fun montrerRecherche(ouverte: Boolean) {
        rechercheOuverte = ouverte
        searchEditText.isVisible = ouverte
        btnRecherche.setImageResource(if (ouverte) R.drawable.ic_fermer else R.drawable.ic_recherche)
        btnRecherche.contentDescription = if (ouverte) "Fermer la recherche" else "Rechercher"
    }

    private fun ouvrirRecherche() {
        montrerRecherche(true)
        searchEditText.requestFocus()
        WindowCompat.getInsetsController(window, searchEditText).show(WindowInsetsCompat.Type.ime())
        monterLaRecherche()
    }

    private fun fermerRecherche() {
        WindowCompat.getInsetsController(window, searchEditText).hide(WindowInsetsCompat.Type.ime())
        searchEditText.setText("")
        montrerRecherche(false)
    }

    private fun monterLaRecherche() {
        defilement.post { defilement.smoothScrollTo(0, enTeteListe.top) }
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
                accueil.charger(list)
                afficherLignes()
                afficherTitre(ecran, accueil.titre)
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(RECHERCHE_OUVERTE, rechercheOuverte)
    }

    private fun goToLogin() {
        if (sessionVue) {
            Toast.makeText(applicationContext, "Votre session a expiré. Reconnectez-vous.", Toast.LENGTH_LONG).show()
        }
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }

    companion object {
        private const val RECHERCHE_OUVERTE = "recherche_ouverte"

        /** Repart de cet écran, sans retour possible aux précédents. */
        fun intentionDeLancement(contexte: Context): Intent =
            // Même intention que l'icône de l'app : sinon, l'icône empilerait un second écran sur celui-ci
            Intent.makeMainActivity(ComponentName(contexte, MainActivity::class.java))
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

/** « est bien reçue. » tient sur une ligne : 6,9 fois la taille du texte, même agrandi. */
private const val LARGEUR_TITRE = 6.9f

/** Le haut de l'accueil, dans [ecran]. Le dessin est celui de la pièce, sinon les pièces ensemble sous le titre. */
internal fun afficherTitre(ecran: View, titre: TitreAccueil?) {
    val tvPiece = ecran.findViewById<TextView>(R.id.tvPiece)
    val tvTitre = ecran.findViewById<TextView>(R.id.tvTitre)
    val dessinPiece = ecran.findViewById<ImageView>(R.id.dessinPiece)
    val dessin = titre?.piece?.dessin

    ecran.findViewById<View>(R.id.blocTitre).isVisible = titre != null
    tvPiece.isVisible = titre?.piece != null
    tvPiece.text = titre?.piece?.nom
    tvTitre.text = titre?.titre
    tvTitre.maxWidth = if (dessin != null) (tvTitre.textSize * LARGEUR_TITRE).toInt() else Int.MAX_VALUE

    dessinPiece.isVisible = dessin != null
    if (dessin != null) dessinPiece.setImageResource(dessin)
    ecran.findViewById<View>(R.id.dessinPieces).isVisible = dessin == null
}
