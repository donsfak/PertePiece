# PertePiece

Application **Android (Kotlin)** pour déclarer la perte d'une pièce d'identité et suivre sa déclaration. Les comptes et les déclarations sont stockés dans **Supabase**.

## Fonctionnalités

- Inscription, connexion, mot de passe oublié et réinitialisation.
- Formulaire de déclaration par type de document, avec une photo facultative.
- Photos privées : réduites et débarrassées de leurs métadonnées (dont le GPS) avant l'envoi, visibles seulement par leur auteur et l'admin.
- Liste des déclarations avec leur statut, et page de détail.
- Profil utilisateur.

## Lancer le projet

1. Ouvrir le dossier dans **Android Studio**.
2. Renseigner l'URL du projet Supabase et sa clé publique (`anon`) dans `SupabaseClient.kt`. Ne jamais y mettre la clé `service_role`.
3. Sélectionner un appareil puis cliquer sur **Run ▶**.

Le dashboard (`pertepiece-admin/`) n'accepte que les comptes `ADMIN` et ne crée aucun compte : s'inscrire dans l'app, puis passer `profiles.role` à `ADMIN` en SQL.

## Structure

| Fichier | Rôle |
|---|---|
| `LoginActivity`, `SignUpActivity`, `ForgotPasswordActivity`, `ResetPasswordActivity` | Comptes |
| `MainActivity`, `DeclarationAdapter` | Liste des déclarations |
| `DeclarationFormActivity`, `DocumentType` | Nouvelle déclaration |
| `PreparationPhoto`, `PhotosDeclarations`, `LienPhotoInterceptor` | Préparation, envoi et affichage des photos |
| `DepotDeclarations` | Enregistrement et suppression d'une déclaration avec sa photo |
| `DeclarationDetailsActivity` | Détail d'une déclaration |
| `ProfileActivity`, `Profile` | Profil |
| `SupabaseClient` | Connexion à Supabase |
