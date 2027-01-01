# PertePiece

Application **Android (Kotlin)** pour déclarer la perte d'une pièce d'identité et suivre sa déclaration. Les comptes et les déclarations sont stockés dans **Supabase**.

## Fonctionnalités

- Inscription, connexion et mot de passe oublié, avec un code reçu par email.
- Formulaire de déclaration par type de document, avec une photo facultative.
- Photos privées : réduites et débarrassées de leurs métadonnées (dont le GPS) avant l'envoi, visibles seulement par leur auteur et l'admin.
- Suivi de chaque déclaration : en attente, en traitement, validée, rejetée (avec le motif) ou retrouvé.
- Une déclaration prise en charge n'est plus modifiable. Marquer sa pièce comme retrouvée reste toujours possible.
- Dashboard admin : prise en charge, validation, rejet motivé, reprise en cas d'erreur.
- Profil utilisateur.

Ces règles sont garanties par la base (RLS et trigger), pas seulement par les interfaces, et testées avec un citoyen, un admin et un visiteur.

## Captures

Données fictives.

| Suivi des déclarations | Motif d'un rejet |
|---|---|
| <img src="docs/captures/app-liste.png" width="270" alt="Accueil de l'app : l'état du dossier, puis la liste des déclarations, une par statut"> | <img src="docs/captures/app-rejet.png" width="270" alt="Dossier d'une déclaration rejetée : le motif écrit par l'agent, et « Faire une nouvelle déclaration »"> |

![Tableau des déclarations dans le dashboard, avec les actions possibles selon le statut](docs/captures/dashboard-declarations.jpg)

![Fenêtre de rejet du dashboard, avec un motif obligatoire](docs/captures/dashboard-rejet.jpg)

## Lancer le projet

1. Ouvrir le dossier dans **Android Studio**.
2. Renseigner l'URL du projet Supabase et sa clé publique (`anon`) dans `SupabaseClient.kt`. Ne jamais y mettre la clé `service_role`.
3. Sélectionner un appareil puis cliquer sur **Run ▶**.

Le dashboard (`pertepiece-admin/`) n'accepte que les comptes `ADMIN` et ne crée aucun compte : s'inscrire dans l'app, puis passer `profiles.role` à `ADMIN` en SQL.

## Structure

| Fichier | Rôle |
|---|---|
| `LoginActivity`, `SignUpActivity`, `CodeActivity`, `ResetPasswordActivity` | Écrans du compte |
| `PolitiqueActivity` | Politique de confidentialité, lisible sans réseau |
| `MiseEnPage` | Marges du système et liens dans un texte, pour les écrans de la refonte |
| `Comptes` | Connexion, inscription, mot de passe et déconnexion |
| `GardeRenouvellement` | Empêche une session fermée hors ligne de revenir |
| `MainActivity`, `DeclarationAdapter` | Écran de lancement : liste des déclarations, ou connexion sans session |
| `Accueil` | Titre de l'accueil, contenu d'une ligne et recherche |
| `TypePiece` | Nom et dessins de chaque type de pièce |
| `DeclarationFormActivity` | Formulaire, en création et en modification |
| `Formulaire`, `EtatFormulaire` | Champs obligatoires et saisie changée ; photo choisie et envoi en cours, gardés si Android recrée l'écran |
| `PreparationPhoto`, `PhotosDeclarations`, `LienPhotoInterceptor` | Préparation, envoi et affichage des photos |
| `DepotDeclarations` | Enregistrement et suppression d'une déclaration avec sa photo |
| `DeclarationDetailsActivity`, `PhotoActivity` | Dossier d'une déclaration, et sa photo en plein écran |
| `Dossier`, `EtatDossier` | Titre, étapes et boutons selon le statut ; action en cours et dernière version lue, gardées si Android recrée l'écran |
| `OuvertureUnique` | Empêche un double appui d'ouvrir deux écrans |
| `StatutDeclaration` | Libellé, phrase et actions permises pour chaque statut |
| `ProfileActivity`, `Profile` | Profil, nom et initiales |
| `SupabaseClient` | Connexion à Supabase |

Le design suit [`docs/design/DESIGN.md`](docs/design/DESIGN.md). La police Figtree est incluse avec sa licence OFL (`app/src/main/assets/licences/`).
