# Règles R8 spécifiques à MyIPTV.
# Room, Hilt, Media3, WorkManager et Coil fournissent leurs propres règles (consumer rules).

# NanoHTTPD (mini-serveur de configuration)
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

# ZXing (QR code)
-dontwarn com.google.zxing.**

# OkHttp / Okio : plateformes TLS optionnelles
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Moshi : seul JsonReader est utilisé (pas de réflexion), rien à conserver.
