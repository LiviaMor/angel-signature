#!/usr/bin/env bash
#
# Inicia o sistema SEM Docker (servidor TCP do SiCA + gateway web) com um comando.
# Com Docker, use "docker compose up --build" em vez deste script.
#
# Uso:  scripts/iniciar.sh
#
# Na primeira execucao ele:
#   1. cria o .env a partir do .env.example, gerando a senha do admin, o
#      segredo do JWT e as senhas dos certificados;
#   2. gera os certificados de teste em certs/ (precisa do OpenSSL):
#      selo PAdES, TLS do servidor TCP e certificado de cliente (mTLS);
#   3. compila o projeto.
# Depois sobe os dois servidores. Ctrl+C encerra os dois.
#
# Portas (opcional): SICA_PORTA (TCP, padrao 5050), HTTP_PORTA (paginas publicas,
# padrao 8080) e PAINEL_PORTA (painel interno, padrao HTTP_PORTA + 1).
# Se mudar HTTP_PORTA, ajuste tambem BASE_URL no .env.

set -euo pipefail

cd "$(dirname "$0")/.."

SICA_PORTA="${SICA_PORTA:-5050}"
HTTP_PORTA="${HTTP_PORTA:-8080}"
PAINEL_PORTA="${PAINEL_PORTA:-$((HTTP_PORTA + 1))}"

erro() { echo "Erro: $*" >&2; exit 1; }

for cmd in java mvn openssl; do
  command -v "$cmd" >/dev/null 2>&1 || erro "'$cmd' nao encontrado. Instale JDK 17+, Maven e OpenSSL."
done

# --- 1. .env -----------------------------------------------------------------
# Garante que a variavel tenha valor no .env: troca a linha "export VAR=..."
# vazia ou acrescenta no fim. Valores ja preenchidos nao sao alterados.
garantir() {
  local chave="$1" valor="$2" atual
  atual="$(grep -E "^export ${chave}=" .env | tail -1 | sed -E "s/^export ${chave}=\"?([^\"]*)\"?$/\1/" || true)"
  [ -n "$atual" ] && return 0
  if grep -qE "^export ${chave}=" .env; then
    sed -i.bak "s|^export ${chave}=.*|export ${chave}=\"${valor}\"|" .env && rm -f .env.bak
  else
    printf 'export %s="%s"\n' "$chave" "$valor" >> .env
  fi
}

if [ ! -f .env ]; then
  [ -f .env.example ] || erro ".env.example nao encontrado."
  cp .env.example .env
  chmod 600 .env
  echo "Criei o .env a partir do .env.example."
fi
# Preenche o que faltar (tambem atualiza um .env antigo, de antes do mTLS).
# shellcheck disable=SC1091
source .env
garantir ADMIN_USER "admin"
garantir ADMIN_PASSWORD "$(openssl rand -base64 18 | tr -d '/+=')"
garantir JWT_SECRET "$(openssl rand -hex 32)"
garantir SIGNING_CERT_PATH "certs/servico.p12"
garantir SIGNING_CERT_PASSWORD "$(openssl rand -hex 12)"
garantir SICA_TLS_CA "certs/ac-teste.crt"
garantir SICA_TLS_KEYSTORE_PATH "certs/https.p12"
# Num .env antigo o https.p12 foi gerado com HTTPS_KEYSTORE_PASSWORD: reaproveita.
garantir SICA_TLS_KEYSTORE_PASSWORD "${HTTPS_KEYSTORE_PASSWORD:-$(openssl rand -hex 12)}"
garantir SICA_CLIENT_KEYSTORE_PATH "certs/cliente.p12"
garantir SICA_CLIENT_KEYSTORE_PASSWORD "$(openssl rand -hex 12)"

# shellcheck disable=SC1091
source .env

# --- 2. Certificados ---------------------------------------------------------
if [ ! -f certs/ac-teste.crt ] || [ ! -f certs/ac-teste.key ] || [ ! -f "$SIGNING_CERT_PATH" ]; then
  echo "Gerando AC de teste e certificado do selo PAdES..."
  scripts/gerar-certificado-teste.sh certs "$SIGNING_CERT_PASSWORD" >/dev/null 2>&1
  # AC nova: os certificados emitidos pela antiga deixam de valer.
  rm -f "$SICA_TLS_KEYSTORE_PATH" "$SICA_CLIENT_KEYSTORE_PATH"
fi
if [ ! -f "$SICA_TLS_KEYSTORE_PATH" ]; then
  echo "Gerando certificado TLS do servidor TCP..."
  scripts/gerar-certificado-https.sh certs "$SICA_TLS_KEYSTORE_PASSWORD" >/dev/null 2>&1
fi
if [ ! -f "$SICA_CLIENT_KEYSTORE_PATH" ]; then
  echo "Gerando certificado de cliente (mTLS)..."
  scripts/gerar-certificado-cliente.sh certs "$SICA_CLIENT_KEYSTORE_PASSWORD" cliente >/dev/null 2>&1
fi

# --- 3. Compilar -------------------------------------------------------------
echo "Compilando..."
mvn -q compile

# --- 4. Subir ---------------------------------------------------------------
PID_TCP=""
encerrar() {
  trap - INT TERM EXIT
  echo
  echo "Encerrando..."
  [ -n "$PID_TCP" ] && kill "$PID_TCP" 2>/dev/null || true
  wait 2>/dev/null || true
}
trap encerrar INT TERM EXIT

mvn -q exec:java -Dexec.mainClass=sica.server.Servidor -Dexec.args="$SICA_PORTA" &
PID_TCP=$!

# Espera o servidor TCP abrir a porta (ate 30 s).
for _ in $(seq 1 60); do
  if (exec 3<>"/dev/tcp/127.0.0.1/$SICA_PORTA") 2>/dev/null; then break; fi
  kill -0 "$PID_TCP" 2>/dev/null || erro "O servidor TCP nao subiu (porta $SICA_PORTA em uso?)."
  sleep 0.5
done

echo
ESQUEMA=http; [ -n "${HTTPS_KEYSTORE_PATH:-}" ] && ESQUEMA=https
echo "Painel (interno):  $ESQUEMA://localhost:$PAINEL_PORTA"
echo "  Usuario: $ADMIN_USER | senha: ADMIN_PASSWORD no arquivo .env"
echo "  (a senha so vale na criacao do 1o usuario; depois, a que estiver no banco)"
echo "Paginas publicas:  ${BASE_URL:-$ESQUEMA://localhost:$HTTP_PORTA} (assinatura e /verify)"
echo "Ctrl+C para encerrar."
echo

mvn -q exec:java -Dexec.mainClass=sica.web.GatewayWeb \
  -Dexec.args="$HTTP_PORTA localhost $SICA_PORTA $PAINEL_PORTA"
