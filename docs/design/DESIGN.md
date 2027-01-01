# Refonte du design de PertePiece

Référence validée. `images/` montre le résultat attendu, `sources/` donne les mesures, couleurs et dessins SVG exacts (HTML, à lire seulement : il ne s'exécute pas seul).

En cas de différence, l'ordre est : ce fichier, puis `sources/`, puis `images/`.

Les images sont antérieures à quatre corrections : le bord des champs (`#7C84AE`, contraste de 3,6 au lieu de 1,6), la phrase de la politique sur ce que gardent les agents, et, pour l'accueil, le titre et le contenu d'une ligne de la liste.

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

Une rejetée est **remplacée** dès que le citoyen a créé une déclaration plus récente pour le même type de pièce, quel que soit le statut de celle-ci. Sa phrase dans la liste devient « Rejetée » : il n'y a plus rien à refaire. « Autre pièce » compte comme un seul type.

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

- **Titre de l'accueil**, d'après la première situation trouvée, puis la déclaration la plus récente :
  1. une rejetée non remplacée : « Votre déclaration est à refaire. » ;
  2. une en traitement : « Votre déclaration est en cours d'examen. » ;
  3. une en attente : « Votre déclaration est bien reçue. » ;
  4. sinon : « Tout est à jour. ».

  Le titre parle toujours de la déclaration : « Votre passeport est bien reçu » ferait croire que la pièce est retrouvée. Une petite ligne au-dessus donne la pièce (« Passeport », « Autre pièce »), sauf pour « Tout est à jour. ». Le lecteur d'écran lit la pièce, puis le titre.
- **Dessin de l'accueil** : la pièce du titre. Les pièces ensemble s'il n'y en a pas, ou pour « Autre pièce ».
- **Ligne de la liste** : vignette de la pièce, nom, statut, puis « 20/12/2026 · Cocody » en petit. Un lieu trop long est coupé en fin de ligne, jamais la date. La photo se voit dans le dossier.
- **Bonjour** : le nom complet du profil. Ne devine pas le prénom.
- **Liste vide** : dessin des pièces, « Vous n'avez aucune déclaration. » comme titre, et le gros bouton.
- **Hors ligne et chargement** : garde les messages et « Réessayer » actuels, dans le nouveau style, au-dessus de la liste. « Réessayer » est amené à l'écran s'il est plus bas ou plus haut. Aucun titre avant le premier chargement réussi : une liste pas encore lue n'est pas une liste vide.
- **Recherche** : le bouton rond ouvre le champ sur place, et devient une croix qui le vide et le ferme. Elle reste active quand la liste est relue, et ignore les majuscules et les accents.
- **Défilement** : l'en-tête bleu de l'accueil défile avec la liste, le gros bouton reste en bas. Il disparaît tant que le clavier est ouvert : sur un petit écran, il couvrirait les résultats.
- **Dossier en attente** : « Votre déclaration est bien reçue », avec « Modifier » en gros bouton, « Je l'ai retrouvé » et « Supprimer ».
- **Dossier validé** : « Votre déclaration est validée », les trois étapes remplies, et le rappel que ce n'est pas un document officiel.
- **Dossier retrouvé** : « Bonne nouvelle, vous l'avez retrouvé », avec « Supprimer ». Ni étapes ni motif.
- **Accord** : « perdue » et « retrouvée » pour la carte d'identité et « Autre pièce », dans le dossier, ses questions et ses messages.
- **Étapes du dossier** : en ligne, ou l'une sous l'autre quand « En traitement » ne tient plus dans sa colonne (320 dp avec la police à 130 %). Le lecteur d'écran les lit en une phrase : « Étape 2 sur 3 : en traitement ».
- **Questions du dossier** : « Vous l'avez retrouvé ? » et « Supprimer cette déclaration ? » disent que c'est définitif. Les boutons disent ce qu'ils font (« Je l'ai retrouvé », « Supprimer »), avec « Annuler ».
- **Action en cours dans le dossier** : « Suppression en cours… » dans le bouton. Les autres boutons et le retour sont bloqués.
- **Action du dossier en échec** : la ligne est relue avant le message, car la réponse a pu se perdre après l'enregistrement. Déjà retrouvée, c'est une réussite. Si un agent a changé le statut, l'écran le montre. Une relecture vide ne prouve pas une suppression : la session peut avoir expiré. Pour la même raison, une suppression n'est annoncée que si la session est encore valide à la fin.
- **Sans photo** : aucune zone vide, la description prend toute la largeur. Une photo qui ne se charge pas laisse un texte qui dit qu'elle est bien enregistrée.
- **Photo agrandie** : un appui sur la photo du dossier la montre entière, sur fond noir, avec un bouton pour fermer. Pas de zoom à deux doigts.
- **Modification** : le même formulaire, rempli, avec « Modifiez votre déclaration » comme titre, « Pièce perdue » au-dessus des tuiles et « Enregistrer ».
- **Choix de la pièce** : aucune au départ. La coche montre le choix, car le bord jaune se voit mal sur une tuile claire. Une seule colonne, date et lieu compris, quand « Passeport » et sa coche ne tiennent pas à deux : sous 350 dp, ou sous 400 dp avec la police à 130 %.
- **Photo choisie** : montrée entière à la place de « Ajouter une photo », avec « Changer » et « Retirer ». Une photo déjà enregistrée a seulement « Changer », puis « Garder l'ancienne » une fois remplacée. Si elle ne se charge pas, un texte dit qu'elle est bien enregistrée.
- **Photo illisible après une fermeture de l'app** : « Choisissez votre photo à nouveau » reste écrit dans la page, et rien ne part avant un nouveau choix ou « Continuer sans photo ».
- **Envoi du formulaire** : « Envoi en cours… » dans le bouton, sans l'éclaircir. Champs et retour bloqués : une correction faite à ce moment serait perdue sans le dire.
- **Quitter le formulaire** : « Quitter sans envoyer ? », avec « Rester » et « Quitter », si quelque chose a été saisi ou changé.
- **Nouveau mot de passe** : comme l'inscription, avec deux champs.
- **Faire une nouvelle déclaration** (dossier rejeté) : ouvre le formulaire avec la pièce, la date, le lieu et la description repris, mais sans la photo. Le dossier rejeté ne change pas. Partir sans rien changer ne pose pas de question ; après l'envoi, retour à l'accueil.
- **Modifier depuis le dossier** : retour au dossier, à jour si c'est enregistré, inchangé sinon. Tant que le chemin d'une nouvelle photo n'a pas pu être relu, ni le dossier ni le formulaire ne montrent l'ancienne.

## Dashboard

- Toutes les fonctions actuelles restent : recherche, export PDF, utilisateurs, audit, paramètres, suppression, notifications, actualisation chaque minute.
- La **carte des incidents reste**, dans la page Rapports.
- Le **mode sombre reste**, sur toutes les pages.
- « Mettre en traitement » s'affiche pour une déclaration en attente. « Valider » et « Rejeter » seulement pour une déclaration en traitement, comme la base l'impose.
- Le dossier garde le comportement de la fenêtre actuelle : zoom, clavier, lien de photo expiré, focus.

## Limites

- Les règles de la base, `Comptes`, `DepotDeclarations` et les tests ne changent pas : c'est une refonte visuelle. Seules exceptions, sans vérification retirée : à l'étape 2, les deux tests de la ligne de la liste suivent son nouveau contenu ; à l'étape 4, trois tests du dossier suivent ses nouveaux textes.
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
