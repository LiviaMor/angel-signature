# Ambiente e arquitetura — Angel Signature

> Referência técnica para quem vai configurar, operar ou evoluir o sistema.
> Para uso e visão geral, veja o [README](../README.md); para o histórico das etapas e
> decisões, o [PLANO-ASSINATURA.md](PLANO-ASSINATURA.md).

## Sumário

- [Parte 1 — Variáveis de ambiente](#parte-1--variáveis-de-ambiente)
- [Parte 2 — Padrão de arquitetura](#parte-2--padrão-de-arquitetura)

---

# Parte 1 — Variáveis de ambiente

## 1.1 Como a configuração é lida

- Toda a configuração do módulo de assinatura vem de **variáveis de ambiente**, lidas **uma
  única vez na inicialização** pela classe `sica.assinatura.config.Configuracao`.
  Alterou o `.env`? Rode `source .env` e **reinicie o gateway**.
- Valor vazio ou só com espaços conta como **ausente** (usa o padrão).
- Valor inválido (número não positivo, `BASE_URL` sem `http(s)://`, `EMAIL_PROVIDER`
  desconhecido) **impede a subida**, com mensagem clara. Não há "meia configuração".
- Segredos (`ADMIN_PASSWORD`, `JWT_SECRET`, senhas de certificado, `RESEND_API_KEY`) nunca ficam no código nem
  no repositório. O modelo é o [`.env.example`](../.env.example); o `.env` real está no
  `.gitignore`.

```bash
cp .env.example .env     # preencha os valores
source .env              # carrega no terminal atual
mvn exec:java -Dexec.mainClass=sica.web.GatewayWeb -Dexec.args="8080 localhost 5050"
```

## 1.2 Referência

**Sensível** = nunca versionar, nunca registrar em log, nunca colar em conversas.

### Acesso e rede

| Variável | Obrig. | Padrão | Sensível | Descrição |
|---|---|---|---|---|
| `ADMIN_USER` | Não | `admin` | Não | Login do primeiro administrador, criado **só se o banco não tiver usuários**. |
| `ADMIN_PASSWORD` | Não* | — | **Sim** | Senha inicial desse administrador (mín. 12 caracteres), usada só na criação; o banco guarda o hash PBKDF2. |
| `JWT_SECRET` | Não** | — | **Sim** | Segredo HS256 das sessões, mín. 32 bytes (`openssl rand -hex 32`). Curto demais **impede a subida** do módulo. |
| `SESSAO_MINUTOS` | Não | `30` | Não | Validade do JWT e do cookie (1 a 720). |
| `PAINEL_ENDERECO` | Não | `127.0.0.1` | Não | Endereço em que o **servidor interno** (painel, `/auth`, `/envelopes`, `/api`) escuta. Use o IP da rede interna para outros computadores; nunca exponha à internet. |
| `BASE_URL` | Não | `http://localhost:8080` | Não | URL pública usada nos **links dos e-mails**. Sem barra final; deve começar com `http://` ou `https://`. |
| `HTTPS_KEYSTORE_PATH` | Não | — | Não | Keystore PKCS#12 do TLS, **só para produção**. Sem ele o gateway sobe em HTTP simples, que é o padrão local. |
| `HTTPS_KEYSTORE_PASSWORD` | Se houver keystore | — | **Sim** | Senha do keystore HTTPS. Keystore informado e inválido **impede a subida** (não cai para HTTP). |

### Canal TCP do SiCA (TLS e mTLS)

| Variável | Obrig. | Padrão | Sensível | Descrição |
|---|---|---|---|---|
| `SICA_TLS_CA` | Não | `certs/ac-teste.crt` | Não | AC em que o cliente confia para validar o servidor e em que o servidor confia para validar o cliente (mTLS). |
| `SICA_TLS_KEYSTORE_PATH` | Não | `certs/https.p12` (ou `HTTPS_KEYSTORE_PATH`) | Não | Certificado TLS do **servidor TCP**. Separado do HTTPS do gateway. |
| `SICA_TLS_KEYSTORE_PASSWORD` | Sim (servidor TCP) | `HTTPS_KEYSTORE_PASSWORD` | **Sim** | Senha do certificado do servidor TCP. Sem ela o servidor TCP não sobe. |
| `SICA_CLIENT_KEYSTORE_PATH` | Não | `certs/cliente.p12` | Não | Certificado de cliente que o gateway e a CLI apresentam (mTLS). |
| `SICA_CLIENT_KEYSTORE_PASSWORD` | Sim (gateway e CLI) | — | **Sim** | Senha do certificado de cliente. Sem ela, as operações do SiCA falham. |

\* Sem `ADMIN_PASSWORD`, uma senha aleatória é gerada na criação do primeiro usuário e
mostrada **uma única vez** no log (`[Auth] Primeiro acesso: ...`).

\*\* Sem `JWT_SECRET`, um segredo aleatório é gerado a cada início: funciona, mas as sessões
caem quando o gateway reinicia. Defina-o fora do desenvolvimento.

### E-mail

| Variável | Obrig. | Padrão | Sensível | Descrição |
|---|---|---|---|---|
| `EMAIL_PROVIDER` | Não | `console` | Não | `console` imprime a mensagem (com o link) no terminal e **não envia nada**; `smtp` entrega a um servidor SMTP local sem autenticação (Mailpit, no Docker); `resend` envia pela API do Resend. |
| `SMTP_HOST` | Se `smtp` | `localhost` | Não | Servidor SMTP. No `docker-compose.yml` é `mailpit`. |
| `SMTP_PORT` | Se `smtp` | `1025` | Não | Porta SMTP (1 a 65535). |
| `RESEND_API_KEY` | Se `resend` | — | **Sim** | Chave `re_...` do Resend. Sem ela, `EMAIL_PROVIDER=resend` impede a subida. |
| `EMAIL_FROM` | Não | `Angel Signature <onboarding@resend.dev>` | Não | Remetente. Com o remetente `resend.dev`, o Resend só entrega ao e-mail da própria conta; para outros destinatários, verifique um domínio. |

### Selo digital e carimbo de tempo

| Variável | Obrig. | Padrão | Sensível | Descrição |
|---|---|---|---|---|
| `SIGNING_CERT_PATH` | Não* | — | Não | `.p12`/`.pfx` do certificado do serviço (selo PAdES). |
| `SIGNING_CERT_PASSWORD` | Se houver certificado | — | **Sim** | Senha do `.p12`. |
| `TSA_URL` | Não | `https://freetsa.org/tsr` | Não | Servidor de carimbo de tempo RFC 3161. `none` desativa (**só desenvolvimento**: o selo fica sem prova de tempo e `/verify` não exige carimbo). |

\* Sem `SIGNING_CERT_PATH` o sistema sobe, mas a **finalização fica desativada** (as assinaturas
são aceitas e o PDF final não é gerado). Certificado informado e inválido **impede a subida**.
Trocar o certificado de teste por um A1 real é só configuração.

### Armazenamento e limites

| Variável | Obrig. | Padrão | Descrição |
|---|---|---|---|
| `SICA_DB_PATH` | Não | `data/assinatura.db` | Arquivo do SQLite (dados e auditoria). |
| `SICA_STORAGE_DIR` | Não | `storage` | PDFs originais e finais (`storage/<id>/original.pdf`, `final.pdf`). |
| `SICA_SERVER_FILES_DIR` | Não | `server-files` | Onde o PDF final é **publicado** para o LIST/DOWNLOAD do SiCA. `none` desativa a publicação. |
| `MAX_PDF_BYTES` | Não | `20971520` (20 MB) | Tamanho máximo do PDF enviado. |
| `TOKEN_VALIDADE_DIAS` | Não | `7` | Validade do link de assinatura. |

### Não são variáveis de ambiente

| Item | Valor | Onde mudar |
|---|---|---|
| Porta HTTP(S) do gateway, host e porta do SiCA TCP | `8080`, `localhost`, `5000` | Argumentos do `GatewayWeb`: `[portaHttp] [hostTcp] [portaTcp]` |
| Porta do servidor TCP | `5000` (no macOS a 5000 costuma estar ocupada; use `5050`) | Argumento do `Servidor` |
| Limite de requisições por IP nas rotas do signatário | 120/min geral e 10/min para escrita | Constantes em `AssinaturaApi` |
| Máximo de signatários por envelope | 20 | `SignatarioServico` |
| Tamanho máximo dos formulários (sem arquivo) | 16 KB | `AssinaturaApi` |

## 1.3 O que acontece quando…

| Situação | Resultado |
|---|---|
| Banco sem usuários | Cria o administrador `ADMIN_USER` (senha de `ADMIN_PASSWORD` ou aleatória, mostrada no log). |
| `JWT_SECRET` com menos de 32 bytes | Módulo de assinatura não sobe; as rotas internas (`/api/*`) respondem **503**, nunca ficam abertas. |
| 5 senhas erradas seguidas | Conta bloqueada por 15 minutos (evento `user.locked`); a resposta continua "usuário ou senha inválidos". |
| Mais de 10 tentativas de login por minuto do mesmo IP | HTTP `429` com `Retry-After`. |
| `EMAIL_PROVIDER=resend` sem `RESEND_API_KEY` | Falha na subida. |
| `EMAIL_PROVIDER=console` | Nenhum e-mail é enviado; o link aparece no terminal. O painel mostra "convites enviados" porque o sistema processou o envio. |
| Resend recusa o destinatário (403) | O envio fica registrado na auditoria como `email.failed`; o envelope não é desfeito. |
| Sem `SIGNING_CERT_PATH` | Finalização desativada (aviso no log); `/verify` ainda pode verificar PDFs finais já registrados. |
| TSA fora do ar | A assinatura é preservada; o envelope fica em `SENT`; repetir com `POST /envelopes/{id}/finalize` (503 enquanto falhar). |
| Sem `HTTPS_KEYSTORE_PATH` | HTTP sem criptografia, com aviso no log. |
| `HTTPS_KEYSTORE_PATH` definido sem senha correta | Falha na subida. |
| Número inválido (ex.: `MAX_PDF_BYTES=abc`) | Falha na subida. |
| Servidor TCP sem `SICA_TLS_KEYSTORE_PASSWORD` | Falha na subida (não há modo texto puro). |
| Cliente TCP sem certificado de cliente, ou com certificado de outra AC | O servidor recusa a conexão no handshake (mTLS). |
| PDF final desconhecido ou adulterado em `/verify` | HTTP `200`, com `autentico: false` e motivo no JSON. |
| PDF não válido ou acima do limite em `/verify` | HTTP `400` ou `413`, respectivamente. |

## 1.4 Perfis sugeridos

**Desenvolvimento local com Docker** (recomendado): `docker compose up --build`. O
`docker-compose.yml` já define tudo: painel em `http://localhost:8081`, páginas públicas em
`http://localhost:8080`, `EMAIL_PROVIDER=smtp`
apontando para o Mailpit (caixa de entrada em `http://localhost:8025`) e os certificados de
teste (selo, TLS do TCP e cliente mTLS) gerados na primeira subida pelo serviço `certs`.

**Desenvolvimento local sem Docker** (sem e-mail real):
```bash
export ADMIN_PASSWORD="<senha com 12+ caracteres>"
export JWT_SECRET="<openssl rand -hex 32>"
export EMAIL_PROVIDER=console             # ou smtp, com um Mailpit em localhost:1025
export TSA_URL=none                       # opcional, só offline
export SIGNING_CERT_PATH="certs/servico.p12"
export SIGNING_CERT_PASSWORD="<senha>"
export BASE_URL="http://localhost:8080"   # HTTP local; HTTPS só em produção
export SICA_TLS_KEYSTORE_PASSWORD="<senha>"     # TLS do servidor TCP (certs/https.p12)
export SICA_CLIENT_KEYSTORE_PASSWORD="<senha>"  # mTLS (certs/cliente.p12)
```
Ou rode `scripts/iniciar.sh`, que cria o `.env`, os certificados e sobe tudo.

**Demonstração** (e-mail real só para a sua conta Resend):
```bash
export EMAIL_PROVIDER=resend
export RESEND_API_KEY="re_..."            # destinatário = e-mail da conta
# demais variáveis como no perfil de desenvolvimento, com TSA_URL padrão
```

**Produção** (não é o estado atual do projeto):
- `BASE_URL` com o domínio público em `https://`; TLS válido (no próprio gateway ou no proxy).
- Certificado **A1 real** em `SIGNING_CERT_*`; `TSA_URL` de uma TSA confiável.
- Domínio verificado no Resend e `EMAIL_FROM` desse domínio.
- `SICA_DB_PATH`, `SICA_STORAGE_DIR` e `SICA_SERVER_FILES_DIR` em **disco persistente**, com backup.
- O servidor TCP do SiCA **fora da internet**, só em rede interna. Ele já usa TLS com mTLS,
  mas o certificado de cliente identifica a máquina, não a pessoa.
- **Só a porta pública (8080)** exposta à internet, atrás de um proxy com HTTPS. O painel
  (8081) só na rede interna ou VPN, também em HTTPS (senha e cookie trafegam por ele).
- `JWT_SECRET` aleatório e fixo (`openssl rand -hex 32`); trocá-lo encerra todas as sessões.
- Senha forte para o administrador; o `ADMIN_PASSWORD` pode ser removido do ambiente depois
  da primeira subida.

## 1.5 Pastas geradas em execução

| Pasta/arquivo | Conteúdo | No git? |
|---|---|---|
| `.env` | Segredos locais | Não (`.gitignore`) |
| `certs/` | AC de teste, `servico.p12`, `https.p12`, `cliente.p12` | Não |
| `data/` | Banco SQLite (`.db`, `-wal`, `-shm`) | Não |
| `storage/` | PDFs originais e finais por envelope | Não |
| `server-files/` | Arquivos do SiCA e **PDFs finais assinados** publicados | Não neste clone (excluído em `.git/info/exclude`, não no `.gitignore` do repositório) |
| `logs/` | Reservada | `.gitkeep` |

> Os PDFs finais são contratos assinados. Como `server-files/` não está no `.gitignore`, em outro clone eles poderiam ser commitados por engano; vale acrescentar `server-files/` ao `.gitignore`.

---

# Parte 2 — Padrão de arquitetura

## 2.1 Visão geral

Aplicação **monolítica em Java 17**, **sem frameworks**: servidor HTTP do JDK
(`com.sun.net.httpserver`), JDBC puro com SQLite, PDFBox e BouncyCastle. O frontend é HTML,
CSS e JavaScript puros servidos pelo próprio gateway. O núcleo TCP do SiCA (`sica.server`,
`sica.client`, `sica.common`) é independente e permanece intacto.

```
Navegador ──HTTPS──► GatewayWeb ──┬── PainelWeb            (painel: só no servidor interno)
(emissor/signatário)              ├── /api/*  ──TCP + mTLS──► Servidor SiCA (server-files/)
                                  └── sica.assinatura (/auth, /envelopes, /sign, /verify)
                                         │
   web  ──►  servico  ──►  repositorio ──► SQLite (data/)
                │    ├────►  pdf        ──► PDFBox, BouncyCastle, storage/, TSA (RFC 3161)
                │    ├────►  email      ──► console | Resend (HTTPS)
                │    └────►  seguranca  ──► tokens, SHA-256, PBKDF2, JWT (Nimbus)
                └──── modelo (registros imutáveis)        config (variáveis de ambiente)
```

O `GatewayWeb` sobe **dois servidores**: o **interno** (porta 8081, `PAINEL_ENDERECO`) com
painel, `/auth`, `/envelopes` e `/api`, que exigem sessão; e o **público** (porta 8080) só
com `/assinar`, `/sign`, `/verify` e `/termos`. A internet só alcança o público.

A rota pública `/verify` permite enviar um PDF finalizado e consultar seu hash,
seu registro no SQLite, a integridade do selo PAdES e o carimbo RFC 3161,
quando presente.

## 2.2 Camadas e regras de dependência

| Pacote (`sica.assinatura.*`) | Responsabilidade | Pode depender de |
|---|---|---|
| `web` | HTTP: rotas, leitura de entrada, JSON, cabeçalhos de segurança, limite de taxa, tradução de exceções em códigos HTTP | `servico`, `modelo`, `config`, `util` |
| `servico` | **Regras de negócio**, transações, orquestração, auditoria | `repositorio`, `pdf`, `email`, `seguranca`, `modelo` |
| `repositorio` | SQL e esquema (`Banco`); nenhuma regra de negócio | `modelo` |
| `pdf` | Montagem do PDF, selo PAdES, carimbo de tempo, verificação | `modelo`, `seguranca` |
| `email` | Envio de mensagens (interface + implementações) | — |
| `seguranca` | Token do link, SHA-256, comparação em tempo constante, hash de senha (`Senhas`), JWT da sessão (`TokenSessao`), usuário da requisição para a auditoria (`Ator`) | — |
| `modelo` | Dados do domínio (registros imutáveis e enums de status) | — |
| `config` | Leitura e validação das variáveis de ambiente | — |
| `util` | Utilidades pequenas (JSON) | — |

Regras: a dependência vai **sempre de cima para baixo** (`web → servico → repositorio`);
`web` nunca fala com o banco; `repositorio` nunca decide regra; `modelo`, `config` e
`seguranca` não conhecem camadas superiores. Fora do módulo, `sica.web` (`GatewayWeb`,
`PainelWeb`, `ServidorHttp`, `SicaTcpClient`) é a fachada HTTP do SiCA.

## 2.3 Padrões adotados

**Injeção por construtor e raiz de composição.** Serviços recebem suas dependências
(`EnvelopeServico(banco, storage, maxPdf)`); quem monta o grafo é `AssinaturaApi.criar(...)`.
A fábrica também registra `VerificacaoApi`, usando `VerificacaoServico` e `VerificadorPdf`.
Há variantes que aceitam um `EmailSender` e limites de taxa, usadas pelos testes.

**Strategy atrás de interfaces.** `EmailSender` (`ConsoleEmailSender`, `ResendEmailSender`) e
`CarimboTempo` (`ClienteTsaHttp`) são pontos de troca. A fábrica `EmailSenders.criar(config)`
escolhe a implementação pela configuração. O resto do código não sabe qual está ativa.

**Repositório sem estado, transação no serviço.** Os repositórios são classes de métodos
estáticos que recebem a `Connection`; **quem abre e confirma a transação é o serviço**, o que
permite gravar dados e evento de auditoria **atomicamente**.

**Concorrência por compare-and-set no banco.** Transições usam
`UPDATE ... WHERE status = ?` (assinatura única, mudança de status); `reservar` adquire o
bloqueio de escrita do SQLite para serializar operações; conexões abrem com
`foreign_keys=ON`, `busy_timeout` e `journal_mode=WAL`. A finalização é **idempotente** e
serializada por envelope (mapa de travas), para o caso de dois últimos signatários
assinarem ao mesmo tempo.

**Efeitos externos depois do commit.** E-mails, publicação em `server-files/` e carimbo de
tempo acontecem após a gravação. Falha de e-mail ou de publicação **não desfaz** a
assinatura; fica registrada na auditoria e pode ser repetida.

**Auditoria imutável imposta pelo banco.** `audit_events` só aceita inserção: triggers
abortam `UPDATE` e `DELETE`. A imutabilidade não depende de disciplina do código.

**Exceções de domínio traduzidas na borda.** Os serviços lançam exceções tipadas; a camada
`web` as converte em respostas `{"erro":"..."}` sem vazar detalhes internos.

| Exceção / condição | HTTP |
|---|---|
| `ValidacaoException` | 400 |
| Chave ausente ou inválida | 401 |
| `NaoEncontradoException` (inclui link desconhecido) | 404 |
| Método incorreto | 405 |
| `ConflitoException` (ex.: já assinou, estado inválido) | 409 |
| `LinkExpiradoException` | 410 |
| Corpo acima do limite | 413 |
| Limite de requisições por IP | 429 |
| `FinalizacaoException` (ex.: TSA indisponível) | 503 |
| Erro inesperado | 500 (detalhe só no log) |

**Modelo imutável.** `Envelope`, `Signatario`, `CampoAssinatura`, `EventoAuditoria` e
`AssinaturaRegistrada` são registros (records) de Java; o estado muda por `UPDATE`
condicional no banco, nunca por mutação em memória.

**Segurança por padrão.**
- Tokens de 32 bytes (`SecureRandom`); no banco só o **hash**.
- Nome de arquivo do usuário **nunca** entra em caminho de disco (os caminhos usam UUID).
- Validação antes de processar: PDF por assinatura de bytes e carregamento completo; PNG com
  limite de dimensões antes de decodificar; tamanho máximo de requisição.
- Original nunca sobrescrito (`CREATE_NEW`); o PDF final é um arquivo novo com hash próprio.
- Cabeçalhos: CSP restritiva, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`,
  `Cache-Control: no-store`.

**Frontend estático sobre API JSON.** As páginas do emissor (`painel/`),
do signatário (`assinatura-web/`) e da verificação pública (`verificacao-web/`)
não têm renderização no servidor: o JavaScript chama a API e monta o DOM com
`textContent` (sem interpretar os dados recebidos como HTML). As páginas usam
CSP restritiva, sem scripts inline. A sessão do emissor é um JWT em cookie `HttpOnly`:
o JavaScript do painel nunca tem acesso ao token.

## 2.4 Máquinas de estado

```
Envelope:    DRAFT ──► SENT ──► COMPLETED
                         ├────► DECLINED   (um signatário recusou)
                         └────► EXPIRED / CANCELED   (previstos, ainda não implementados)

Signatário:  PENDING ──► VIEWED ──► SIGNED
                            └─────► DECLINED
```

Os valores válidos também são impostos por `CHECK` no esquema SQLite.

## 2.5 Fluxo de uma requisição (exemplo: assinar)

1. `POST /sign/{token}` chega ao `SignatarioApi`, que aplica o limite de taxa por IP.
2. A API lê o multipart (nome, hash, aceite, PNG) respeitando limites de tamanho.
3. `AssinaturaServico.assinar` busca o signatário pelo **hash do token**, valida validade,
   estado, nome (sem acento/caixa), hash do documento, aceite e imagem.
4. Em **uma transação**: marca `SIGNED` por `UPDATE ... WHERE status <> 'SIGNED'` (zero linhas
   = rejeita), grava a assinatura e o evento `signer.signed`.
5. Se foi o último, `FinalizacaoServico` monta o PDF, aplica o selo e o carimbo, grava
   `final.pdf`, marca `COMPLETED`, publica no SiCA e envia os e-mails (depois do commit).
6. A resposta traz `todosAssinaram`; erros viram `{"erro":...}` com o código da tabela acima.

### Fluxo de verificação pública

1. `GET /verify` serve a página HTML e os recursos estáticos da verificação.
2. O navegador envia `POST /verify`, multipart com o PDF no campo `arquivo`.
3. `VerificacaoServico` calcula o SHA-256 e consulta o envelope no SQLite; só
   considera válido o hash final de um envelope `COMPLETED`.
4. `VerificadorPdf` verifica o CMS/PAdES, a cobertura integral, o atributo
   `signing-certificate-v2` e o carimbo RFC 3161, quando presente. Com a TSA
   habilitada, o carimbo também é obrigatório.
5. A API retorna JSON com `autentico`, `integro`, `registrado`, `sha256`, dados
   do envelope, situação do carimbo e `motivo`. A rejeição de autenticidade usa
   HTTP `200`; arquivos inválidos ou grandes demais retornam `400` ou `413`.

A verificação não valida a cadeia de confiança dos certificados digitais.

## 2.6 Convenções de código

- **Idioma:** nomes de classes, métodos e mensagens em português; comentários explicam o
  porquê, não o quê.
- **Java 17**, dependências com **versão exata** no `pom.xml` (sem intervalos) e licenças
  permissivas (evitou-se iText/OpenPDF).
- **Testes por camada** (JUnit): serviços com SQLite e diretório temporários; API com servidor
  HTTP em porta efêmera; PDFs, certificados e TSA **de teste** (`PdfsDeTeste`,
  `CertificadosDeTeste`, `TsaFalsa`, `EmailFalso`). Concorrência é testada com várias threads.
  O último build de backend informado passou com 154 testes, incluindo 18 da verificação
  (`VerificacaoServicoTest` e `VerificacaoApiTest`).
- **Sem segredos em testes ou logs**; teste específico garante que o token em claro não vai
  para banco nem auditoria.

## 2.7 Como estender

**Nova variável de ambiente:** (1) campo e leitura em `Configuracao`, com validação e
padrão; (2) teste em `ConfiguracaoTest`; (3) linha no `.env.example`; (4) tabela da seção 1.2
deste documento e do README.

**Novo provedor de e-mail:** implemente `EmailSender`, aceite o nome em
`Configuracao.provedorEmail` e registre-o em `EmailSenders.criar`. Nada mais muda.

**Nova rota:** regra em um `*Servico`; SQL em um `*Repositorio`; rota e tradução de exceções
na `web`; teste de serviço e teste de API (incluindo 401/404/405); atualize a tabela da API
do README.

**Novo status ou evento de auditoria:** ajuste o `CHECK` do esquema e o enum correspondente;
acrescente o rótulo no painel (`painel.js`, tabelas `STATUS_*` e `EVENTOS`).

## 2.8 Limites conhecidos

- **Nó único:** SQLite e disco local; não há escala horizontal nem alta disponibilidade.
- **Sem exclusão/retenção automática** de dados; a auditoria é imutável por desenho.
- **TCP do SiCA com mTLS, mas sem usuário:** o certificado identifica a máquina; não há
  revogação individual. Manter em rede interna.
- **Identificação do signatário** pelo acesso ao e-mail (sem OTP).
- **Certificado de teste:** o selo aparece como "não confiável" em leitores de PDF.
- **Expiração e cancelamento de envelopes** (`EXPIRED`/`CANCELED`) ainda não implementados.
- **Verificação pública sem validação de confiança:** `/verify` confere hash final,
  selo PAdES e carimbo, mas não valida a cadeia de certificados nem a identidade
  pessoal dos signatários.
