#!/usr/bin/env bash
# Cria o release com o APK já compilado. Usa VERSAO e as variáveis do GitHub Actions.
set -euo pipefail
apk="piano-do-zero-$VERSAO.apk"
cp app/build/outputs/apk/release/app-release.apk "$apk"

{
  # O trecho de NOVIDADES.md sob o título desta versão.
  awk -v v="## $VERSAO" '$0 == v { on = 1; next } /^## / { on = 0 } on' NOVIDADES.md
  echo
  echo "Para instalar, baixe o \`$apk\` no celular (Android 8 ou mais novo), abra e aceite instalar de fonte desconhecida."
  echo
  echo "SHA-256: \`$(sha256sum "$apk" | cut -d' ' -f1)\`"
} > notas.md

extra=()
if [[ "$VERSAO" == *-* ]]; then extra+=(--prerelease); fi
gh release create "v$VERSAO" "$apk" --repo "$GITHUB_REPOSITORY" --target "$GITHUB_SHA" --title "Piano do zero $VERSAO" --notes-file notas.md "${extra[@]}"
