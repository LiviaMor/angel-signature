#!/bin/sh
#
# Ponto de entrada dos containers do Angel Signature.
# Uso: entrypoint.sh <classe-principal> [argumentos...]
#      entrypoint.sh gerar-certificados
#
# "gerar-certificados" (servico "certs" do docker-compose.yml) cria, no volume
# "certs", os certificados de TESTE que ainda nao existirem e termina:
#   - ac-teste.crt/.key  AC de teste (emite todos os outros)
#   - servico.p12        selo PAdES dos PDFs
#   - https.p12          certificado TLS do servidor TCP (nomes sica-tcp e localhost)
#   - cliente.p12        certificado de cliente do gateway (mTLS)
# Os arquivos sao reaproveitados nas proximas execucoes.

set -eu

# Roda um script de certificado mostrando a saida so se algo der errado.
gerar() {
  if ! saida=$("$@" 2>&1); then
    echo "$saida" >&2
    echo "[Docker] Falha ao gerar certificado: $1" >&2
    exit 1
  fi
}

if [ "${1:-}" = "gerar-certificados" ]; then
  pasta=/app/certs
  if [ ! -f "$pasta/ac-teste.crt" ] || [ ! -f "$pasta/ac-teste.key" ] \
      || [ ! -f "${SIGNING_CERT_PATH:?}" ]; then
    echo "[Docker] Gerando AC de teste e certificado do selo"
    gerar /app/scripts/gerar-certificado-teste.sh "$pasta" "${SIGNING_CERT_PASSWORD:?}"
    # AC nova: os certificados emitidos pela antiga deixam de valer.
    rm -f "$pasta/https.p12" "$pasta/cliente.p12"
  fi
  if [ ! -f "$pasta/https.p12" ]; then
    echo "[Docker] Gerando certificado TLS do servidor TCP"
    gerar /app/scripts/gerar-certificado-https.sh "$pasta" "${SICA_TLS_KEYSTORE_PASSWORD:?}" sica-tcp
  fi
  if [ ! -f "$pasta/cliente.p12" ]; then
    echo "[Docker] Gerando certificado de cliente (mTLS)"
    gerar /app/scripts/gerar-certificado-cliente.sh "$pasta" "${SICA_CLIENT_KEYSTORE_PASSWORD:?}" cliente
  fi
  echo "[Docker] Certificados prontos."
  exit 0
fi

exec java -Djava.awt.headless=true -cp "/app/app.jar:/app/lib/*" "$@"
