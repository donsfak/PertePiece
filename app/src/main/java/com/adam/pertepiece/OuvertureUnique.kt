package com.adam.pertepiece

import android.content.ActivityNotFoundException
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Un double appui ouvrirait deux écrans : pour le formulaire, deux ids, donc deux déclarations possibles. Après un
 * appel à [ouvrir], les suivants sont ignorés jusqu'au retour à [ecran]. FLAG_ACTIVITY_SINGLE_TOP ne suffit pas : Android
 * l'ignore tant que le premier écran n'est pas prêt.
 */
class OuvertureUnique(ecran: AppCompatActivity) {

    private var enCours = false

    init {
        ecran.lifecycle.addObserver(LifecycleEventObserver { _, etape -> if (etape == Lifecycle.Event.ON_RESUME) enCours = false })
    }

    fun ouvrir(faire: () -> Unit) {
        if (enCours) return
        enCours = true
        try {
            faire()
        } catch (e: ActivityNotFoundException) {
            enCours = false // Rien ne s'est ouvert : l'écran n'est pas quitté, donc il n'y aura pas de retour
            throw e
        }
    }
}
