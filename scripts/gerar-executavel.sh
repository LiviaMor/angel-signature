#!/usr/bin/env bash
#
# Gera o programa instalavel do Angel Signature para macOS ou Linux, com o
# jpackage (vem no JDK 17+). O resultado ja traz o Java embutido: quem instala
# nao precisa de Java, Maven, OpenSSL nem Docker.
#
# Uso:  scripts/gerar-executavel.sh [tipo]
#   macOS: dmg (padrao), pkg ou app-image
#   Linux: app-image (padrao, pasta pronta para rodar), deb ou rpm
#
# Para Windows, use scripts/gerar-executavel.ps1 (no proprio Windows).
# O jpackage so gera o instalador do sistema em que esta rodando; para gerar os
# tres de uma vez, use o workflow .github/workflows/executaveis.yml no GitHub.
#
# Saida: target/executavel/

set -euo pipefail
cd "$(dirname "$0")/.."

erro() { echo "Erro: $*" >&2; exit 1; }

for cmd in java mvn jpackage; do
  command -v "$cmd" >/dev/null 2>&1 || erro "'$cmd' nao encontrado. Instale o JDK 17+ (traz o jpackage) e o Maven."
done

case "$(uname -s)" in
  Darwin) SO=mac;   TIPO="${1:-dmg}" ;;
  Linux)  SO=linux; TIPO="${1:-app-image}" ;;
  *) erro "sistema nao suportado por este script; no Windows use scripts/gerar-executavel.ps1." ;;
esac

VERSAO="$(sed -n 's:.*<version>\([0-9][0-9.]*\)</version>.*:\1:p' pom.xml | head -1)"
[ -n "$VERSAO" ] || erro "versao nao encontrada no pom.xml."
JAR="angel-signature-$VERSAO.jar"

echo "Compilando e juntando as dependencias..."
mvn -q -DskipTests clean package dependency:copy-dependencies \
  -DincludeScope=runtime -DoutputDirectory=target/pacote
cp "target/$JAR" target/pacote/

OPCOES=(
  --type "$TIPO"
  --name AngelSignature
  --app-version "$VERSAO"
  --vendor "Anjos Tecnologia"
  --description "Assinatura eletronica de documentos PDF (Angel Signature)"
  --input target/pacote
  --main-jar "$JAR"
  --main-class sica.Aplicacao
  --java-options "-Dfile.encoding=UTF-8"
  --dest target/executavel
)
if [ "$SO" = linux ]; then
  OPCOES+=(--icon src/main/resources/painel/logo.png)
  [ "$TIPO" != app-image ] && OPCOES+=(--linux-shortcut --linux-menu-group Office)
fi

echo "Empacotando ($SO, $TIPO)..."
rm -rf target/executavel
jpackage "${OPCOES[@]}"

echo
echo "Pronto: $(ls -d target/executavel/* | tr '\n' ' ')"
echo "Ao abrir, o programa cria ~/AngelSignature (configuracao, banco, certificados e log)"
echo "e abre o painel no navegador."
