# PertePiece

Application **Android (Kotlin)** pour déclarer la perte d'une pièce d'identité et suivre sa déclaration. Les comptes et les déclarations sont stockés dans **Supabase**.

## Fonctionnalités

- Inscription, connexion, mot de passe oublié et réinitialisation.
- Formulaire de déclaration par type de document.
- Liste des déclarations avec leur statut, et page de détail.
- Profil utilisateur.

## Lancer le projet

1. Ouvrir le dossier dans **Android Studio**.
2. Renseigner l'URL du projet Supabase et sa clé publique (`anon`) dans `SupabaseClient.kt`. Ne jamais y mettre la clé `service_role`.
3. Sélectionner un appareil puis cliquer sur **Run ▶**.

## Structure

| Fichier | Rôle |
|---|---|
| `LoginActivity`, `SignUpActivity`, `ForgotPasswordActivity`, `ResetPasswordActivity` | Comptes |
| `MainActivity`, `DeclarationAdapter` | Liste des déclarations |
| `DeclarationFormActivity`, `DocumentType` | Nouvelle déclaration |
| `DeclarationDetailsActivity` | Détail d'une déclaration |
| `ProfileActivity`, `Profile` | Profil |
| `SupabaseClient` | Connexion à Supabase |
