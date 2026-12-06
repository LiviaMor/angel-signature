# API do Angel Signature

Referência extraída do README original. Para subir o ambiente, veja o [README](../README.md).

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

