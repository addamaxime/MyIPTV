#!/usr/bin/env python3
"""
Serveur local de myIPTV pour Mac (bibliothèque standard uniquement).

- Sert les fichiers de l'application (dossier app/) sur http://localhost:8765, accessible depuis ce Mac seulement.
- POST /api/open-safari {"url": "..."} : ouvre un flux dans Safari, quel que soit le navigateur par défaut
  (l'appli « Ajouter au Dock » n'a pas AirPlay, le lecteur de Safari l'a).

Protection : seule la page myIPTV elle-même peut appeler l'API. L'en-tête X-MyIPTV oblige le navigateur à
faire une requête préalable (CORS) que ce serveur ne valide jamais pour un autre site, et l'origine et
l'hôte sont vérifiés (contre les sites tiers et le « DNS rebinding »).

Usage : python3 server.py [dossier_app] [port]
"""
import json
import subprocess
import sys
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse

APP_DIR = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).with_name("app")).resolve()
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8765
ALLOWED_HOSTS = {f"localhost:{PORT}", f"127.0.0.1:{PORT}"}
ALLOWED_ORIGINS = {f"http://{h}" for h in ALLOWED_HOSTS}


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, *args):  # silencieux (les URLs de flux contiennent les identifiants)
        pass

    def end_headers(self):
        # Toujours recharger l'application à jour (pas de cache navigateur sur les fichiers locaux).
        self.send_header("Cache-Control", "no-cache")
        super().end_headers()

    def _reply(self, code, payload):
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        # Aucune autorisation CORS : un autre site ne peut pas appeler l'API.
        self.send_response(403)
        self.end_headers()

    def do_POST(self):
        if self.path != "/api/open-safari":
            return self._reply(404, {"error": "introuvable"})
        origin = self.headers.get("Origin")
        if (self.headers.get("Host") not in ALLOWED_HOSTS
                or (origin is not None and origin not in ALLOWED_ORIGINS)
                or self.headers.get("X-MyIPTV") != "1"):
            return self._reply(403, {"error": "refusé"})
        try:
            length = min(int(self.headers.get("Content-Length", "0")), 8192)
            url = json.loads(self.rfile.read(length) or b"{}").get("url", "")
        except (ValueError, AttributeError):
            return self._reply(400, {"error": "requête invalide"})
        parsed = urlparse(url)
        if parsed.scheme not in ("http", "https") or not parsed.netloc:
            return self._reply(400, {"error": "adresse invalide"})
        subprocess.run(["/usr/bin/open", "-a", "Safari", url], check=False)
        return self._reply(200, {"ok": True})


if __name__ == "__main__":
    server = ThreadingHTTPServer(("127.0.0.1", PORT), partial(Handler, directory=str(APP_DIR)))
    server.serve_forever()
