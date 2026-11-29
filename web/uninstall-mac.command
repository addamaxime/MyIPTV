#!/bin/bash
# Arrête le serveur local de myIPTV et retire son démarrage automatique.
# L'application du Dock (créée par Safari) se supprime comme une autre app (dossier ~/Applications).
LABEL="com.myiptv.web"
launchctl bootout "gui/$(id -u)/$LABEL" >/dev/null 2>&1 || true
rm -f "$HOME/Library/LaunchAgents/$LABEL.plist"
rm -rf "$HOME/Library/Application Support/myIPTV"
echo "myIPTV : serveur local arrêté et désinstallé."
