# syntax=docker/dockerfile:1
#
# Imagem unica do Angel Signature. A mesma imagem roda os dois programas Java:
#   - sica.server.Servidor  (servidor TCP do SiCA)
#   - sica.web.GatewayWeb   (painel, assinatura e verificacao via HTTP)
# O programa e escolhido pelo "command" do docker-compose.yml.

# ---------- Etapa 1: compilar com Maven ----------
FROM maven:3.9-eclipse-temurin-17-noble AS build
WORKDIR /build

# Copia primeiro so o pom.xml: enquanto as dependencias nao mudarem, o Docker
# reaproveita esta etapa e nao baixa tudo de novo a cada alteracao no codigo.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

COPY src ./src
# Os testes rodam fora do Docker (mvn clean package); aqui so compilamos.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -DskipTests \
 && mvn -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib

# ---------- Etapa 2: imagem final, so com o Java de execucao ----------
FROM eclipse-temurin:17-jre-noble

# openssl: gera os certificados de TESTE (selo, TLS e mTLS) na primeira execucao.
# fonts-dejavu-core: fontes para o Java desenhar imagens sem interface grafica.
RUN apt-get update \
 && apt-get install -y --no-install-recommends openssl fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*

# Usuario sem privilegios de administrador para rodar a aplicacao.
RUN useradd --system --create-home --home-dir /app angel
WORKDIR /app

COPY --from=build /build/target/angel-signature-*.jar /app/app.jar
COPY --from=build /build/target/lib /app/lib
COPY scripts/gerar-certificado-teste.sh scripts/gerar-certificado-https.sh \
     scripts/gerar-certificado-cliente.sh /app/scripts/
COPY docker/entrypoint.sh /app/entrypoint.sh

# Pastas de dados (viram volumes no docker-compose.yml).
RUN mkdir -p data storage server-files certs \
 && chmod 755 /app/entrypoint.sh /app/scripts/*.sh \
 && chown -R angel:angel /app

USER angel
ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["sica.web.GatewayWeb", "8080", "sica-tcp", "5050"]
