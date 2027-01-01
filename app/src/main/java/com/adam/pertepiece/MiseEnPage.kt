package com.adam.pertepiece

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * À partir d'Android 15, l'écran passe sous les barres du système et sous le clavier. Écarte le contenu,
 * et prolonge l'en-tête sous la barre du haut, dans sa couleur [haut], et [panneau] sous celle du bas.
 * Avant, Android le fait lui-même.
 */
fun AppCompatActivity.ecarterDesBarres(panneau: View, @ColorRes haut: Int = R.color.marque) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return

    val contenu = findViewById<View>(android.R.id.content)
    val basDuPanneau = panneau.paddingBottom
    val fond = LayerDrawable(arrayOf(ColorDrawable(Color.WHITE), ColorDrawable(ContextCompat.getColor(this, haut))))
    fond.setLayerGravity(1, Gravity.TOP)
    contenu.background = fond
    ViewCompat.setOnApplyWindowInsetsListener(contenu) { _, marges ->
        val barres = marges.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val clavier = marges.getInsets(WindowInsetsCompat.Type.ime()).bottom
        // La hauteur de la page diminue vraiment : Android fait alors défiler jusqu'au champ en cours de saisie
        contenu.setPadding(barres.left, barres.top, barres.right, clavier)
        fond.setLayerHeight(1, barres.top)
        panneau.updatePadding(bottom = basDuPanneau + if (clavier == 0) barres.bottom else 0)
        WindowInsetsCompat.CONSUMED
    }
}

/**
 * Change la couleur de la barre du haut, donnée à [ecarterDesBarres]. [iconesFoncees] : l'heure et la batterie doivent
 * rester lisibles sur une couleur claire.
 */
@Suppress("DEPRECATION") // Sans effet à partir d'Android 15, où le fond de la page passe sous la barre
fun AppCompatActivity.colorerLeHaut(@ColorInt couleur: Int, iconesFoncees: Boolean) {
    window.statusBarColor = couleur
    val fond = findViewById<View>(android.R.id.content).background as? LayerDrawable
    (fond?.getDrawable(1) as? ColorDrawable)?.color = couleur
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = iconesFoncees
}

/** Pour un texte que le lecteur d'écran annonce de lui-même : le réécrire à l'identique le ferait répéter. */
fun TextView.ecrire(texte: String) {
    if (text.toString() != texte) text = texte
}

/**
 * Ajoute un lien à la fin du texte. Il passe à la ligne avec lui sur un petit écran.
 * Toute la vue réagit : un vrai lien dans un texte ne répond que sur ses lettres, trop petites pour le doigt.
 */
fun TextView.ajouterLien(lien: String, souligne: Boolean = false, action: () -> Unit) {
    val couleur = ContextCompat.getColor(context, R.color.marque)
    val gras = ResourcesCompat.getFont(context, R.font.figtree_bold) ?: Typeface.DEFAULT_BOLD
    val apparence = object : MetricAffectingSpan() {
        override fun updateMeasureState(texte: TextPaint) {
            texte.typeface = gras
        }

        override fun updateDrawState(texte: TextPaint) {
            texte.typeface = gras
            texte.color = couleur
            texte.isUnderlineText = souligne
        }
    }
    text = SpannableStringBuilder(text).append(" ").append(lien, apparence, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    setOnClickListener { action() }
}
