#!/bin/sh
# Ferma la release se la build ha generato AppConfig senza chiave Firebase o
# progetto: l'app partirebbe dicendo che la chiave non e' valida.
f=core/build/generated/appconfig/it/mybudget/core/config/AppConfig.kt
for nome in FIREBASE_API_KEY FIREBASE_PROJECT_ID; do
  grep -q "const val $nome: String = \"[^\"]" "$f" || { echo "AppConfig: $nome vuoto, controlla i secret"; exit 1; }
done
echo "AppConfig: chiave e progetto presenti"
