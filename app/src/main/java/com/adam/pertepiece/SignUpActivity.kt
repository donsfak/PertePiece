package com.adam.pertepiece

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class SignUpActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sign_up)

        val inputName = findViewById<EditText>(R.id.inputName)
        val inputEmail = findViewById<EditText>(R.id.inputEmail)
        val inputPassword = findViewById<EditText>(R.id.inputPassword)
        val cbPolicy = findViewById<CheckBox>(R.id.cbPolicy)
        val btnSignUp = findViewById<Button>(R.id.btnSignUp)
        val tvLoginLink = findViewById<TextView>(R.id.tvLoginLink)

        btnSignUp.setOnClickListener {
            val name = inputName.text.toString()
            val email = inputEmail.text.toString()
            val pwd = inputPassword.text.toString()

            if (!cbPolicy.isChecked) {
                Toast.makeText(this, "Veuillez accepter la politique de confidentialité.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (name.isBlank() || email.isBlank() || pwd.isBlank()) {
                Toast.makeText(this, "Tous les champs sont obligatoires.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnSignUp.isEnabled = false // Un second appui serait refusé et cacherait la réussite du premier
            lifecycleScope.launch {
                try {
                    when (SupabaseClient.comptes.inscrire(name, email, pwd)) {
                        SuiteInscription.SESSION_OUVERTE ->
                            startActivity(MainActivity.intentionDeLancement(this@SignUpActivity))
                        // Même suite si l'email a déjà un compte
                        SuiteInscription.CODE_A_SAISIR ->
                            startActivity(
                                CodeActivity.intention(this@SignUpActivity, UsageCode.INSCRIPTION, email, envoyer = false)
                            )
                        SuiteInscription.SE_CONNECTER ->
                            Toast.makeText(
                                this@SignUpActivity,
                                "Si vous avez déjà un compte, connectez-vous.",
                                Toast.LENGTH_LONG
                            ).show()
                    }
                    finish() // Le retour mène au login

                } catch (e: CancellationException) {
                    throw e // Écran quitté : rien à afficher
                } catch (e: Exception) {
                    val message = messagePour(e, "Inscription impossible. Vérifiez votre connexion puis réessayez.")
                    Toast.makeText(this@SignUpActivity, message, Toast.LENGTH_LONG).show()
                    journaliser("Inscription", e)
                } finally {
                    btnSignUp.isEnabled = true
                }
            }
        }

        tvLoginLink.setOnClickListener {
            finish()
        }
    }
}