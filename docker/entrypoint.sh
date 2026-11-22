#!/bin/sh
#
# Ponto de entrada dos containers do Angel Signature.
# Uso: entrypoint.sh <classe-principal> [argumentos...]
#
# Se SIGNING_CERT_PATH aponta para um certificado que ainda nao existe, gera um
# certificado de TESTE (autoassinado) antes de iniciar. Ele fica no volume
# "certs" e e reaproveitado nas proximas execucoes.

set -eu

if [ -n "${SIGNING_CERT_PATH:-}" ] && [ ! -f "$SIGNING_CERT_PATH" ]; then
  echo "[Docker] Gerando certificado de TESTE do selo em $SIGNING_CERT_PATH"
  # A saida do openssl so e mostrada se algo der errado.
  if ! saida=$(/app/scripts/gerar-certificado-teste.sh "$(dirname "$SIGNING_CERT_PATH")" \
      "${SIGNING_CERT_PASSWORD:?SIGNING_CERT_PASSWORD nao definida}" 2>&1); then
    echo "$saida" >&2
    echo "[Docker] Falha ao gerar o certificado de teste." >&2
    exit 1
  fi
fi

exec java -Djava.awt.headless=true -cp "/app/app.jar:/app/lib/*" "$@"
