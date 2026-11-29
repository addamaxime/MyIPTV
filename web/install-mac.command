#!/bin/bash
# Installe myIPTV sur ce Mac : copie l'application et démarre le serveur local à chaque ouverture
# de session (LaunchAgent), puis ouvre Safari. Relancez ce script pour mettre l'application à jour.
set -e
PORT=8765
LABEL="com.myiptv.web"
SRC="$(cd "$(dirname "$0")/app" && pwd)"
DEST="$HOME/Library/Application Support/myIPTV/app"
PLIST="$HOME/Library/LaunchAgents/$LABEL.plist"
LOG="$HOME/Library/Logs/myIPTV.log"

# /usr/bin/python3 n'est qu'un raccourci tant que les outils de ligne de commande Apple ne sont pas installés.
if ! xcode-select -p >/dev/null 2>&1 || ! /usr/bin/python3 -c 1 >/dev/null 2>&1; then
  echo "Python 3 est nécessaire. Lancez « xcode-select --install » dans le Terminal, puis relancez ce script."
  exit 1
fi

echo "Copie de l'application dans $DEST"
mkdir -p "$DEST"
rsync -a --delete "$SRC/" "$DEST/"

echo "Démarrage automatique du serveur local (http://localhost:$PORT, accessible depuis ce Mac uniquement)"
mkdir -p "$HOME/Library/LaunchAgents"
cat > "$PLIST" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key>
  <array>
    <string>/usr/bin/python3</string><string>-m</string><string>http.server</string><string>$PORT</string>
    <string>--bind</string><string>127.0.0.1</string>
    <string>--directory</string><string>$DEST</string>
  </array>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>
  <key>StandardOutPath</key><string>/dev/null</string>
  <key>StandardErrorPath</key><string>$LOG</string>
</dict>
</plist>
PLIST

# Arrête un éventuel serveur lancé à la main par MyIPTV.command, puis (re)charge le service.
launchctl bootout "gui/$(id -u)/$LABEL" >/dev/null 2>&1 || true
lsof -ti tcp:$PORT -sTCP:LISTEN | xargs kill >/dev/null 2>&1 || true
# Attend que l'ancien service soit bien arrêté, puis (re)charge le nouveau (quelques essais).
for i in 1 2 3 4 5; do
  launchctl print "gui/$(id -u)/$LABEL" >/dev/null 2>&1 || break
  sleep 1
done
for i in 1 2 3 4 5; do
  if launchctl bootstrap "gui/$(id -u)" "$PLIST" 2>/dev/null; then break; fi
  sleep 1
done
sleep 1
if ! lsof -nP -iTCP:$PORT -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Le serveur local ne démarre pas : voir $LOG"
  exit 1
fi

open -a Safari "http://localhost:$PORT/"
cat <<MSG

myIPTV est installé.
Pour l'ajouter au Dock : dans Safari, menu Fichier › Ajouter au Dock…
(macOS Sonoma ou plus récent). Ensuite, ouvrez myIPTV depuis le Dock comme une application.
L'application du Dock a son propre stockage : connectez-vous une fois dedans
(favoris et historique y sont séparés de ceux de Safari).

Pour désinstaller : double-cliquez sur uninstall-mac.command.
MSG
