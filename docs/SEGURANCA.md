# Segurança do Angel Signature

Detalhamento extraído do README original.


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

