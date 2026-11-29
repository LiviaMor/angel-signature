# Estado atual do projeto e comparação com o escopo

> Retrato do Angel Signature em **29/11/2026**, comparado com o escopo definido na
> [entrevista com a empresa](ENTREVISTA.md) (requisitos RF, RNF e RD) e no
> [plano de implementação](PLANO-ASSINATURA.md).

**Situação dos branches:**

| Parte | Onde está |
|---|---|
| Módulo de assinatura, `/verify`, Docker, Mailpit, TLS e mTLS no canal TCP | `main` do repositório `angel-signature` (PR #1 e PR #2, já mesclados) |
| Login com usuário e senha (JWT) e separação das portas pública e interna | Branch `feat/login-jwt`, **ainda sem PR** |

Este documento descreve o sistema **com** o branch `feat/login-jwt`. Último build: 197
testes, nenhuma falha.

---

## 1. Visão geral

Uma empresa envia um contrato em PDF. Cada signatário recebe um link por e-mail e
assina no navegador, sem criar conta. Quando o último assina, o sistema gera o PDF
final com as assinaturas, uma página de auditoria, um selo digital PAdES e um
carimbo de tempo. Qualquer pessoa pode conferir esse PDF na página pública `/verify`.

```
                     INTERNET                              REDE DA EMPRESA
 Signatário ─┐                                    Funcionário (emissor)
 Auditor  ───┼──▶ porta 8080 (pública)                  │ login: usuário + senha
 Qualquer um ┘    /assinar  /sign  /verify  /termos     ▼
                        │                         porta 8081 (interna)
                        │                         painel  /auth  /envelopes  /api
                        └──────────┬──────────────────────┘
                                   ▼
                     GatewayWeb (Java, um processo)
                                   │ TCP + TLS + mTLS
                                   ▼
                     Servidor de arquivos SiCA (porta 5050)
```

| Parte | Quem usa | Precisa de login? | Porta |
|---|---|---|---|
| Painel (Compartilhamento, Assinaturas, Auditoria) | Funcionário | **Sim** (usuário e senha) | 8081, interna |
| Página de assinatura `/assinar/{token}` | Signatário | Não: o link único é a credencial | 8080, pública |
| Verificação `/verify` | Qualquer pessoa | **Não** | 8080, pública |
| Servidor de arquivos SiCA (TCP) | Gateway e cliente de terminal | Certificado de cliente (mTLS) | 5050, interna |

---

## 2. Verificação pública (`/verify`)

- **O que faz:** recebe um PDF e diz se ele é um documento final autêntico emitido pelo
  sistema.
- **Quem acessa:** qualquer pessoa, **sem login**, na porta pública
  (`http://localhost:8080/verify`). O painel também tem um link para ela no rodapé.
- **Como decide:** o PDF é aprovado só se passar em todas as conferências:
  1. o SHA-256 do arquivo é igual ao `sha256Final` de um documento `COMPLETED` no banco;
  2. o selo CMS/PAdES é válido, cobre o arquivo inteiro e tem `signing-certificate-v2`;
  3. o carimbo de tempo RFC 3161 é válido (obrigatório quando a TSA está ligada).
- **Resposta:** `autentico`, `integro`, `registrado`, `sha256`, `envelopeId`, `titulo`,
  dados do carimbo e `motivo` de uma eventual reprovação.
- **O que ela não revela:** o conteúdo do documento e os dados dos signatários (nome,
  e-mail, IP). O título e o identificador só aparecem para quem já tem o PDF final
  verdadeiro, porque o hash precisa coincidir.
- **Proteções:** limite de tamanho (20 MB), conferência de que o arquivo é PDF, CSP
  restritiva e `no-store`.
- **Limitação:** não valida a cadeia de confiança do certificado nem a identidade
  pessoal dos signatários.

---

## 3. Docker

O Docker **não é obrigatório**. O sistema também roda só com Java e Maven
(`scripts/iniciar.sh`). Ele foi adotado pela equipe para que todos tenham o mesmo
ambiente com um único comando: `docker compose up --build`.

| Serviço | O que faz | Porta no computador |
|---|---|---|
| `certs` | Gera os certificados de **teste** na primeira subida e termina | — |
| `sica-tcp` | Servidor de arquivos SiCA, com TLS e mTLS | `127.0.0.1:5050` |
| `gateway` | Painel interno e páginas públicas | `127.0.0.1:8081` (interno) e `127.0.0.1:8080` (público) |
| `mailpit` | Caixa de entrada local de e-mails | `127.0.0.1:8025` (web) e `1025` (SMTP) |

**O que o Docker acrescenta:**
- o Java roda com um usuário sem privilégios (`angel`);
- cada parte fica isolada no seu container;
- os certificados entram como somente leitura no `sica-tcp` e no `gateway`;
- todas as portas ficam presas a `127.0.0.1`.

**Cuidados:**
- o `docker-compose.yml` traz senhas **de teste** escritas no arquivo (só para uso local);
- no Docker a web roda em HTTP;
- quem controla o Docker controla a máquina.

**Login no Docker:** usuário `admin`. A senha é `ADMIN_PASSWORD` do `.env`; sem ela, o
sistema gera uma e a mostra **uma única vez** em
`docker compose logs gateway | grep "Primeiro acesso"`.

> **Pendente:** o `docker compose up` com o login (branch `feat/login-jwt`) ainda não foi
> testado, porque o Docker estava desligado. O fluxo sem Docker foi testado de ponta a ponta.

---

## 4. E-mail (Resend, Mailpit e console)

O envio fica atrás da interface `EmailSender`, e a variável `EMAIL_PROVIDER` escolhe o
provedor:

| `EMAIL_PROVIDER` | O que acontece | Onde ver o e-mail |
|---|---|---|
| `console` (padrão) | Nada é enviado; o texto e o link aparecem no terminal | Terminal do gateway |
| `smtp` | Entrega a um servidor SMTP local sem autenticação (Mailpit). **É o que o Docker usa** | http://localhost:8025 |
| `resend` | Envio real pela API HTTP do Resend (`RESEND_API_KEY`) | Caixa de e-mail do destinatário |

**Situação hoje:**
- **com Docker:** sempre o Mailpit, fixado no `docker-compose.yml`; nada sai para a internet;
- **sem Docker:** vale o `.env`; no `.env` atual da máquina de desenvolvimento está `EMAIL_PROVIDER=resend`.

**Limite do Resend:** com o remetente de teste `onboarding@resend.dev` e sem domínio
verificado, ele **só entrega ao e-mail da própria conta**. Para outro destinatário, o
envio é recusado e a auditoria registra `email.failed`, sem desfazer o documento. Para
enviar a outras pessoas, é preciso verificar um domínio no Resend e trocar `EMAIL_FROM`.

E-mails enviados: convite com o link (`email.sent`) e PDF final em anexo para todos
(`email.final_sent`). Eles saem depois que os dados são gravados, então uma falha de
envio não perde a assinatura.

---

## 5. Segurança por camada

| Camada | Proteção | Como |
|---|---|---|
| Navegador → gateway | Cifra (opcional local, obrigatória em produção) | HTTPS do JDK, só TLS 1.3/1.2, com `HTTPS_KEYSTORE_PATH` |
| Funcionário → painel | **Login** | Senha em PBKDF2-SHA256 (600 mil iterações); JWT HS256 de 30 min em cookie `HttpOnly` e `SameSite=Strict`; logout revoga o token; bloqueio após 5 falhas; 10 tentativas/min por IP; checagem de origem contra CSRF |
| Internet → sistema | **Superfície mínima** | Só a porta 8080 é pública, sem painel, login ou rotas do emissor; a 8081 escuta em `127.0.0.1` por padrão |
| Signatário | Link secreto | 32 bytes aleatórios, guardado só como hash, uso único, expira em 7 dias; reenvio invalida o anterior; nome conferido |
| Gateway → servidor TCP | Cifra e **mTLS** | TLS 1.3/1.2; o servidor exige certificado de cliente da AC do projeto |
| Documento | Integridade | SHA-256 conferido na assinatura; original nunca sobrescrito; selo PAdES e carimbo RFC 3161 |
| Auditoria | Imutável | `audit_events` e `auth_events` só aceitam inserção (triggers); cada evento do emissor registra o usuário |
| Entrada | Validação e limites | PDF de até 20 MB, PNG com limite de dimensões, limite de requisições por IP, sem *path traversal* |

---

## 6. Comparação com o escopo

### 6.1 Requisitos da entrevista

✅ atendido · ⚠️ atendido com ressalva · ❌ pendente

| ID | Requisito | Situação | Onde / observação |
|---|---|---|---|
| RF01 | Criar documento com título e PDF (até 20 MB) e SHA-256 | ✅ | `POST /envelopes`, aba Assinaturas |
| RF02 | Cadastrar signatários com nome, e-mail e posição | ✅ | `POST /envelopes/{id}/signers` |
| RF03 | Convite por e-mail com link único de 7 dias; reenvio invalida | ⚠️ | Funciona. Com Resend sem domínio, só entrega ao e-mail da conta (seção 4) |
| RF04 | Signatário vê o documento sem conta e sem instalar nada | ✅ | `/assinar/{token}`, porta pública |
| RF05 | Assinar com nome, desenho, aceite e hash, uma vez por link | ✅ | `UPDATE` atômico, testado com assinaturas simultâneas |
| RF06 | Recusar com motivo | ✅ | `POST /sign/{token}/decline` |
| RF07 | PDF final automático com assinaturas, auditoria, PAdES e carimbo | ✅ | `FinalizacaoServico`, validado com `pdfsig` |
| RF08 | Refazer a finalização em caso de falha | ✅ | `POST /envelopes/{id}/finalize` |
| RF09 | Enviar o PDF final a todos e publicar no servidor de arquivos | ✅ | E-mail com anexo e cópia em `server-files/` |
| RF10 | Consultar documentos e status dos signatários | ✅ | Painel, abas Assinaturas e Auditoria |
| RF11 | Trilha de auditoria e indicadores | ✅ | Agora também mostra qual usuário fez cada ação |
| RF12 | Baixar o PDF final (emissor e signatário) | ✅ | `/envelopes/{id}/download` e `/sign/{token}/final` |
| RF13 | Consulta pública de autenticidade, sem acesso ao sistema | ✅ | `/verify`, sem login, porta pública (seção 2) |
| RF14 | Servidor de arquivos pelo terminal e pela web | ✅ | Cliente CLI e aba Compartilhamento, ambos via TLS e mTLS |
| RF15 | Termos de Privacidade e Uso | ⚠️ | `/termos` publicado; falta revisão jurídica e o contato do encarregado |
| RNF01 | Comunicação cifrada (TLS) | ⚠️ | TCP sempre cifrado. Web: HTTPS disponível, mas desligado no padrão local e no Docker; obrigatório em produção |
| RNF02 | Gestão restrita ao emissor **por chave de acesso** | ✅ (superado) | Trocado por **login com usuário e senha e JWT**, mais forte que a chave pedida (ver 6.2) |
| RNF03 | Link secreto e imprevisível, fora do banco | ✅ | Só o hash do token é gravado |
| RNF04 | Auditoria inalterável | ✅ | Triggers bloqueiam `UPDATE` e `DELETE` |
| RNF05 | Original nunca sobrescrito; integridade por hash | ✅ | `CREATE_NEW` e SHA-256 |
| RNF06 | Não expor dados sensíveis | ⚠️ | Atendido nas APIs. Com `EMAIL_PROVIDER=console`, o link aparece no terminal (só desenvolvimento) |
| RNF07 | Limites de tamanho e tentativas; validação de arquivos | ✅ | Inclui o limite de tentativas de login |
| RNF08 | Só ferramentas gratuitas | ✅ | Java, SQLite, PDFBox, BouncyCastle, Nimbus, FreeTSA, Mailpit e plano gratuito do Resend |
| RNF09 | Trocar por certificado A1 só por configuração | ✅ | `SIGNING_CERT_PATH` e `SIGNING_CERT_PASSWORD` |
| RNF10 | Executar localmente, sem hospedagem | ⚠️ | Roda localmente. Para signatários **fora** da empresa, a porta 8080 precisa ser publicada (proxy ou túnel com HTTPS) |
| RD01 | (Desejável) Cifrar o servidor de arquivos interno | ✅ | TLS **e** mTLS no canal TCP |
| RD02 | (Desejável) Expirar e cancelar documentos parados | ❌ | Só o link do signatário expira; falta `EXPIRED`/`CANCELED` do documento (Etapa 6) |

**Resumo:** 27 itens. 21 atendidos, 5 com ressalva e 1 pendente (RD02).

### 6.2 Decisões do plano × o que foi feito

| Tema | Plano | Hoje | Motivo da mudança |
|---|---|---|---|
| Acesso do emissor | Chave `ADMIN_KEY` no cabeçalho `X-Admin-Key`; "painel com login/JWT" **fora do escopo** | Login com usuário e senha, sessão JWT e porta interna separada | Exigência da disciplina de segurança: a chave única não identifica a pessoa, não expira e ia em toda requisição |
| Docker | **Fora do escopo** | `docker compose up` com 4 serviços | Adotado pela equipe para padronizar o ambiente; continua opcional |
| E-mail | Resend com modo console | Resend, console e **SMTP (Mailpit)** | Testar o envio real sem depender do limite do Resend |
| Canal TCP do SiCA | Núcleo TCP "intacto", sem TLS | TLS e mTLS, protocolo inalterado | Requisito desejável RD01 e disciplina de segurança |
| Portas | Uma porta para tudo | 8080 pública e 8081 interna | Expor à internet só o que o signatário precisa |
| Inicialização | Comandos manuais | Também `scripts/iniciar.sh` (sem Docker) | Subir tudo com um comando, gerando `.env` e certificados |
| Novas dependências | PDFBox, BouncyCastle, sqlite-jdbc, JUnit | Mais a **Nimbus JOSE+JWT** 10.11 | Não escrever a criptografia do JWT à mão |

Continuam fora do escopo, como no plano: webhooks, ordem de assinatura, OTP,
assinatura qualificada ICP-Brasil, biometria, SMS e WhatsApp.

### 6.3 Etapas do plano

| Etapa | Situação |
|---|---|
| 0. Fundação | ✅ |
| 1. Envelopes e hash | ✅ |
| 2. Signatários e envio | ✅ |
| 3. Tela do signatário | ✅ |
| 4. Finalização com selo | ✅ |
| 4b. HTTPS/TLS na web | ✅ |
| 5. Verificação (`/verify`) | ✅ |
| 6. Acabamento | ⚠️ Documentação feita; **falta expiração e cancelamento de documentos** |
| Extra: TLS e mTLS no TCP | ✅ (PR #2) |
| Extra: login com JWT e portas separadas | ✅ no branch `feat/login-jwt`, **sem PR** |

---

## 7. Pendências e pontos de atenção

1. **Abrir o PR** do branch `feat/login-jwt` e testar `docker compose up --build` antes
   do merge.
2. **RD02:** expiração e cancelamento de documentos (`EXPIRED`/`CANCELED`).
3. **Resend:** para demonstrar envio a outras pessoas, verificar um domínio ou usar o
   Mailpit.
4. **HTTPS:** ligar em produção nas duas portas. Na 8081 isso é essencial, porque a
   senha e o cookie trafegam por ela.
5. **Publicação para signatários externos:** só a porta 8080, atrás de proxy ou túnel
   com HTTPS. A 8081 e a 5050 nunca vão para a internet.
6. **Termos (`/termos`):** revisão jurídica e contato do encarregado de dados.
7. **Melhorias futuras do login:** tela de cadastro de usuários (a tabela já tem os
   papéis `ADMIN` e `EMISSOR`), troca de senha pelo painel e segundo fator (TOTP).
8. **Docker:** tirar as senhas de teste do `docker-compose.yml` e não publicar a porta
   5050, se a CLI não for usada a partir do computador hospedeiro.
