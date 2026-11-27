package com.myiptv.tv.data.server

/**
 * Page web mobile servie par le mini-serveur local. Autonome (aucune ressource externe).
 * Attention : chaîne brute Kotlin — ne pas utiliser le caractère dollar dans le HTML/JS.
 */
internal object WebPage {

    fun render(mode: ServerMode): String = TEMPLATE.replace("__MODE__", mode.name)

    private val TEMPLATE = """
<!doctype html>
<html lang="fr">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>MyIPTV — configuration</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; font-family: -apple-system, system-ui, Roboto, sans-serif; background: #0e1015; color: #e8eaf0; }
  main { max-width: 480px; margin: 0 auto; padding: 24px 16px 48px; }
  h1 { font-size: 22px; margin: 0 0 4px; }
  p.sub { margin: 0 0 20px; color: #a0a6b3; font-size: 14px; }
  .tabs { display: flex; gap: 8px; margin-bottom: 16px; }
  .tabs button { flex: 1; padding: 12px; border-radius: 10px; border: 1px solid #2a303b; background: #1a1d24; color: #e8eaf0; font-size: 15px; }
  .tabs button.on { background: #4f8cff; border-color: #4f8cff; color: #fff; font-weight: 600; }
  label { display: block; font-size: 13px; color: #a0a6b3; margin: 14px 0 6px; }
  input { width: 100%; padding: 14px; border-radius: 10px; border: 1px solid #2a303b; background: #1a1d24; color: #fff; font-size: 16px; }
  input:focus { outline: 2px solid #4f8cff; border-color: #4f8cff; }
  button.send { width: 100%; margin-top: 22px; padding: 15px; border: 0; border-radius: 12px; background: #4f8cff; color: #fff; font-size: 17px; font-weight: 600; }
  button.send:disabled { opacity: .6; }
  #result { margin-top: 18px; padding: 14px; border-radius: 10px; display: none; font-size: 15px; line-height: 1.4; }
  #result.ok { display: block; background: rgba(76,213,138,.15); color: #4cd58a; }
  #result.err { display: block; background: rgba(255,107,107,.15); color: #ff6b6b; }
  #result.wait { display: block; background: #1a1d24; color: #a0a6b3; }
  .hidden { display: none; }
  .hint { font-size: 12px; color: #a0a6b3; margin-top: 6px; }
</style>
</head>
<body>
<main>
  <section id="account" class="hidden">
    <h1>Ajouter un compte</h1>
    <p class="sub">Les informations sont envoyées directement à votre téléviseur, sur votre réseau local.</p>
    <div class="tabs">
      <button type="button" id="tabX" class="on">Xtream Codes</button>
      <button type="button" id="tabM">Playlist M3U</button>
    </div>
    <form id="form" autocomplete="off">
      <div id="xtream">
        <label for="server">URL du serveur</label>
        <input id="server" name="server" type="url" inputmode="url" placeholder="http://exemple.com:8080" autocapitalize="off" spellcheck="false">
        <label for="username">Nom d'utilisateur</label>
        <input id="username" name="username" autocapitalize="off" spellcheck="false">
        <label for="password">Mot de passe</label>
        <input id="password" name="password" type="password" autocapitalize="off" spellcheck="false">
      </div>
      <div id="m3u" class="hidden">
        <label for="m3uUrl">URL de la playlist M3U</label>
        <input id="m3uUrl" name="m3u" type="url" inputmode="url" placeholder="http://exemple.com/playlist.m3u" autocapitalize="off" spellcheck="false">
        <div class="hint">Une URL « get.php?username=…&amp;password=… » est reconnue automatiquement comme un compte Xtream.</div>
      </div>
      <label for="name">Nom du compte (facultatif)</label>
      <input id="name" name="name" placeholder="Mon abonnement">
      <button class="send" id="send" type="submit">Envoyer</button>
    </form>
    <div id="result"></div>
  </section>

  <section id="search" class="hidden">
    <h1>Recherche</h1>
    <p class="sub">Tapez ici : les résultats s'affichent sur le téléviseur.</p>
    <input id="query" placeholder="Nom de la chaîne, du film…" autocapitalize="off" spellcheck="false" autofocus>
    <div id="sresult" class="hint"></div>
  </section>
</main>
<script>
(function () {
  var MODE = "__MODE__";
  var token = new URLSearchParams(window.location.search).get("t") || "";
  var type = "xtream";

  function post(path, data) {
    var body = new URLSearchParams(data);
    body.set("t", token);
    return fetch(path, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8" },
      body: body.toString()
    }).then(function (r) { return r.json(); });
  }

  function show(el, cls, text) { el.className = cls; el.textContent = text; }

  if (MODE === "SEARCH") {
    document.getElementById("search").classList.remove("hidden");
    var q = document.getElementById("query");
    var info = document.getElementById("sresult");
    var timer = null;
    q.addEventListener("input", function () {
      clearTimeout(timer);
      timer = setTimeout(function () {
        post("/api/search", { q: q.value })
          .then(function (res) { info.textContent = res.message || ""; })
          .catch(function () { info.textContent = "Téléviseur injoignable."; });
      }, 200);
    });
    return;
  }

  document.getElementById("account").classList.remove("hidden");
  var tabX = document.getElementById("tabX");
  var tabM = document.getElementById("tabM");
  function setType(t) {
    type = t;
    tabX.className = t === "xtream" ? "on" : "";
    tabM.className = t === "m3u" ? "on" : "";
    document.getElementById("xtream").className = t === "xtream" ? "" : "hidden";
    document.getElementById("m3u").className = t === "m3u" ? "" : "hidden";
  }
  tabX.addEventListener("click", function () { setType("xtream"); });
  tabM.addEventListener("click", function () { setType("m3u"); });

  var result = document.getElementById("result");
  var send = document.getElementById("send");
  document.getElementById("form").addEventListener("submit", function (e) {
    e.preventDefault();
    var data = {
      type: type,
      server: document.getElementById("server").value,
      username: document.getElementById("username").value,
      password: document.getElementById("password").value,
      m3u: document.getElementById("m3uUrl").value,
      name: document.getElementById("name").value
    };
    send.disabled = true;
    show(result, "wait", "Test de la connexion en cours…");
    post("/api/account", data).then(function (res) {
      show(result, res.ok ? "ok" : "err", res.message || (res.ok ? "Connecté" : "Erreur"));
      if (res.ok) { send.textContent = "Envoyé ✓"; } else { send.disabled = false; }
    }).catch(function () {
      show(result, "err", "Le téléviseur ne répond plus. Rouvrez l'écran « Ajouter un compte » et rescannez le QR code.");
      send.disabled = false;
    });
  });
})();
</script>
</body>
</html>
""".trimIndent()
}
