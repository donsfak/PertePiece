# PertePiece

Déclaration de perte de pièce administrative en Côte d'Ivoire. Ancien projet de licence repris comme pièce de portfolio.

- `app/` : app Android du citoyen (Kotlin, vues XML). C'est le cœur du projet.
- `pertepiece-admin/` : dashboard admin (React, Vite).
- Les deux partagent une seule base Supabase : un changement de table, de statut ou de stockage se vérifie des deux côtés.

## Commandes

Android, depuis la racine (`ANDROID_HOME` doit pointer vers le SDK) :

- Tests : `./gradlew testDebugUnitTest`
- Tests sur émulateur (traitement des photos) : `./gradlew connectedDebugAndroidTest`
- Build : `./gradlew assembleDebug`
- Analyse : `./gradlew lintDebug`

Dashboard, depuis `pertepiece-admin/`, avec Node 22.12 ou plus (Vite 7 ne prend pas en charge Node 18) :

- Installation : `npm ci`
- Analyse : `npm run lint`
- Tests : `npm test`
- Build : `npm run build`

Base de données, depuis la racine (Docker requis) :

- Tests : `./supabase/tests/lancer.sh`, dans un PostgreSQL jetable

## CI

- `.github/workflows/ci.yml` lance les commandes ci-dessus sur chaque PR et sur `main`. Si une commande change ici, change-la aussi là-bas.
- Une PR n'est prête que si la CI est verte. Si elle est rouge, lis les logs et corrige la cause : ni test ignoré, ni `continue-on-error`.

## Base de données

- Ne modifie jamais la base toi-même. Tout changement est un nouveau fichier SQL dans `supabase/migrations/`, testé, que l'utilisateur lance dans Supabase > SQL Editor.
- Ne modifie pas une migration déjà lancée : ajoutes-en une autre.
- Toute nouvelle table a le RLS actif. Un citoyen ne lit que ses propres données ; l'admin est reconnu par `public.is_admin()`.
- L'inscription donne toujours le rôle `CITOYEN`. Le rôle `ADMIN` se donne en SQL, jamais depuis une interface.
- Statuts d'une déclaration (type `declaration_status`) : `EN_ATTENTE`, `EN_TRAITEMENT`, `VALIDEE`, `REJETEE`, `RETROUVE`. N'en utilise aucun autre.
- Le citoyen crée en `EN_ATTENTE` et peut toujours marquer `RETROUVE`. Seul l'admin donne `EN_TRAITEMENT`, `VALIDEE` et `REJETEE`.
- Changements permis à l'admin : `EN_ATTENTE` → `EN_TRAITEMENT` → `VALIDEE` ou `REJETEE`, retour de ces deux-là à `EN_TRAITEMENT`, et `RETROUVE` depuis tous. `RETROUVE` est définitif, et rien ne revient à `EN_ATTENTE`.
- Le citoyen modifie le contenu et la photo en `EN_ATTENTE` seulement, et supprime en `EN_ATTENTE` ou `RETROUVE`. L'admin ne modifie que `status` et `admin_comment`.
- `admin_comment` est le motif du rejet, lu par le citoyen : obligatoire pour `REJETEE`, 500 caractères au plus, modifié seulement avec le statut.
- À la création par un utilisateur connecté, la base fixe elle-même `created_at` et `updated_at`.
- Ces règles sont dans le trigger `controler_declaration`. `StatutDeclaration.kt` et `statuts.js` ne font que les refléter : change les trois ensemble, avec `supabase/tests/statuts.sql`.
- Le bucket `declarations` est privé : enregistre le chemin de la photo et affiche-la avec un lien temporaire, jamais avec `publicUrl`.
- Une photo est rangée dans `<id du citoyen>/<uuid>.jpg`. Elle est effacée avant sa déclaration, et l'archive n'en garde pas le chemin.

## Dépendances

- Les modules Supabase Android suivent la version du BOM (2.6.1), sans version individuelle, avec Ktor 2.3.12. Un mélange compile, mais envoie les photos sans la session. `SessionSupabaseTest` le détecte.

## Règles

- Jamais de clé `service_role` dans le code. La clé `anon` peut y être : la sécurité repose sur les règles RLS.
- Aucune vraie pièce d'identité ni donnée personnelle dans les tests, captures, logs ou exemples.
- Ne teste pas avec la base réelle : utilise un faux serveur ou `ktor-client-mock`.
- Un document produit par l'app porte la mention « document non officiel ».
- Interface et messages d'erreur en français, compréhensibles par un citoyen.
- Tout changement visible à l'écran met à jour les captures du README dans la même PR.
- Une branche et une PR par sujet, avec les skills `verify` et `livrer`. L'utilisateur fusionne lui-même.
- Aucune mention d'un assistant IA dans les commits et les PR.
