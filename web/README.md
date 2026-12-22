# myIPTV pour Mac

Lecteur Xtream Codes qui tourne **en local** dans Safari : rien n'est publié ni hébergé.

## Installer (avec une icône dans le Dock)

1. Double-cliquez sur **`install-mac.command`** (au premier lancement : clic droit → *Ouvrir*).
   Il copie l'application dans `~/Library/Application Support/myIPTV/` et démarre le petit serveur
   local à chaque ouverture de session (accessible uniquement depuis ce Mac, `http://localhost:8765`).
2. Dans Safari, qui s'ouvre sur l'application : **Fichier › Ajouter au Dock…** (macOS Sonoma ou plus récent).
3. Ouvrez myIPTV depuis le Dock et connectez-vous (l'app du Dock a son propre stockage, séparé de Safari).

Mettre à jour : relancez `install-mac.command`. Désinstaller : `uninstall-mac.command`, puis supprimez
l'app du Dock (dossier *Applications* de votre compte).

Sans installation : **`MyIPTV.command`** démarre le serveur pour la session en cours et ouvre Safari.

## Pourquoi Safari et pourquoi en local

- **Safari** lit nativement le direct en HLS (`.m3u8`), son Dolby (AC3) compris, ce que Chrome ne fait pas.
- **En local (`http`)** : la plupart des serveurs IPTV ne parlent qu'en `http`, qu'une page en `https`
  n'a pas le droit d'appeler. Servie en `http://localhost`, l'application les joint directement.

## Fonctions

Mêmes écrans, couleurs et navigation que l'application TV : accueil à deux blocs, groupes en pleine largeur,
écran dédié pour chaque groupe, fiches avec image de fond, recherche propre à chaque section, replay, réglages.

- **Chaînes** : chaînes favorites, récents, puis tous les groupes (les favoris en haut de la liste). Le programme en cours
  (heure de fin, avancement) s'affiche sur toutes les chaînes visibles, si le fournisseur donne un guide.
- **Films & Séries** : Tout / Films / Séries, « Continuer à regarder », favoris (rangée propre au Mac), puis tous
  les groupes (les favoris en haut de la liste). Le bouton « Rechercher » d'un groupe cherche dans ce groupe seulement.
- **Options** d'un groupe, d'une chaîne ou d'une affiche (favori, renommer, masquer…) : bouton ⋮ ou **clic droit**.

Identifiants, favoris et positions de lecture restent dans Safari, sur ce Mac (localStorage).

**AirPlay** : le bouton *AirPlay* du lecteur (visible en bougeant la souris, si un récepteur est disponible)
envoie la lecture sur une Apple TV ou une TV compatible AirPlay du même réseau Wi-Fi.
Dans l'app du Dock, Safari ne propose pas AirPlay : l'option *AirPlay (ouvrir dans Safari)* du menu ⋮ demande au serveur
local (`server.py`) d'ouvrir le flux dans Safari, dont le lecteur a l'icône AirPlay, même si le
navigateur par défaut est un autre. Seule la page myIPTV peut utiliser cette fonction.

**Langue** : *Réglages → Langue préférée* (français par défaut) et *Sous-titres* s'appliquent quand Safari expose les pistes de la vidéo.

## Clavier

Comme la télécommande : flèches pour se déplacer, `Entrée` pour valider, `Échap` pour revenir.

| Lecteur | Chaîne | Film, épisode, replay |
|---|---|---|
| `↑` `↓` | zapper | options |
| `←` `→` | liste des chaînes | −10 s / +30 s |
| `Entrée` | options | pause |
| `Espace` / `F` / `M` | pause / plein écran / son | idem |

## Limites

Safari ne lit pas certains formats de films (`.mkv`, `.avi`…) : l'option **Copier le lien**
permet de les ouvrir dans VLC (*Fichier › Ouvrir un flux réseau*).
