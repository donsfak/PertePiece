# Refonte du design de PertePiece

Référence validée. `images/` montre le résultat attendu, `sources/` donne les mesures, couleurs et dessins SVG exacts (HTML, à lire seulement : il ne s'exécute pas seul).

En cas de différence, l'ordre est : ce fichier, puis `sources/`, puis `images/`.

Les images sont antérieures à deux corrections : le bord des champs (`#7C84AE`, contraste de 3,6 au lieu de 1,6) et la phrase de la politique sur ce que gardent les agents.

## Principe

Une personne qui a perdu une pièce est stressée. Chaque écran répond d'abord à deux questions : où en est mon dossier, et dois-je faire quelque chose ?

## Couleurs

| Rôle | Clair | Sombre (dashboard) |
|---|---|---|
| Marque, gros boutons | `#2438C9`, texte blanc | `#4056EE`, texte blanc |
| Bouton rond sur fond bleu | `#4B60EE` | |
| Repère (étape en cours, pièce choisie) | `#FFC93C`, texte `#14183A` | `#FFC93C`, texte `#14183A` |
| Fond | `#FFFFFF` | `#0F1330` |
| Menu du dashboard | `#2438C9` | `#1A2591` |
| Fond doux | `#EEF0FA` | `#262C58` |
| Texte | `#14183A` | `#F1F3FF` |
| Texte secondaire | `#3C4266` | `#C2C8EE` |
| Bord des champs | `#7C84AE` | `#6670B8` |
| Erreur, déconnexion | `#B3261E` | `#FFD9D3` sur `#5C1F1B` |

Le jaune n'est jamais la couleur d'un gros bouton.

### Pièces

| Pièce | Couleur | Texte dessus |
|---|---|---|
| Carte d'identité | `#FF9A2E` | `#2B1500` |
| Passeport | `#7A1F3D` | blanc |
| Permis de conduire | `#FF9DB6` | `#3D0A1B` |
| Extrait de naissance | `#006A70` | blanc |
| Autre pièce | `#E4E2EC` | `#14183A` |

La couleur suit la pièce : vignette de la liste, choix du formulaire, haut du dossier. Les dessins restent génériques : ni armoiries, ni emblème, ni copie d'un vrai document.

### Statuts

| Statut | Fond | Texte | Phrase dans la liste |
|---|---|---|---|
| EN_ATTENTE | `#FFF0C2` | `#6B4700` | Bien reçue, en attente |
| EN_TRAITEMENT | `#E1E5FF` | `#2438C9` | Un agent l'examine |
| VALIDEE | `#D6F5E3` | `#0B5A31` | Validée |
| REJETEE | `#FFE1DC` | `#8F1D16` | Rejetée, à refaire |
| RETROUVE | `#EEF0FA` | `#3C4266` | Retrouvée |

Le statut est toujours écrit, jamais donné par la couleur seule.

## Typographie et formes

- Figtree (licence OFL), incluse dans l'app et le dashboard avec sa licence. Aucun chargement depuis Google.
- Titres 800, sous-titres 700, texte 400. Texte courant 16 à 17 sp, rien sous 14 sp.
- Gros bouton : 58 dp de haut, arrondi complet. Champ : 56 dp, arrondi 16 dp. Panneau blanc : arrondi 28 dp en haut.
- Toute zone tactile fait au moins 48 dp, même si le dessin est plus petit.

## Écrans dessinés

| Image | Écran |
|---|---|
| `connexion`, `inscription`, `code` | Compte |
| `accueil` | Liste des déclarations |
| `formulaire` | Nouvelle déclaration |
| `detail-en-traitement`, `detail-rejetee` | Dossier |
| `profil`, `politique` | Profil et confidentialité |
| `dashboard`, `dashboard-dossier`, `dashboard-sombre` | Espace des agents |

## Écrans et états non dessinés

- **Phrase de l'accueil**, d'après la première situation trouvée : une rejetée (« Votre passeport est à refaire. »), une en traitement (« Votre passeport est en cours d'examen. »), une en attente (« Votre passeport est bien reçu. »), sinon « Tout est à jour. ». Accorde le texte avec la pièce (votre carte d'identité est bien reçue).
- **Bonjour** : le nom complet du profil. Ne devine pas le prénom.
- **Liste vide** : dessin des pièces, « Vous n'avez aucune déclaration. », et le gros bouton.
- **Hors ligne et chargement** : garde les messages et « Réessayer » actuels, dans le nouveau style, au-dessus de la liste.
- **Recherche** : le bouton rond ouvre le champ sur place.
- **Dossier en attente** : « Votre déclaration est bien reçue », avec « Modifier », « Je l'ai retrouvé » et « Supprimer ».
- **Dossier validé** : « Votre déclaration est validée », les trois étapes remplies, et le rappel que ce n'est pas un document officiel.
- **Dossier retrouvé** : « Bonne nouvelle, vous l'avez retrouvé », avec « Supprimer ».
- **Sans photo** : aucune zone vide, la description prend toute la largeur.
- **Modification** : le même formulaire, rempli, avec « Enregistrer ».
- **Nouveau mot de passe** : comme l'inscription, avec deux champs.
- **Faire une nouvelle déclaration** (dossier rejeté) : ouvre le formulaire avec la pièce, la date, le lieu et la description repris, mais sans la photo. Le dossier rejeté ne change pas.

## Dashboard

- Toutes les fonctions actuelles restent : recherche, export PDF, utilisateurs, audit, paramètres, suppression, notifications, actualisation chaque minute.
- La **carte des incidents reste**, dans la page Rapports.
- Le **mode sombre reste**, sur toutes les pages.
- « Mettre en traitement » s'affiche pour une déclaration en attente. « Valider » et « Rejeter » seulement pour une déclaration en traitement, comme la base l'impose.
- Le dossier garde le comportement de la fenêtre actuelle : zoom, clavier, lien de photo expiré, focus.

## Limites

- Les règles de la base, `Comptes`, `DepotDeclarations` et les tests ne changent pas : c'est une refonte visuelle.
- L'app reste en vues XML. Pas de passage à Compose.
- Données fictives dans toutes les captures.

## Étapes, une PR chacune

1. Bases et compte : couleurs, police, dessins, boutons, puis connexion, inscription, code, nouveau mot de passe et politique de confidentialité.
2. Accueil et profil.
3. Formulaire, en création et en modification.
4. Dossier, pour les cinq statuts, et « Faire une nouvelle déclaration ».
5. Dashboard : liste et dossier.
6. Dashboard : autres pages, carte et mode sombre partout.
7. README : captures avant et après. L'état d'avant se retrouve dans Git.

## Vérification de chaque PR

- Comparer une capture de l'écran réel avec l'image de référence.
- Petit écran (320 dp), police agrandie à 130 %, textes longs, clavier ouvert.
- Lecteur d'écran : chaque bouton à icône a une description.
- Contraste d'au moins 4,5 pour le texte.
- Tests, lint, build et CI verts.
