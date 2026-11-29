#!/usr/bin/env bash
#
# Gera o certificado de CLIENTE (mTLS) de TESTE, em PKCS#12.
# E a "identidade" que o gateway e o cliente de linha de comando apresentam ao
# servidor TCP do SiCA. Sem ele, o servidor recusa a conexao.
#
# Uso:  scripts/gerar-certificado-cliente.sh [pasta] [senha] [nome]
#   pasta   padrao: certs (precisa ter ac-teste.crt/ac-teste.key, criados por
#           scripts/gerar-certificado-teste.sh)
#   senha   padrao: a variavel SICA_CLIENT_KEYSTORE_PASSWORD; se ausente, pede
#   nome    padrao: cliente (gera <pasta>/<nome>.p12; use um nome por maquina)
#
# Saida: <pasta>/<nome>.p12 (SEGREDO; certs/ e *.p12 estao no .gitignore)

set -euo pipefail

SAIDA="${1:-certs}"
SENHA="${2:-${SICA_CLIENT_KEYSTORE_PASSWORD:-}}"
NOME="${3:-cliente}"

[[ "$NOME" =~ ^[A-Za-z0-9_-]+$ ]] || { echo "Erro: nome so pode ter letras, numeros, _ e -." >&2; exit 1; }
if [ -z "$SENHA" ]; then
  read -r -s -p "Senha para o $NOME.p12: " SENHA
  echo
fi
[ -n "$SENHA" ] || { echo "Erro: senha vazia." >&2; exit 1; }
command -v openssl >/dev/null 2>&1 || { echo "Erro: openssl nao encontrado." >&2; exit 1; }
[ -f "$SAIDA/ac-teste.crt" ] && [ -f "$SAIDA/ac-teste.key" ] \
  || { echo "Erro: $SAIDA/ac-teste.crt/.key nao encontrados. Rode scripts/gerar-certificado-teste.sh antes." >&2; exit 1; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
export SICA_P12_PASS="$SENHA"

cat > "$TMP/cliente.ext" <<EOT
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature
extendedKeyUsage=clientAuth
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid
EOT

openssl req -newkey rsa:2048 -nodes -sha256 \
  -keyout "$TMP/cliente.key" -out "$TMP/cliente.csr" \
  -subj "/C=BR/O=Angel Signature (TESTE)/CN=Cliente SiCA $NOME"

openssl x509 -req -sha256 -days 365 -in "$TMP/cliente.csr" \
  -CA "$SAIDA/ac-teste.crt" -CAkey "$SAIDA/ac-teste.key" \
  -CAcreateserial -CAserial "$TMP/ac.srl" \
  -extfile "$TMP/cliente.ext" -out "$TMP/cliente.crt"

openssl pkcs12 -export -inkey "$TMP/cliente.key" -in "$TMP/cliente.crt" \
  -certfile "$SAIDA/ac-teste.crt" -name "sica-cliente-$NOME" \
  -passout env:SICA_P12_PASS -out "$SAIDA/$NOME.p12"
chmod 600 "$SAIDA/$NOME.p12"
unset SICA_P12_PASS

echo "Certificado de cliente (mTLS) de TESTE gerado: $SAIDA/$NOME.p12 (valido por 365 dias)"
echo
echo "Configure:"
echo "  export SICA_CLIENT_KEYSTORE_PATH=\"$SAIDA/$NOME.p12\""
echo "  export SICA_CLIENT_KEYSTORE_PASSWORD=<a senha informada>"
