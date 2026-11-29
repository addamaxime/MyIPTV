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

TV en direct (groupes, recherche, zapping ▲▼, programme en cours), films (reprise de lecture,
« Continuer à regarder »), séries (saisons, épisodes, épisode suivant automatique), favoris.

Identifiants, favoris et positions de lecture restent dans Safari, sur ce Mac (localStorage).

**AirPlay** : le bouton *AirPlay* du lecteur (ou l'icône AirPlay des commandes vidéo de Safari)
envoie la lecture sur une Apple TV ou une TV compatible AirPlay du même réseau Wi-Fi.
Dans l'app du Dock, Safari ne propose pas AirPlay : le bouton *AirPlay (Safari)* demande au serveur
local (`server.py`) d'ouvrir le flux dans Safari, dont le lecteur a l'icône AirPlay, même si le
navigateur par défaut est un autre. Seule la page myIPTV peut utiliser cette fonction.

Raccourcis du lecteur : `Échap` fermer · `↑` / `↓` chaîne précédente / suivante · `Espace` pause.

## Limites

Safari ne lit pas certains formats de films (`.mkv`, `.avi`…) : le bouton **Copier le lien**
permet de les ouvrir dans VLC (*Fichier › Ouvrir un flux réseau*).
