# MyIPTV — lecteur IPTV pour Fire TV Stick / Android TV

Application Android TV native, pensée pour être **fluide sur un Fire TV Stick 3ᵉ génération**
(1 Go de RAM), qui lit un abonnement **Xtream Codes** ou une playlist **M3U**.
L'application ne contient **aucun contenu** : c'est uniquement un lecteur qui se connecte au
serveur fourni par l'utilisateur.

- Kotlin, coroutines/Flow, Jetpack Compose for TV, Media3/ExoPlayer, Room (FTS4), Hilt, WorkManager
- Import en streaming (Moshi `JsonReader`, M3U ligne par ligne), lots de 500 lignes
- Configuration depuis le téléphone par **QR code** (mini-serveur local NanoHTTPD)
- Identifiants chiffrés (Android Keystore), mots de passe masqués dans tous les journaux

---

## Sommaire

1. [Premier build sur Mac](#premier-build-sur-mac)
2. [Installer sur le Fire TV Stick](#installer-sur-le-fire-tv-stick)
3. [Ajouter son compte avec le QR code](#ajouter-son-compte-avec-le-qr-code)
4. [Utilisation à la télécommande](#utilisation-à-la-télécommande)
5. [Build release](#build-release)
6. [Tests](#tests)
7. [Performance et Baseline Profile](#performance-et-baseline-profile)
8. [Architecture](#architecture)
9. [Mises à jour par GitHub](#mises-à-jour-par-github)

---

## Premier build sur Mac

Le wrapper Gradle (`gradlew`, `gradle/wrapper/gradle-wrapper.jar`, Gradle 8.11.1) est dans le dépôt :
il suffit d'un JDK, celui fourni avec Android Studio convient.

1. **Cloner le dépôt**
   ```bash
   git clone <url-du-dépôt-privé> MyIPTV
   cd MyIPTV
   ```
2. **Ouvrir le projet dans Android Studio** (*File → Open…* → dossier `MyIPTV`).
   Laisser la **synchronisation Gradle** se terminer : Android Studio télécharge Gradle 8.11.1,
   le plugin Android 8.7.3, les dépendances, et crée `local.properties` (chemin du SDK).
   Si Android Studio propose d'installer un SDK (API 35) ou des outils de build, accepter.
3. **Compiler**
   ```bash
   ./gradlew assembleDebug
   ```
   L'APK est produit dans `app/build/outputs/apk/debug/app-debug.apk`.

> Si `./gradlew` ne trouve pas Java : `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.

---

## Installer sur le Fire TV Stick

### 1. Activer le débogage ADB

1. Sur le Fire TV : **Paramètres → Ma Fire TV → À propos**.
2. Sélectionner le **nom de l'appareil** (ex. « Fire TV Stick ») et appuyer **7 fois** sur OK :
   le message « Vous êtes maintenant développeur » s'affiche.
3. Revenir dans **Ma Fire TV → Options pour les développeurs** :
   - **Débogage ADB** : *Activé* ;
   - **Applications de sources inconnues** (ou *Installer des applications inconnues*) : *Activé*.

### 2. Trouver l'adresse IP du stick

**Paramètres → Ma Fire TV → À propos → Réseau** : noter l'**adresse IP** (ex. `192.168.1.42`).

### 3. Installer l'APK depuis le Mac (même réseau Wi-Fi)

```bash
adb connect 192.168.1.42:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

À la première connexion, le Fire TV affiche « Autoriser le débogage USB ? » : cocher
*Toujours autoriser depuis cet ordinateur* puis **OK**. (`adb` se trouve dans
`~/Library/Android/sdk/platform-tools/`.)

L'application apparaît dans **Vos applis et chaînes** (bannière « IPTV »). Vous pouvez aussi la lancer avec :

```bash
adb shell am start -n com.myiptv.tv/.MainActivity
```

---

## Ajouter son compte avec le QR code

Taper une URL et un mot de passe à la télécommande est pénible : l'application propose de le faire
depuis le téléphone.

1. Au premier lancement (ou **Réglages → Ajouter un compte (QR code)**), l'écran affiche un **QR code**
   et une adresse du type `http://192.168.1.42:8080/?t=…`.
2. Le téléphone doit être sur **le même réseau Wi-Fi** que le Fire TV. Scanner le QR code avec
   l'appareil photo (ou taper l'adresse dans le navigateur).
3. Sur la page qui s'ouvre, choisir **Xtream Codes** (URL du serveur, nom d'utilisateur,
   mot de passe) ou **Playlist M3U** (URL), puis **Envoyer**.
4. Le Fire TV teste immédiatement la connexion ; le téléphone affiche le résultat
   (« Connecté — expire le 22/11/2027 » ou l'erreur), et l'import des chaînes démarre.

Sécurité du mini-serveur :

- il n'écoute **que pendant que l'écran est ouvert**, et s'arrête au bout de **10 minutes** ;
- il n'écoute que sur l'adresse du **réseau local** (pas sur toutes les interfaces) ;
- chaque ouverture génère un **jeton aléatoire de 128 bits** ; un jeton qui a servi à enregistrer
  un compte est immédiatement remplacé (le QR code change) ;
- toute requête sans jeton valide est refusée (403).

Solution de secours : la colonne de droite permet la saisie à la télécommande.

Une URL M3U du type `http://serveur:8080/get.php?username=…&password=…` est reconnue
automatiquement comme un compte Xtream (films, séries, guide).

> **Build debug** : *Réglages → Développement → Ajouter le compte de démo* crée un compte relié à
> un faux serveur Xtream local (5 000 chaînes fictives, films, séries, guide). Les flux vidéo
> n'existent pas (erreur volontaire, utile pour tester la gestion d'erreurs).

---

## Utilisation à la télécommande

| Écran | Touche | Action |
|---|---|---|
| Partout | Retour, ou le bouton « ← Retour » de l'écran ou du menu | Écran précédent / fermer la surimpression |
| Accueil | OK sur « Chaînes » ou « Films & Séries » | Ouvre la section en plein écran ; Retour ramène à l'accueil. « Réglages » est sous les deux blocs |
| Chaînes, Films & Séries | Droite puis OK sur « ⋮ » au bout d'un groupe (ou touche Menu ≡) | Favori, monter/descendre, renommer, masquer |
| Chaînes | Bouton « Rechercher une chaîne » | Recherche dans les chaînes seulement |
| Films & Séries | Pastilles Tout / Films / Séries | Catégories mélangées ou d'un seul type ; « Rechercher un film ou une série » cherche dans les deux |
| Dans une catégorie de films ou de séries | Bouton « Rechercher » | Recherche dans cette catégorie seulement |
| Recherche | OK sur le champ | Ouvre le clavier ; valider passe au premier résultat, Retour referme le clavier |
| Films & Séries | « Continuer à regarder » | Reprend le film ou l'épisode en cours ; « Retirer de l'historique » est dans la fiche |
| Liste des chaînes | Droite puis OK sur « ⋮ » (ou touche Menu ≡) | Ajouter / retirer des favoris ; « Revoir un programme » si la chaîne a le replay |
| Liste des chaînes | Haut, puis OK sur le bouton du groupe | Ajouter / retirer le groupe ouvert des favoris |
| Groupe de films ou de séries | Haut, puis OK sur un tri | Mieux notés (par défaut), moins bien notés, A → Z, Z → A ; le choix est mémorisé |
| Lecteur (direct) | Haut / Bas | Chaîne précédente / suivante (groupe, favoris ou récents d'origine) |
| Lecteur (direct) | OK, puis OK | Bandeau (numéro, logo, programme en cours/suivant), puis menu d'options |
| Lecteur (direct) | Gauche / Droite | Liste rapide des chaînes du groupe |
| Lecteur | Menu (ou OK deux fois en direct, Haut / Bas pour un film ou un épisode) | Favori, replay (chaînes avec archive), épisode suivant, piste audio, sous-titres, quitter la lecture. La langue choisie pour une série est reprise sur ses autres épisodes |
| Lecteur (épisode) | Fin de l'épisode | Compte à rebours de 10 s puis épisode suivant (« Annuler » ou Retour pour rester) |
| Lecteur (film/épisode) | OK / Lecture-Pause | Pause / lecture |
| Lecteur (film/épisode) | Gauche / Droite | −10 s / +30 s |

Réglages utiles : groupes masqués, règles de masquage par mot-clé (`XXX`, `|AR|`, `VOD`…),
ordre des favoris, format des flux en direct (`.ts` / `.m3u8`), mémoire tampon, langue préférée (français par défaut) et sous-titres (automatiques si l'audio est dans une autre langue), démarrage sur le
premier groupe favori, guide XMLTV complet, rafraîchissement forcé, infos du compte (date
d'expiration), recherche de mise à jour.

**Replay (catch-up)** : pour les chaînes Xtream marquées « Replay », l'écran *Revoir* liste les
programmes passés (`get_simple_data_table`) et les lit via l'URL
`/timeshift/{user}/{pass}/{durée}/{AAAA-MM-JJ:HH-mm}/{stream_id}.ts` (heure du serveur).

---

## Build release

```bash
./gradlew assembleRelease
```

Le build release (R8 activé) est **signé avec la clé de debug** d'Android Studio
(`~/.android/debug.keystore`, créée automatiquement au premier build debug) : il s'installe
directement avec `adb install -r app/build/outputs/apk/release/app-release.apk`.
Pour une vraie publication, créer un keystore dédié et remplacer
`signingConfig = signingConfigs.getByName("debug")` dans `app/build.gradle.kts`
(ne jamais commiter le keystore ni ses mots de passe).

---

## Tests

```bash
./gradlew testDebugUnitTest           # tests unitaires (JVM)
./gradlew connectedDebugAndroidTest   # test de recherche FTS sur un appareil / émulateur
```

Couverture : parsing Xtream (JSON fictif, types hétérogènes), parsing M3U, normalisation des noms,
réapplication des préférences quand les `category_id` changent, résolution des favoris par nom,
requêtes FTS sans accents, nettoyage des URLs dans les journaux, **faux serveur Xtream
MockWebServer** avec 5 000 chaînes générées. Aucun identifiant réel n'est utilisé.

---

## Performance et Baseline Profile

- Au démarrage, l'interface lit **uniquement la base locale** ; le rafraîchissement se fait en
  arrière-plan (au lancement si les données ont plus de 12 h, et chaque jour via WorkManager).
- Les imports écrivent une nouvelle « génération » de données pendant que l'ancienne reste affichée,
  puis basculent en une transaction : aucune coupure ni groupe masqué qui réapparaît.
- Logos redimensionnés à la taille affichée (Coil), cache disque de 100 Mo, RGB565 autorisé.
- Listes lazy à clés stables, pagination Room (Paging 3) pour les gros groupes.
- StrictMode actif en debug (journal uniquement).

### Générer le Baseline Profile

La génération exige un appareil **API 33+** (ou API 28+ rooté) : le Fire TV Stick (API 28, non
rooté) ne convient pas. Utiliser un émulateur *Android TV (1080p) API 34* dans Android Studio :

```bash
./gradlew :app:generateReleaseBaselineProfile
```

Le profil est écrit dans `app/src/release/generated/baselineProfiles/` : le commiter ; il est
ensuite embarqué dans l'APK release et installé sur le Fire TV par ProfileInstaller.

### Mesurer

```bash
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
```

Objectifs : démarrage à froid < 2 s jusqu'à l'accueil (`timeToFullDisplayMs`), défilement sans
saccade (`frameDurationCpuMs` < 16 ms au P90). Sur le Fire TV lui-même :

```bash
adb shell am start -W -n com.myiptv.tv/.MainActivity   # TotalTime = démarrage
adb shell dumpsys gfxinfo com.myiptv.tv                 # images lentes / gelées
```

---

## Architecture

```
app/src/main/java/com/myiptv/tv/
├── core/        log (LogSanitizer, SafeLog, Media3LogBridge), text (NameNormalizer, FtsQuery),
│                security (CredentialCipher – Keystore AES-GCM), net (IP locale)
├── domain/      model (Account, Category, StreamItem, EpgEntry…), prefs (PreferenceResolver…)
├── data/        db (Room + FTS4), remote (Xtream, M3U, XMLTV), repository, importer
│                (PlaylistImporter, RefreshManager), work (WorkManager), server (QR / NanoHTTPD),
│                fake (données fictives + faux serveur de démo)
├── di/          modules Hilt (OkHttp, Room, scope applicatif)
├── player/      PlayerController (ExoPlayer unique), PlaybackErrors
└── ui/          theme, components, navigation, home, group, search, player, account, settings, vod
baselineprofile/ génération du Baseline Profile + benchmarks Macrobenchmark
```

**Préférences stables** : masquage, favoris, ordre et renommage sont stockés dans
`category_prefs`, indexés par *type + nom normalisé* (minuscules, sans accents, espaces réduits),
avec le `category_id` en clé secondaire. Ils sont réappliqués après chaque rafraîchissement.
Les chaînes favorites sont indexées par `stream_id`, avec le nom normalisé en secours.

**Recherche** : table FTS4 (`unicode61`, `remove_diacritics=1`) sur le nom normalisé, requête par
préfixe. Note : `remove_diacritics=2` exige SQLite ≥ 3.27, absent des Fire TV (API 28 = SQLite 3.22) ;
la suppression des accents est donc faite en Kotlin avant indexation et dans la requête, avec le
même résultat (« tele » trouve « Télé »).

**Versions** (toutes dans `gradle/libs.versions.toml`) : AGP 8.7.3, Gradle 8.11.1, Kotlin 2.1.0,
KSP 2.1.0-1.0.29, Compose BOM 2024.12.01, tv-material 1.0.0, Media3 1.5.1, Room 2.7.0, Hilt 2.54,
compileSdk/targetSdk 35, minSdk 25. Android Studio peut proposer des mises à jour (*AGP Upgrade
Assistant*) : les faire **après** un premier build propre.

---

## Mises à jour par GitHub

Au démarrage (et depuis **Réglages → Rechercher une mise à jour**), l'application lit la dernière
*release* du dépôt défini par `UPDATE_REPO` dans `app/build.gradle.kts`. Si sa version (tag `v0.3.0`)
est plus récente que `versionName`, elle propose de télécharger l'APK joint et ouvre l'installateur.

- Le dépôt interrogé doit être **public** : l'API GitHub répond 404 pour un dépôt privé sans jeton.
- **Build automatique** : chaque envoi sur `main` lance `.github/workflows/build-apk.yml`, qui construit l'APK
  et publie une release `v0.3.<numéro de build>`. Pour que l'application la propose comme mise à jour,
  ajouter le secret `DEBUG_KEYSTORE_BASE64` au dépôt (le fichier `~/.android/debug.keystore` encodé en base64).
  Sans ce secret, chaque APK a une signature différente : il faut désinstaller l'ancienne version avant.
- Publication manuelle : augmenter `versionCode` et `versionName`, lancer `./gradlew assembleRelease`
  **sur le même Mac** (l'APK doit être signé avec la même clé que la version installée), puis
  créer une release avec le tag `v<versionName>` et l'APK en pièce jointe, par exemple :
  ```bash
  gh release create v0.3.0 app/build/outputs/apk/release/app-release.apk#MyIPTV-0.3.0.apk --notes "Nouveautés…"
  ```
- Sur le Fire TV, autoriser MyIPTV à installer des applications si Android le demande.
