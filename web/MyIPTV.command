#!/bin/bash
# myIPTV pour Mac : double-cliquez sur ce fichier.
# Démarre un petit serveur local (uniquement accessible depuis ce Mac) puis ouvre Safari.
PORT=8765
WEB_DIR="$(cd "$(dirname "$0")" && pwd)"

if ! lsof -nP -iTCP:$PORT -sTCP:LISTEN >/dev/null 2>&1; then
  nohup /usr/bin/python3 "$WEB_DIR/server.py" "$WEB_DIR/app" "$PORT" >/dev/null 2>&1 &
  sleep 1
fi

open -a Safari "http://localhost:$PORT/"
# Ferme la fenêtre du Terminal ouverte par le double-clic (le serveur continue en arrière-plan).
osascript -e 'tell application "Terminal" to close (every window whose name contains "MyIPTV.command")' >/dev/null 2>&1 &
exit 0
