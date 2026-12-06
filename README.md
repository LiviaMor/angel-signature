# Angel Signature

**Projeto Integrador III-A** · Prof. Thalles · Empresa parceira: **Anjos Tecnologia**

**Alunos:** Gustavo, Igor, Kassia, Livia e Luciana

Serviço de assinatura eletrônica de PDFs, construído sobre o **SiCA**, um sistema
cliente-servidor com sockets TCP para compartilhar arquivos.

---

## A) Contexto institucional

- **Instituição:** Anjos Tecnologia, empresa privada da área de tecnologia. O representante
  que atendeu a equipe foi o Igor.
- **Necessidade levantada:** a empresa coleta assinaturas por e-mail (imprimir, assinar,
  escanear e devolver). O processo demora, não mostra quem já assinou e não prova quando nem
  se o arquivo foi alterado. Plataformas prontas cobram por envelope.
- **Informações que a aplicação disponibiliza (definidas na entrevista):**
  situação de cada documento e de cada signatário, PDF original e final com hash SHA-256,
  trilha de auditoria e verificação pública do PDF assinado.
- Entrevista completa: [`docs/ENTREVISTA.md`](docs/ENTREVISTA.md).

## Por que escolhemos este projeto

Estamos no último ano da faculdade. Por isso decidimos tentar mais de uma funcionalidade,
além do mínimo pedido, para praticar o que aprendemos. Três delas são de segurança e envio
de e-mail:

| Recurso | Para que serve aqui |
|---|---|
| **JWT** | Login do funcionário no painel. Sessão com token de 30 min, em cookie `HttpOnly`. |
| **Mailpit** | Caixa de e-mail **local, de teste**. Recebe os convites sem enviar nada à internet. Usado no desenvolvimento e na demonstração. |
| **Resend** | Serviço de e-mail **real** (API). Entrega o convite ao signatário de verdade. Opcional, para uso fora do ambiente de teste. |

Diferença entre os dois: o Mailpit só simula (ninguém recebe), o Resend envia de fato.

---

## B) Aplicação cliente-servidor

```
Navegador / CLI  ──HTTP──►  Gateway web  ──TCP + TLS/mTLS──►  Servidor SiCA (arquivos)
```

- **Servidor (SiCA):** guarda os arquivos, recebe os comandos `LIST`, `UPLOAD` e `DOWNLOAD`
  e devolve a resposta. Atende vários clientes ao mesmo tempo (uma thread por cliente).
- **Cliente:** linha de comando (`sica.client.Cliente`) e painel web, que enviam as
  solicitações pela rede e mostram o resultado organizado.
- **Sem banco de dados** no SiCA: os arquivos ficam em disco (`server-files/`). O fluxo de
  assinatura usa SQLite para envelopes e auditoria.

**Fluxo:** o funcionário envia o PDF e cadastra os signatários, cada um recebe um link único
por e-mail, assina no navegador, e ao final o sistema gera o PDF com selo digital (PAdES) e
carimbo de tempo. Qualquer pessoa pode conferir o PDF em `/verify`, sem login.

## C) Segurança da informação

- **TLS 1.3/1.2 com mTLS** no canal TCP: o servidor só aceita clientes com certificado da
  mesma autoridade (AC).
- **JWT (HS256)** no login do painel; senha guardada como hash PBKDF2, bloqueio após falhas e
  logout que revoga o token.
- **Links de assinatura** de uso único, expiram em 7 dias, guardados só como hash.
- **Painel separado da parte pública:** painel na porta 8081 (interna), assinatura e `/verify`
  na 8080.
- **Sem dados sensíveis no repositório:** senhas e certificados ficam fora do Git
  (`.env`, `certs/`).

Detalhes e limitações: [`docs/SEGURANCA.md`](docs/SEGURANCA.md).

---

## Como executar

Escolha uma das três formas. Não rode duas ao mesmo tempo, pois usam as mesmas portas.

### Opção A: Docker (a mais simples)

Pré-requisito: [Docker Desktop](https://www.docker.com/products/docker-desktop/) aberto.

```bash
cp .env.example .env      # defina ADMIN_PASSWORD (mín. 12 caracteres) e JWT_SECRET (openssl rand -hex 32)
docker compose up --build
```

Está pronto quando aparecer `[Gateway] Paginas publicas (assinatura e /verify) em http://localhost:8080`.
Os certificados de teste são gerados sozinhos na primeira subida.

| Endereço | O que é |
|---|---|
| http://localhost:8081 | Painel do funcionário (login) |
| http://localhost:8080 | Assinatura (link do e-mail) e verificação `/verify` |
| http://localhost:8025 | Mailpit: caixa de entrada dos e-mails de teste |

Para parar: `Ctrl+C`. Para apagar os dados: `docker compose down -v`.

### Opção B: sem Docker

Pré-requisitos: JDK 17+, Maven e OpenSSL.

```bash
scripts/iniciar.sh
```

O script cria o `.env` com senhas geradas, gera os certificados de teste, compila e sobe os
dois servidores (`Ctrl+C` encerra). Para e-mail de teste, suba o Mailpit
(`docker run -p 1025:1025 -p 8025:8025 axllent/mailpit`) e use `EMAIL_PROVIDER=smtp`.

Passo a passo manual e variáveis: [`docs/AMBIENTE-E-ARQUITETURA.md`](docs/AMBIENTE-E-ARQUITETURA.md).

### Opção C: programa instalável

Gera um instalador com Java embutido (macOS: `scripts/gerar-executavel.sh`; Windows:
`scripts\gerar-executavel.ps1`). Guia em [`docs/COMO-FUNCIONA.md`](docs/COMO-FUNCIONA.md).

### Testando

1. Entre em http://localhost:8081 com o usuário `admin`. Se não definiu a senha, ela aparece
   uma vez em `docker compose logs gateway | grep "Primeiro acesso"`.
2. Na aba **Assinaturas**, crie um documento com um signatário e envie os convites.
3. Abra o Mailpit (http://localhost:8025), clique no link do e-mail e assine.
4. Confira o PDF final em http://localhost:8080/verify.

Testes automatizados: `mvn clean package`.

---

## D) Validação na instituição

A proposta e o protótipo foram apresentados ao representante da Anjos Tecnologia, que
registrou considerações e sugestões. Detalhes no relatório técnico.

## Vídeo demonstrativo

https://youtu.be/Wpu8GVNXK-Q

## Documentação detalhada

| Documento | Conteúdo |
|---|---|
| [`docs/COMO-FUNCIONA.md`](docs/COMO-FUNCIONA.md) | Explicação do sistema em linguagem simples |
| [`docs/AMBIENTE-E-ARQUITETURA.md`](docs/AMBIENTE-E-ARQUITETURA.md) | Variáveis de ambiente e arquitetura |
| [`docs/API.md`](docs/API.md) | Rotas da API e exemplos com `curl` |
| [`docs/SEGURANCA.md`](docs/SEGURANCA.md) | Mecanismos de segurança e limitações |
| [`docs/ENTREVISTA.md`](docs/ENTREVISTA.md) | Levantamento de necessidades com a empresa |

## Limitações

Assinatura eletrônica simples (Lei 14.063/2020), com certificado **de teste**. Em produção, a
Anjos Tecnologia precisa de um certificado A1 ICP-Brasil e HTTPS.
