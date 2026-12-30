package com.adam.pertepiece

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity

/** La politique de confidentialité. Tout le texte est dans l'app : elle se lit sans réseau et sans compte. */
class PolitiqueActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_politique)
        ecarterDesBarres(findViewById(R.id.panneau))

        findViewById<View>(R.id.btnRetour).setOnClickListener { finish() }
    }
}
