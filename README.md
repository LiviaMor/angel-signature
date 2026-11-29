# angel-signature

> **Angel Signature — Anjos Tecnologia**
> Serviço de assinatura eletrônica de documentos PDF, construído sobre o **SiCA**
> (Sistema de Compartilhamento de Arquivos via sockets TCP).

| | |
|---|---|
| **Projeto** | Projeto Integrador — PUC Goiás |
| **Curso** | Análise e Desenvolvimento de Sistemas |
| **Professor** | Prof. Esp. Thalles Bruno |
| **Alunos** | Livia, Kassia, Luciana, Igor e Gustavo |
| **Empresa parceira** | Angel Signature — Anjos Tecnologia |

---

## Sumário

- [Visão geral](#visão-geral)
- [Painel web](#painel-web)
- [Verificação pública](#verificação-pública)
- [O que torna a assinatura válida](#o-que-torna-a-assinatura-válida)
- [Arquitetura](#arquitetura)
- [Fluxo da assinatura](#fluxo-da-assinatura)
- [Tecnologias](#tecnologias)
- [Como executar](#como-executar)
- [Configuração (variáveis de ambiente)](#configuração-variáveis-de-ambiente)
- [API](#api)
- [Segurança](#segurança)
- [Testes](#testes)
- [Estrutura do projeto](#estrutura-do-projeto)
- [Status e próximos passos](#status-e-próximos-passos)
- [Validade jurídica e limitações](#validade-jurídica-e-limitações)
- [Termos de Privacidade e Uso](#termos-de-privacidade-e-uso)
- [Base do projeto: SiCA (sockets TCP)](#base-do-projeto-sica-sockets-tcp)

---

## Visão geral

O **angel-signature** permite que uma empresa envie um contrato em PDF para uma
ou mais pessoas assinarem pelo navegador, sem instalar nada e sem criar conta:

1. O **emissor** entra no painel web, envia o PDF e cadastra os signatários (nome,
   e-mail e posição da assinatura na página).
2. Cada **signatário** recebe por e-mail um **link único** (deep link), abre o
   documento no navegador, digita o nome, desenha a assinatura e confirma.
   Cada link assina **uma única vez**.
3. Quando todos assinam, o serviço gera o **PDF final**: com as assinaturas nos
   campos, uma **página de auditoria** e um **selo digital PAdES** com
   **carimbo de tempo** (RFC 3161).
4. O PDF final é enviado por e-mail a todos e publicado no servidor de arquivos
   do SiCA, onde pode ser listado e baixado.
5. **Qualquer pessoa** pode conferir o PDF final na página **pública** `/verify`, sem
   login: ela verifica o registro do arquivo, seu hash SHA-256 e a integridade do selo
   digital.

### O que é público e o que é interno

| Parte | Quem usa | Login? | Onde fica |
|---|---|---|---|
| **Painel** (Compartilhamento, Assinaturas, Auditoria) | Funcionário da empresa | **Sim**: usuário e senha | Porta **8081**, só na rede interna |
| **Página de assinatura** (`/assinar/{token}`) | Signatário | Não: o link único do e-mail é a credencial | Porta **8080**, pública |
| **Verificação** (`/verify`) | Qualquer pessoa | **Não** | Porta **8080**, pública |

O sistema continua **assinando**: o funcionário cria o documento e envia os convites
pelo painel (8081), e o signatário assina pelo link (8080). Quem abre só
`localhost:8080`, sem o link, é levado para a verificação, porque o painel não fica na
porta pública.

Tudo usa ferramentas **gratuitas**. O certificado digital usado é **de teste
(autoassinado)**; trocar por um certificado **A1 ICP-Brasil** real é apenas
configuração, sem alterar código.

---

## Painel web

O painel fica na **rede interna** (`http://localhost:8081`). O emissor entra com
**usuário e senha** e acessa três áreas:

| Área | O que faz |
|---|---|
| **Compartilhamento** | Envia, lista e baixa arquivos do servidor SiCA (sockets TCP) |
| **Assinaturas** | Cria o documento (título + PDF + signatários), envia ou reenvia os convites, finaliza e baixa o PDF assinado |
| **Auditoria** | Indicadores (enviados, aguardando, concluídos, recusados), **quem assinou** em cada documento e a trilha de eventos (data, signatário, IP, navegador, hash) |

A tela de entrada mostra a logo e o slogan *"Sua assinatura, protegida."*. O rodapé
traz links para os [Termos de Privacidade e Uso](#termos-de-privacidade-e-uso)
(`/termos`) e para a [verificação pública](#verificação-pública) (`/verify`). Os
signatários não usam o painel: eles abrem o link recebido por e-mail
(`/assinar/{token}`).

O frontend é HTML, CSS e JavaScript puros, com visual no estilo shadcn/ui (tema claro,
azul da logo). Os arquivos ficam em `src/main/resources/painel/` (emissor),
`src/main/resources/assinatura-web/` (signatário) e
`src/main/resources/verificacao-web/` (verificação). Os dados das APIs são inseridos
na página por `textContent`, e a política CSP bloqueia scripts e estilos inline.

---

## Verificação pública

A página `/verify` é **pública**: qualquer pessoa (o signatário, a outra parte do
contrato, um auditor) confere um PDF finalizado pelo Angel Signature **sem login**. Ela
fica na porta pública (`http://localhost:8080/verify`) e também é acessível pelo rodapé
do painel. Basta selecionar o PDF e clicar em **Verificar documento**. O resultado mostra autenticidade, integridade, registro, título e
identificador do envelope, hash SHA-256 e dados do carimbo de tempo, quando presente.

O servidor calcula o hash do arquivo enviado e o compara com o `sha256Final`
registrado no SQLite. Para aprovar, o envelope deve estar em `COMPLETED` e o
selo CMS/PAdES precisa ser válido, cobrir o documento inteiro e conter o
atributo `signing-certificate-v2`. O carimbo RFC 3161, quando presente, também
é verificado; com a TSA habilitada, é obrigatório.

Um PDF modificado não corresponde ao hash final registrado. O PDF original,
antes da finalização, também não é aprovado como PDF final assinado.

**Limitação:** a verificação não avalia a cadeia de confiança dos certificados
digitais nem comprova a identidade pessoal dos signatários.

---

## O que torna a assinatura válida

O desenho na tela é **apenas uma imagem**. A validade vem do **conjunto de
evidências** registrado pelo serviço:

| Evidência | O que prova |
|---|---|
| **Hash SHA-256** do documento, conferido no navegador e no servidor | O signatário assinou exatamente o documento que viu |
| **Link único e secreto** por signatário (guardado só como hash) | Acesso ao e-mail do signatário |
| **Nome digitado**, conferido com o do convite | Ato afirmativo de identificação |
| **Trilha de auditoria** imutável (data/hora, IP, navegador, hash) | Quem fez o quê e quando |
| **Selo digital PAdES** com o certificado do serviço | Qualquer alteração posterior no PDF é detectável |
| **Carimbo de tempo RFC 3161** (FreeTSA) | Quando o documento foi finalizado, atestado por terceiro |

---

## Arquitetura

```
 Navegador (signatário)          Emissor (painel web / curl)
   /assinar/{token}                 login + cookie JWT
   /verify (público)
        │  porta pública 8080            │  porta interna 8081 (só rede da empresa)
        ▼                                ▼
 ┌──────────────────────────────────────────────────────┐
 │              GatewayWeb (HTTP(S), Java)              │
 │   público: /assinar, /sign, /verify, /termos         │
 │   interno: painel, /auth, /envelopes, /api           │
 │                                                      │
 │   sica.assinatura                                    │
 │   ├── servico     regras: envelope, assinatura,      │
 │   │               finalização e verificação          │
 │   ├── pdf         PDFBox (imagens, manifesto)        │
 │   │               BouncyCastle (selo PAdES, RFC 3161)│
 │   ├── repositorio SQLite (dados + auditoria)         │
 │   └── email       console | Resend (API HTTP)        │
 └───────┬──────────────────┬──────────────────┬────────┘
         │                  │                  │
         ▼                  ▼                  ▼
   storage/<id>/      FreeTSA.org        server-files/
   original.pdf       (carimbo de        (PDF final visível no
   final.pdf          tempo)             LIST/DOWNLOAD do SiCA)
                                               ▲
                                               │ socket TCP
                                      Servidor SiCA / Cliente CLI
```

O `GatewayWeb` sobe **dois servidores HTTP**:

- **Público** (porta 8080, todas as interfaces): só o que o signatário precisa, ou seja,
  a página e a API de assinatura (`/assinar`, `/sign`), a verificação (`/verify`) e os
  termos. A raiz `/` redireciona para `/verify`. É a única porta que vai para a internet.
- **Interno** (porta 8081, endereço `PAINEL_ENDERECO`, padrão `127.0.0.1`): painel, login
  (`/auth`), envelopes do emissor (`/envelopes`) e compartilhamento do SiCA (`/api`). Fica
  na rede da empresa, e toda rota exige **sessão de usuário** (JWT em cookie).

Se o módulo de assinatura não subir (por exemplo, `JWT_SECRET` curto demais), as rotas
internas respondem 503: elas nunca ficam abertas sem login.

---

## Fluxo da assinatura

```mermaid
sequenceDiagram
    participant E as Emissor
    participant S as Angel Signature
    participant M as E-mail
    participant A as Signatário (navegador)
    participant T as FreeTSA

    E->>S: POST /envelopes (PDF)
    S->>S: SHA-256, grava original, auditoria
    E->>S: POST /envelopes/{id}/signers
    E->>S: POST /envelopes/{id}/send
    S->>M: convite com link único
    M->>A: e-mail
    A->>S: GET /assinar/{token} (página) e /sign/{token}
    S-->>A: dados, páginas do PDF, hash
    A->>A: confere o SHA-256 do PDF no navegador
    A->>S: POST /sign/{token} (nome, hash, aceite, PNG)
    S->>S: valida e grava a assinatura (uma única vez)
    Note over S: quando o último assina
    S->>S: insere assinaturas + página de auditoria
    S->>T: pede carimbo de tempo
    T-->>S: token RFC 3161
    S->>S: selo PAdES, grava final.pdf, COMPLETED
    S->>M: PDF final para todos
```

Estados do envelope: `DRAFT → SENT → COMPLETED` (desvios: `DECLINED` quando um
signatário recusa; `EXPIRED` e `CANCELED` previstos).
Estados do signatário: `PENDING → VIEWED → SIGNED` (ou `DECLINED`).

---

## Tecnologias

| Camada | Tecnologia |
|---|---|
| Linguagem / build | Java 17 + Maven |
| Servidor HTTP | `com.sun.net.httpserver` (JDK) |
| PDF (imagens, página de auditoria, renderização) | Apache PDFBox 3.0.8 |
| Selo PAdES e carimbo de tempo | BouncyCastle 1.87 |
| Banco de dados | SQLite (`sqlite-jdbc` 3.54.1.0) |
| Carimbo de tempo | [FreeTSA.org](https://freetsa.org) (RFC 3161) |
| E-mail | Console, SMTP local com [Mailpit](https://mailpit.axllent.org) (desenvolvimento) ou [Resend](https://resend.com) (API HTTP) |
| Ambiente local | `scripts/iniciar.sh` ou Docker + Docker Compose (opcional) |
| Programa instalável | `jpackage` (JDK 17), com Java embutido |
| Certificado de teste | OpenSSL (`scripts/gerar-certificado-teste.sh`) |
| Testes | JUnit 6 |
| Frontend (painel, signatário e verificação pública) | HTML + CSS + JavaScript puro, sem frameworks, visual no estilo shadcn/ui |

---

## Como executar

Há três formas de rodar o projeto: **com Docker** (opção A), **sem Docker**, com Java e
Maven na máquina (opção B, `scripts/iniciar.sh`), ou como **programa instalável** (opção C,
para entregar à empresa). O Docker é opcional. Não rode as duas ao mesmo tempo,
porque elas usam as mesmas portas.

### Os dois links que você vai usar

| Link | Para quê |
|---|---|
| **http://localhost:8081** | **Painel do emissor** (interno): login com usuário e senha |
| **http://localhost:8080** | **Páginas públicas**: assinatura (link do e-mail) e verificação (`/verify`) |
| **http://localhost:8025** | **Caixa de entrada dos e-mails (Mailpit)**: para conferir se os convites e o PDF final foram enviados e abrir o link de assinatura |

Se o `.env` tiver `HTTPS_KEYSTORE_PATH` definido, as duas portas usam **HTTPS**: abra
`https://localhost:8081` e `https://localhost:8080` (o navegador avisa sobre o certificado
de teste; aceite o aviso ou importe `certs/ac-teste.crt`). Com HTTPS ligado, `http://` não
responde.

O link dos e-mails só funciona quando o Mailpit está rodando. Ele sobe sozinho com o
Docker; sem Docker, veja a opção B abaixo.

---

### Opção A: com Docker (opcional)

**Pré-requisito:** [Docker Desktop](https://www.docker.com/products/docker-desktop/)
instalado e **aberto**.

**1. Subir tudo**, na pasta do projeto:

```bash
docker compose up --build
```

Na primeira vez demora alguns minutos (baixa as imagens e compila o projeto). Está pronto
quando aparecer:

```
gateway-1  | [Gateway] Paginas publicas (assinatura e /verify) em http://localhost:8080
```

Sobem três serviços. A web roda em **HTTP** (ambiente local); o canal entre o gateway e o
servidor TCP usa **TLS com mTLS** (veja [Segurança](#segurança)):

| Serviço | Endereço | O que é |
|---|---|---|
| `gateway` | http://localhost:8081 (interno) e http://localhost:8080 (público) | Painel com login; páginas de assinatura e verificação |
| `mailpit` | http://localhost:8025 | Caixa de entrada local: **todo e-mail fica aqui, nada sai para a internet** |
| `sica-tcp` | `localhost:5050` | Servidor TCP do SiCA |

**2. Entrar no painel:** abra http://localhost:8081 e entre com o usuário `admin`
(ou `ADMIN_USER` do `.env`) e a senha:

- se o `.env` tiver `ADMIN_PASSWORD`, é ela;
- senão, uma senha aleatória é gerada na primeira subida e aparece **uma única vez** no log:
  `docker compose logs gateway | grep "Primeiro acesso"`.

A senha só é usada para criar o primeiro usuário; o banco guarda apenas o hash. Para
começar do zero, `docker compose down -v` apaga o banco junto com os outros dados.

**3. Testar o envio de e-mail:** na aba **Assinaturas**, crie um documento com um
signatário (pode ser um e-mail inventado, como `fulano@exemplo.com`) e clique em
**Criar e enviar convites**. Depois abra http://localhost:8025: o convite aparece na
caixa de entrada. Abra o e-mail e clique no link para assinar. Quando todos assinarem,
o e-mail **"Documento assinado"** chega com o PDF final anexado.

**Comandos úteis:**

| Comando | O que faz |
|---|---|
| `Ctrl+C` ou `docker compose down` | Para tudo (os dados são mantidos) |
| `docker compose up -d --build` | Sobe em segundo plano, liberando o terminal |
| `docker compose logs -f gateway` | Mostra o log do gateway |
| `docker compose down -v` | Para tudo e **apaga os dados** (banco, PDFs e certificado de teste) |
| `TSA_URL=none docker compose up --build` | Sobe sem carimbo de tempo, para trabalhar **sem internet** |

**Observações:**
- Os certificados **de teste** (selo do PDF, TLS do servidor TCP e certificado de cliente do
  mTLS) são gerados sozinhos na primeira subida, pelo serviço `certs`, e ficam no volume
  `certs`. Nenhum passo manual.
- O carimbo de tempo usa o FreeTSA, que precisa de internet.
- No Docker o e-mail é **sempre** o Mailpit (`EMAIL_PROVIDER=smtp`, fixo no
  `docker-compose.yml`). O Resend não é usado.

---

### Opção B: sem Docker

**Pré-requisitos:**
- **JDK 17+** e **Maven** (`java -version`, `mvn -version`);
- **OpenSSL**, para gerar o certificado de teste;
- internet para o carimbo de tempo do FreeTSA (ou `TSA_URL=none` para trabalhar offline).

**1. Compilar e testar**

```bash
mvn clean package
```

> **Atalho:** `scripts/iniciar.sh` faz os passos 2, 3 e 5 sozinho: cria o `.env` com chave e
> senhas geradas, gera os certificados, compila e sobe os dois servidores (Ctrl+C encerra).

**2. Gerar os certificados de teste**

```bash
scripts/gerar-certificado-teste.sh certs     # AC de teste + certificado do selo PAdES
scripts/gerar-certificado-https.sh certs     # TLS do servidor TCP (emitido pela mesma AC)
scripts/gerar-certificado-cliente.sh certs   # certificado de cliente (mTLS) do gateway e da CLI
```

Cada script pede uma senha e cria, em `certs/`:

- `ac-teste.crt`: AC de teste (pública);
- `servico.p12`: certificado usado no selo dos PDFs;
- `https.p12`: certificado TLS do servidor TCP (`localhost`, `127.0.0.1`);
- `cliente.p12`: certificado de cliente, exigido pelo servidor TCP (mTLS). Para outra
  máquina, gere um com outro nome: `scripts/gerar-certificado-cliente.sh certs "" maquina2`.

A pasta `certs/` está no `.gitignore` e **nunca deve ser versionada**.

**3. Configurar as variáveis**

```bash
cp .env.example .env
# edite o .env: ADMIN_PASSWORD (mín. 12 caracteres), JWT_SECRET (openssl rand -hex 32)
# e as senhas do passo 2 (SIGNING_CERT_PASSWORD, SICA_TLS_KEYSTORE_PASSWORD e
# SICA_CLIENT_KEYSTORE_PASSWORD)
```

O `.env` está no `.gitignore` e **nunca deve ser versionado**. As variáveis são lidas
**apenas na inicialização**: depois de editar o `.env`, rode `source .env` e reinicie o
gateway.

**4. Escolher para onde vão os e-mails** (variável `EMAIL_PROVIDER` no `.env`):

| Valor | Onde você vê o e-mail |
|---|---|
| `console` (padrão) | No **terminal do gateway**: nenhum e-mail é enviado; o texto e o link de assinatura são impressos ali |
| `smtp` | Na caixa de entrada **http://localhost:8025**. Precisa do Mailpit rodando: `docker compose up -d mailpit` (ou `docker run -p 1025:1025 -p 8025:8025 axllent/mailpit`), com `SMTP_HOST=localhost` e `SMTP_PORT=1025` |
| `resend` | Na caixa de e-mail **real** do destinatário. Exige `RESEND_API_KEY`; sem domínio verificado, o Resend só entrega ao e-mail da própria conta |

**5. Subir o serviço**, em dois terminais:

```bash
# terminal 1: servidor TCP do SiCA (área de compartilhamento)
source .env
mvn exec:java -Dexec.mainClass=sica.server.Servidor -Dexec.args="5050"

# terminal 2: gateway web (painel + assinatura)
source .env
mvn exec:java -Dexec.mainClass=sica.web.GatewayWeb -Dexec.args="8080 localhost 5050 8081"
# [Gateway] Painel interno em http://localhost:8081
# [Gateway] Paginas publicas (assinatura e /verify) em http://localhost:8080
```

Não feche os terminais: fechar desliga o servidor (e o navegador passa a mostrar
"Failed to fetch").

**Sobre HTTPS:** localmente o servidor roda em **HTTP**, sem certificado TLS. O HTTPS
(`HTTPS_KEYSTORE_PATH`) é para **produção**, com um certificado real. Para testar o HTTPS
mesmo assim, aponte `HTTPS_KEYSTORE_PATH` para o `certs/https.p12`. O canal TCP do SiCA
usa TLS sempre, com variáveis próprias (`SICA_TLS_*`).

---

### Opção C: programa instalável (Mac, Windows e Linux)

Para entregar à empresa: um programa comum, com o **Java embutido** (sem Java, Maven,
OpenSSL nem Docker na máquina de quem usa). Ele é gerado pelo `jpackage` do JDK, que só
cria o instalador do sistema em que roda:

| Sistema | Comando (na pasta do projeto) | Resultado em `target/executavel/` |
|---|---|---|
| macOS | `scripts/gerar-executavel.sh` | `AngelSignature-1.0.0.dmg` (ou `app-image`, `pkg`) |
| Linux | `scripts/gerar-executavel.sh deb` | pacote `.deb` (ou `app-image`, `rpm`) |
| Windows | `powershell -ExecutionPolicy Bypass -File scripts\gerar-executavel.ps1` | pasta e `.zip` com `AngelSignature.exe` (ou `-Tipo exe`/`msi`, com WiX) |

Para gerar os três de uma vez: aba **Actions** do GitHub, workflow **Executáveis**, botão
*Run workflow*. Os arquivos ficam em *Artifacts*.

Ao abrir, o programa (`sica.Aplicacao`) faz sozinho o que o `iniciar.sh` faz: cria a pasta
`~/AngelSignature` com o `config.env` (senhas sorteadas, incluindo a do `admin`), gera os
certificados de teste **em Java** (BouncyCastle, sem OpenSSL), sobe o servidor de arquivos
e o gateway num único processo, grava o log em `logs/angel-signature.log` e abre o painel
em http://localhost:8081. Guia para usuários em [`docs/COMO-FUNCIONA.md`](docs/COMO-FUNCIONA.md).

---

### Criar e enviar um envelope pela API

Vale para todas as opções. O caminho mais simples é o **painel web** (aba Assinaturas).
Pela API, o equivalente é:

```bash
# Entra e guarda o cookie de sessão (JWT) em sessao.txt
curl -c sessao.txt --data-urlencode "login=$ADMIN_USER" \
     --data-urlencode "senha=$ADMIN_PASSWORD" http://localhost:8081/auth/login

# Cria o envelope com o PDF
curl -b sessao.txt \
     -F "titulo=Contrato de Prestação de Serviços" \
     -F "arquivo=@contrato.pdf" \
     http://localhost:8081/envelopes
# -> {"id":"<ID>", "sha256Original":"...", "status":"DRAFT", ...}

# Adiciona um signatário (coordenadas em pontos do PDF, origem no canto inferior esquerdo)
curl -b sessao.txt \
     -d "nome=Fulano de Tal" -d "email=fulano@exemplo.com" \
     -d pagina=1 -d x=72 -d y=100 -d largura=200 -d altura=60 \
     http://localhost:8081/envelopes/<ID>/signers

# Envia os convites
curl -b sessao.txt -X POST \
     http://localhost:8081/envelopes/<ID>/send
```

Abra o link de assinatura (`http://localhost:8080/assinar/<token>`), que está no e-mail do
Mailpit (http://localhost:8025) ou, com `EMAIL_PROVIDER=console`, no terminal do gateway.
Assine e, ao final, baixe o PDF selado:

```bash
curl -b sessao.txt -o final.pdf \
     http://localhost:8081/envelopes/<ID>/download

# Encerra a sessão (o token deixa de valer na hora) e apaga o arquivo
curl -b sessao.txt -X POST http://localhost:8081/auth/logout && rm sessao.txt
```

### Verificar o documento final

Abra `http://localhost:8080/verify`, escolha o `final.pdf` e clique em
**Verificar documento**. Também é possível consultar a API pública:

```bash
curl -F "arquivo=@final.pdf" \
     http://localhost:8080/verify
```

A resposta contém `autentico`, `integro`, `registrado`, `sha256`,
`envelopeId`, `titulo`, `carimboPresente`, `carimboValido`, `dataCarimbo` e
`motivo`. A API responde HTTP `200` tanto para um PDF aprovado quanto para
um PDF rejeitado; o resultado está no campo `autentico`. Arquivos inválidos
retornam `400`; arquivos acima do limite retornam `413`.

> **Leitores de PDF:** com o certificado de teste, o Adobe Reader mostra o selo
> como "não confiável" até que `certs/ac-teste.crt` seja importado como
> certificado confiável. Isso é esperado em demonstrações.

---

## Configuração (variáveis de ambiente)

> Referência completa (obrigatoriedade, o que acontece quando falta, perfis de uso) e o padrão de
> arquitetura em [`docs/AMBIENTE-E-ARQUITETURA.md`](docs/AMBIENTE-E-ARQUITETURA.md).

| Variável | Padrão | Descrição |
|---|---|---|
| `ADMIN_USER` | `admin` | Login do primeiro administrador (criado só se o banco não tiver usuários) |
| `ADMIN_PASSWORD` | — | Senha inicial desse administrador (mín. 12 caracteres). Sem ela, uma aleatória é gerada e mostrada uma vez no log |
| `JWT_SECRET` | — | Segredo HS256 das sessões (mín. 32 bytes). Sem ele, um aleatório por execução (as sessões caem ao reiniciar) |
| `SESSAO_MINUTOS` | `30` | Validade da sessão do emissor (máximo 720) |
| `PAINEL_ENDERECO` | `127.0.0.1` | Endereço do servidor interno (painel). Use o IP da rede interna para acesso de outros computadores |
| `HTTPS_KEYSTORE_PATH` | — | Certificado TLS do servidor (`.p12`), **só em produção**. Sem ele o servidor usa HTTP (padrão local) |
| `HTTPS_KEYSTORE_PASSWORD` | — | Senha do certificado TLS |
| `SIGNING_CERT_PATH` | — | Arquivo `.p12`/`.pfx` do certificado. Sem ele, a finalização fica desativada |
| `SIGNING_CERT_PASSWORD` | — | Senha do `.p12` |
| `TSA_URL` | `https://freetsa.org/tsr` | Servidor RFC 3161. `none` desativa (só desenvolvimento) |
| `BASE_URL` | `http://localhost:8080` | Endereço público usado nos links dos e-mails |
| `EMAIL_PROVIDER` | `console` | `console` (só imprime no terminal), `smtp` (servidor local, ex.: Mailpit) ou `resend` (envia de verdade) |
| `SMTP_HOST` | `localhost` | Servidor SMTP (com `EMAIL_PROVIDER=smtp`; no Docker é `mailpit`) |
| `SMTP_PORT` | `1025` | Porta SMTP (com `EMAIL_PROVIDER=smtp`) |
| `RESEND_API_KEY` | — | Chave do Resend (obrigatória com `EMAIL_PROVIDER=resend`) |
| `EMAIL_FROM` | `Angel Signature <onboarding@resend.dev>` | Remetente |
| `SICA_DB_PATH` | `data/assinatura.db` | Banco SQLite |
| `SICA_STORAGE_DIR` | `storage` | PDFs originais e finais |
| `SICA_SERVER_FILES_DIR` | `server-files` | Onde o PDF final é publicado para o SiCA (`none` desativa) |
| `MAX_PDF_BYTES` | `20971520` (20 MB) | Tamanho máximo do PDF |
| `TOKEN_VALIDADE_DIAS` | `7` | Validade do link de assinatura |
| `SICA_TLS_CA` | `certs/ac-teste.crt` | AC em que cliente e servidor TCP confiam (valida o servidor e, no mTLS, o cliente) |
| `SICA_TLS_KEYSTORE_PATH` | `certs/https.p12` | Certificado TLS do servidor TCP (se ausente, usa `HTTPS_KEYSTORE_PATH`) |
| `SICA_TLS_KEYSTORE_PASSWORD` | — | Senha do certificado do servidor TCP (obrigatória para o servidor TCP subir) |
| `SICA_CLIENT_KEYSTORE_PATH` | `certs/cliente.p12` | Certificado de cliente apresentado ao servidor TCP (mTLS) |
| `SICA_CLIENT_KEYSTORE_PASSWORD` | — | Senha do certificado de cliente (obrigatória para o gateway e a CLI) |

> **Resend:** sem domínio verificado, o Resend só entrega e-mails ao endereço da
> própria conta. Para enviar a outras pessoas é preciso verificar um domínio.
> Não é necessário MCP: o serviço chama a API HTTP do Resend diretamente.

---

## API

### Login do emissor (servidor interno)

| Método | Rota | Descrição |
|---|---|---|
| POST | `/auth/login` | Formulário `login` e `senha`; grava o JWT no cookie `angel_sessao` (`HttpOnly`, `SameSite=Strict`) |
| POST | `/auth/logout` | Revoga a sessão e apaga o cookie |
| GET | `/auth/me` | Usuário da sessão atual (401 sem sessão) |

### Emissor (servidor interno, exige sessão)

| Método | Rota | Descrição |
|---|---|---|
| GET | `/envelopes` | Lista os envelopes (mais recentes primeiro, até 200) com seus signatários |
| POST | `/envelopes` | Cria envelope (multipart: `titulo`, `arquivo`) |
| GET | `/envelopes/{id}` | Status do envelope e dos signatários |
| POST | `/envelopes/{id}/signers` | Adiciona signatário (`nome`, `email`, `pagina`, `x`, `y`, `largura`, `altura`) |
| POST | `/envelopes/{id}/send` | Envia ou reenvia convites (o reenvio invalida os links anteriores) |
| POST | `/envelopes/{id}/finalize` | Repete a finalização (ex.: se a TSA estava fora do ar) |
| GET | `/envelopes/{id}/download` | Baixa o PDF final selado |
| GET | `/envelopes/{id}/audit` | Trilha de auditoria (JSON) |

### Compartilhamento SiCA (servidor interno, exige sessão)

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/list` | Lista os arquivos do servidor TCP |
| POST | `/api/upload` | Envia um arquivo (multipart) |
| GET | `/api/download?nome=...` | Baixa um arquivo |

### Páginas

| Método | Rota | Servidor | Descrição |
|---|---|---|---|
| GET | `/` | interno | Painel do emissor (pede usuário e senha) |
| GET | `/` | público | Redireciona para `/verify` |
| GET | `/termos` | ambos | Termos de Privacidade e Uso |
| GET | `/verify` | ambos | Página pública de verificação de documentos |

### Signatário (servidor público; o token do link é a credencial)

| Método | Rota | Descrição |
|---|---|---|
| GET | `/assinar/{token}` | Página de assinatura (deep link) |
| GET | `/sign/{token}` | Dados do convite (registra a visualização) |
| GET | `/sign/{token}/documento` | PDF original |
| GET | `/sign/{token}/paginas/{n}` | Página renderizada em PNG |
| POST | `/sign/{token}` | Assina (multipart: `nome`, `sha256`, `aceite=true`, `assinatura` PNG) |
| POST | `/sign/{token}/decline` | Recusa com `motivo` |
| GET | `/sign/{token}/final` | PDF final, após a conclusão |

### Verificação pública (sem login)

| Método | Rota | Descrição |
|---|---|---|
| POST | `/verify` | Verifica o PDF final enviado por multipart (`arquivo`) |

Exemplo de resposta para um PDF final aprovado (valores ilustrativos):

```json
{
  "autentico": true,
  "integro": true,
  "registrado": true,
  "carimboPresente": true,
  "carimboValido": true,
  "sha256": "<SHA-256>",
  "envelopeId": "<UUID>",
  "titulo": "Contrato",
  "dataCarimbo": "<data ISO 8601>",
  "motivo": null
}
```

Falhas de autenticidade também retornam HTTP `200`, com `autentico: false`
e o campo `motivo` preenchido. A validação não inclui a cadeia de confiança
dos certificados.

Erros seguem o formato `{"erro": "mensagem"}`, com códigos HTTP 400, 401, 404,
405, 409, 410 (link expirado), 413, 429 (limite de requisições) e 503
(finalização temporariamente indisponível).

---

## Segurança

- **Comunicação cifrada (HTTPS/TLS):** o servidor usa o `HttpsServer` do JDK,
  aceitando apenas **TLS 1.3 e TLS 1.2**. Toda a troca entre o navegador
  (cliente) e o servidor (documentos, assinaturas, links) é cifrada, e o
  certificado do servidor impede que um intermediário se passe por ele. Testado:
  TLS 1.3 negociado, TLS 1.1 recusado, HTTP simples recusado e cliente que não
  confia no certificado recusado.
- **Tokens** de 32 bytes (`SecureRandom`), armazenados **apenas como hash**.
- **Assinatura única** garantida por atualização atômica no banco, testada com
  requisições simultâneas.
- **Auditoria imutável**: triggers do SQLite bloqueiam `UPDATE` e `DELETE`.
- **Original nunca sobrescrito**; o PDF final é um arquivo novo com hash próprio.
- **Chave privada fora do repositório** (`certs/`, `*.p12`, `*.pfx` no `.gitignore`).
- **Validação de entrada**: PDF por assinatura de bytes e leitura completa; PNG
  com limite de dimensões antes de decodificar; tamanho máximo de requisição;
  nomes de arquivo nunca usados em caminhos (sem *path traversal*).
- **Página do signatário** com CSP restritiva, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer` e `Cache-Control: no-store`.
- **Limite de requisições** por IP nas rotas públicas.
- **Rotas do SiCA protegidas:** `/api/list`, `/api/upload` e `/api/download` exigem a chave de
  administrador (sem ela respondem 401). O painel mantém a chave só na sessão do navegador.
- **Painel** com CSP restritiva (`script-src`/`style-src` apenas `self`), `X-Frame-Options: DENY`
  e `no-store`.
- **Verificação pública:** o envio de PDF em `/verify` tem limite de tamanho,
  validação do tipo de arquivo, CSP restritiva e `Cache-Control: no-store`.
  Não comprova a cadeia de confiança dos certificados nem a identidade pessoal.
- **Canal TCP do SiCA com TLS e mTLS** (classe `sica.common.Tls`, TLS 1.3 e 1.2):
  - o **servidor** apresenta o `https.p12` e não sobe sem ele (não há modo texto puro);
  - o **cliente** (CLI e gateway) confia **apenas** na AC de `SICA_TLS_CA` e confere o nome do
    servidor no certificado;
  - **mTLS:** o servidor exige que o cliente apresente um certificado emitido pela mesma AC
    (`setNeedClientAuth(true)`). Sem ele, a conexão cai no handshake, antes de qualquer
    `LIST`, `UPLOAD` ou `DOWNLOAD`. Funciona como um crachá;
  - o protocolo (`LIST`, `UPLOAD`, `DOWNLOAD`, `SAIR`) não mudou: o TLS fica por baixo;
  - testado em `TlsTest`: conversa cifrada, AC desconhecida recusada, nome de host diferente
    recusado, texto puro sem resposta útil, cliente sem certificado e cliente de outra AC
    recusados.
- **Limite conhecido:** o mTLS identifica a **máquina ou aplicação**, não a pessoa. Quem tiver o
  `cliente.p12` e a senha entra, então proteja o arquivo. Não há revogação individual (para
  cortar um cliente, troque a AC). Mantenha a porta 5050 em rede interna e **não a exponha à
  internet**.
- **Login do emissor com JWT** (rede interna):
  - senha guardada só como hash **PBKDF2-HMAC-SHA256** (600 mil iterações, sal aleatório),
    mínimo de 12 caracteres;
  - **JWT HS256** (biblioteca Nimbus JOSE+JWT) com validade curta (30 min), emissor,
    `jti` e algoritmo fixos; `alg=none`, assinatura inválida, conteúdo alterado e token
    expirado são recusados;
  - o token fica num cookie **`HttpOnly`** (o JavaScript não o lê, então um XSS não o
    rouba), **`SameSite=Strict`** e `Secure` quando há HTTPS;
  - **CSRF**: além do `SameSite`, requisições que alteram dados vindas de outra origem
    (`Origin`/`Sec-Fetch-Site`) são recusadas;
  - **logout real**: o `jti` é revogado no banco até o token expirar; conta desativada
    perde a sessão na próxima requisição;
  - **força bruta**: 10 tentativas por minuto por IP (429) e bloqueio da conta por
    15 minutos após 5 falhas seguidas; mensagem única ("usuário ou senha inválidos")
    e tempo de resposta igual para usuário inexistente;
  - **auditoria**: `auth_events` (login, falha, bloqueio, logout) é somente inserção, e
    cada evento de envelope registra o **usuário** que o causou.
- **Separação público × interno:** a porta pública (8080) só tem as rotas do signatário,
  `/verify` e os termos; o painel e as rotas do emissor existem apenas na porta interna
  (8081), que por padrão escuta só em `127.0.0.1`.
- **Em produção:** publique **só a porta 8080**, atrás de um proxy com HTTPS. A 8081 fica na
  rede da empresa (ou VPN) e também deve usar HTTPS (`HTTPS_KEYSTORE_PATH`), porque a senha e
  o cookie de sessão trafegam por ela; com HTTPS o cookie recebe `Secure` automaticamente.

---

## Testes

```bash
mvn clean package
```

O último build de backend informado executou **154 testes** JUnit, sem falhas,
erros ou testes ignorados, incluindo:

- servidor HTTPS: TLS válido, recusa de HTTP simples, de TLS antigo e de
  certificado não confiável;
- assinatura com hash diferente, link expirado, segunda assinatura e oito
  assinaturas simultâneas do mesmo link (apenas uma é aceita);
- adulteração de 1 byte e conteúdo acrescentado depois do selo (detectados);
- TSA fora do ar (a assinatura não se perde e a finalização pode ser repetida);
- fluxo HTTP completo com certificado `.p12` e uma TSA RFC 3161 local;
- listagem de envelopes e proteção das rotas pela sessão do emissor;
- login: hash de senha, JWT (expirado, adulterado, `alg=none`, outro segredo), cookie
  `HttpOnly`/`SameSite`, logout com revogação, bloqueio após 5 falhas, limite por IP,
  origem cruzada recusada e porta pública sem rotas internas;
- verificação de PDF final válido, original não selado, PDF adulterado,
  carimbo obrigatório ou opcional e respostas da API HTTP pública.

A Etapa 5 acrescentou **18 testes**: 12 em `VerificacaoServicoTest` e 6 em
`VerificacaoApiTest`. A interface web ainda requer validação no navegador.

O PDF final também foi validado com uma ferramenta externa (`pdfsig`, do
poppler): *"Signature is Valid"* e *"Total document signed"*.

---

## Estrutura do projeto

```
angel-signature/
├── pom.xml
├── Dockerfile                           # imagem única (servidor TCP e gateway)
├── docker-compose.yml                   # ambiente local: gateway + SiCA TCP + Mailpit
├── docker/entrypoint.sh                 # gera os certificados de teste e inicia o Java
├── scripts/iniciar.sh                   # sobe tudo sem Docker (cria .env e certificados na 1ª vez)
├── scripts/gerar-executavel.sh          # programa instalável para macOS e Linux (jpackage)
├── scripts/gerar-executavel.ps1         # programa instalável para Windows (jpackage)
├── .github/workflows/executaveis.yml    # gera os três instaladores no GitHub Actions
├── scripts/gerar-certificado-teste.sh   # AC de teste + certificado do serviço
├── scripts/gerar-certificado-https.sh   # certificado TLS do servidor (TCP e, em produção, web)
├── scripts/gerar-certificado-cliente.sh # certificado de cliente (mTLS)
├── .env.example                         # modelo das variáveis de ambiente (o .env não é versionado)
├── docs/
│   ├── PLANO-ASSINATURA.md              # plano e decisões de implementação
│   ├── AMBIENTE-E-ARQUITETURA.md        # variáveis de ambiente e padrão de arquitetura
│   ├── ESTADO-ATUAL.md                  # como o projeto está hoje × escopo (entrevista e plano)
│   ├── COMO-FUNCIONA.md                 # guia humanizado: o problema da Angel e como o sistema resolve
│   └── interface-web.png
├── src/main/java/sica/
│   ├── assinatura/                      # módulo de assinatura eletrônica
│   │   ├── config/      Configuracao (variáveis de ambiente)
│   │   ├── modelo/      Envelope, Signatario, EventoAuditoria...
│   │   ├── repositorio/ SQLite (JDBC)
│   │   ├── servico/     envelopes, signatários, assinatura, finalização, verificação
│   │   ├── pdf/         montagem, selo PAdES, carimbo de tempo, verificação
│   │   ├── email/       console, SMTP (Mailpit) e Resend
│   │   ├── seguranca/   hashes e tokens
│   │   └── web/         rotas HTTP do emissor, signatário e verificação
│   ├── server/          servidor TCP do SiCA
│   ├── client/          cliente CLI do SiCA
│   ├── common/          protocolo TCP e TLS/mTLS (Tls)
│   └── web/             GatewayWeb (HTTP), PainelWeb (painel), ServidorHttp (TLS)
├── src/main/resources/painel/           # painel do emissor, logo e /termos (HTML/CSS/JS)
├── src/main/resources/assinatura-web/   # página do signatário (HTML/CSS/JS)
├── src/main/resources/verificacao-web/  # página pública /verify (HTML/CSS/JS)
└── src/test/java/                       # testes JUnit
```

---

## Status e próximos passos

| Etapa | Situação |
|---|---|
| 0. Fundação (Maven, SQLite, certificado de teste) | ✅ Concluída |
| 1. Envelopes e hash | ✅ Concluída |
| 2. Signatários e envio de convites | ✅ Concluída |
| 3. Tela do signatário e assinatura única | ✅ Concluída |
| 4. PDF final com selo PAdES e carimbo de tempo | ✅ Concluída |
| Comunicação segura (HTTPS/TLS no servidor web) | ✅ Concluída |
| Painel web do emissor (compartilhamento, assinaturas e auditoria) | ✅ Concluído |
| Termos de Privacidade e Uso (`/termos`) | ✅ Publicado — falta revisão jurídica e definir o contato do encarregado |
| Rotas do SiCA protegidas por chave | ✅ Concluída |
| 5. Verificação pública (`GET`/`POST /verify`) e página de consulta | ✅ Implementada — 18 testes novos |
| TLS no canal TCP do SiCA (cliente de linha de comando, gateway e servidor) | ✅ Concluída |
| mTLS no canal TCP (servidor exige certificado do cliente) | ✅ Concluída |
| Login do emissor com JWT e separação das portas pública e interna | ✅ Concluída |
| 6. Expiração e cancelamento de envelopes | ⏳ Pendente |

Melhorias futuras de autenticação: **tela para cadastrar outros usuários** (a tabela já
tem papéis `ADMIN` e `EMISSOR`; hoje só o primeiro administrador é criado), **troca de
senha pelo painel** e **segundo fator (TOTP)**.

Ideias para o futuro: código OTP além do link, ordem de assinatura, marcação visual dos
campos de assinatura no PDF, webhooks, exclusão/retenção de dados, OCR para PDFs
escaneados e assinatura qualificada ICP-Brasil do signatário.
Detalhes em [`docs/PLANO-ASSINATURA.md`](docs/PLANO-ASSINATURA.md).

---

## Validade jurídica e limitações

- Trata-se de **assinatura eletrônica** (simples/avançada), nos termos da
  **MP 2.200-2/2001** e da **Lei 14.063/2020**. Não é assinatura qualificada
  ICP-Brasil do signatário.
- O selo PAdES é do **serviço**, não do signatário: ele garante integridade e
  data, não a identidade pessoal.
- A identificação baseia-se no **acesso ao e-mail**. Quem receber o link
  encaminhado consegue assinar; por isso o link é pessoal, expira e o nome
  digitado é registrado.
- O certificado incluído é **de teste**. Em produção, use um certificado A1 da
  empresa e HTTPS.
- A página pública `/verify` comprova o registro e a integridade criptográfica
  do PDF final, mas não a confiança na cadeia de certificados nem a identidade
  pessoal dos signatários.

---

## Termos de Privacidade e Uso

A página `/termos` descreve, com base no que o sistema realmente faz: os dados tratados
(nome, e-mail, imagem da assinatura, IP, navegador, hash), finalidades e bases legais da LGPD,
compartilhamento (Resend e FreeTSA), medidas de segurança, validade das assinaturas,
retenção e direitos do titular. É uma **versão de demonstração** e deve ser revisada pela
área jurídica da Anjos Tecnologia antes de uso comercial. Falta definir o e-mail do
encarregado de dados (marcador em `src/main/resources/painel/termos.html`).

---

## Base do projeto: SiCA (sockets TCP)

O angel-signature nasceu do **SiCA — Sistema de Compartilhamento de Arquivos**,
atividade da disciplina de Desenvolvimento de Software Cliente/Servidor.
O SiCA continua funcionando de forma independente:

| Requisito original | Onde é atendido |
|---|---|
| Sockets TCP entre cliente e servidor | `Servidor`, `ClienteHandler`, `Cliente` |
| Enviar arquivo (upload) | Comando `UPLOAD` |
| Listar arquivos | Comando `LIST` |
| Baixar arquivo (download) | Comando `DOWNLOAD` |
| Várias conexões | Uma thread por cliente (`ClienteHandler`) |

### Protocolo TCP

| Comando | Cliente envia | Servidor responde |
|---|---|---|
| `LIST` | `"LIST"` | `int qtd` + `qtd` × (`String nome`, `long tamanho`) |
| `UPLOAD` | `"UPLOAD"`, `String nome`, `long tamanho`, bytes | `String status`, `String mensagem` |
| `DOWNLOAD` | `"DOWNLOAD"`, `String nome` | `String status`; se `OK`: `long tamanho` + bytes |
| `SAIR` | `"SAIR"` | encerra a conexão |

### Executar o SiCA

```bash
mvn clean package

# Servidor TCP (no macOS a porta 5000 costuma estar ocupada pelo AirPlay; use 5050)
mvn exec:java -Dexec.mainClass=sica.server.Servidor -Dexec.args="5050"

# Cliente de linha de comando (outro terminal; precisa do certificado de cliente, mTLS)
source .env
mvn exec:java -Dexec.mainClass=sica.client.Cliente -Dexec.args="localhost 5050"

# Interface web (outro terminal): http://localhost:8081 (aba Compartilhamento; pede usuário e senha)
source .env
mvn exec:java -Dexec.mainClass=sica.web.GatewayWeb -Dexec.args="8080 localhost 5050"
```

Os PDFs finais assinados são publicados em `server-files/` e aparecem
automaticamente no `LIST` e no `DOWNLOAD` do SiCA.

---

© Angel Signature — Anjos Tecnologia · Projeto Integrador PUC Goiás
cd /Users/liviamor/Developer/cliente-server
  source .env
  mvn exec:java -Dexec.mainClass=sica.server.Servidor -Dexec.args="5050"          # terminal 1
  mvn exec:java -Dexec.mainClass=sica.web.GatewayWeb -Dexec.args="8080 localhost 5050"   # terminal 2 (com source .env)
