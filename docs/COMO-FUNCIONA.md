# Como o Angel Signature funciona

> Um guia sem jargão para quem vai usar, apresentar ou avaliar o sistema. A parte
> técnica completa está no [README](../README.md) e em
> [AMBIENTE-E-ARQUITETURA.md](AMBIENTE-E-ARQUITETURA.md).

---

## 1. De onde veio a ideia

A **Angel Signature (Anjos Tecnologia)** é uma empresa pequena de tecnologia. Na
[entrevista](ENTREVISTA.md), o Igor, representante da empresa, contou como os
contratos são assinados hoje:

> "Mandamos o PDF por e-mail. A pessoa imprime, assina, escaneia e devolve. Às vezes
> leva dias, e o arquivo volta torto, incompleto ou nem volta." (P1)

Daí vêm quatro problemas:

- **Demora e retrabalho:** imprimir, assinar, escanear e reenviar.
- **Falta de controle:** "preciso perguntar por e-mail quem já assinou e quem falta" (P4).
- **Falta de prova:** com o PDF escaneado, "não dá para provar quando foi assinado nem
  se alguém mexeu no arquivo depois" (P5).
- **Custo:** as plataformas prontas cobram por envelope, o que pesa para uma empresa
  pequena. A empresa quer algo próprio, gratuito e que rode na máquina dela (P3).

Quem assina são **pessoas de fora**, clientes e fornecedores, que "não querem criar conta
nem instalar programa só para assinar um contrato" (P2).

---

## 2. O que o sistema faz, numa história

A empresa precisa que **Maria**, uma cliente, assine um contrato.

1. **A funcionária da Angel** abre o painel, entra com usuário e senha, envia o PDF e
   informa o nome e o e-mail da Maria, marcando onde a assinatura deve ficar.
2. **A Maria recebe um e-mail** com um link só dela. Ela clica, vê o contrato no
   navegador do celular ou do computador, digita o nome, desenha a assinatura com o dedo
   ou o mouse e confirma. Não precisa criar conta nem instalar nada.
3. **Assim que a última pessoa assina**, o sistema monta sozinho o **PDF final**, com as
   assinaturas no lugar certo, uma página de auditoria (quem, quando e de onde) e um
   **selo digital** com data e hora oficiais.
4. **Todos recebem o PDF final por e-mail**, e uma cópia fica guardada no servidor de
   arquivos da empresa.
5. **Meses depois**, se alguém duvidar do contrato, qualquer pessoa pode abrir a página
   de **verificação**, enviar o PDF e ver se ele é autêntico e não foi alterado.

Durante todo o processo, a funcionária acompanha no painel em que pé está cada documento.

---

## 3. O que cada pedido do Igor virou no sistema

| O Igor disse que precisava… | O sistema resolve assim |
|---|---|
| Parar com o ciclo imprimir, assinar e escanear (P1) | Assinatura no navegador, por link, em minutos |
| Que o cliente não crie conta nem instale nada (P2) | O link do e-mail é a "chave" do signatário; abre em qualquer navegador |
| Custo zero, rodando na máquina da empresa (P3) | Só ferramentas gratuitas; roda num computador comum, sem hospedagem |
| Saber quem já assinou e quem falta (P4) | Painel com a situação de cada documento e de cada pessoa, e um resumo de aguardando, concluídos e recusados |
| Provar quando foi assinado e que ninguém alterou (P5) | Selo digital (PAdES) e carimbo de tempo oficial (RFC 3161) no PDF final |
| Que qualquer pessoa confira o PDF sem acessar o sistema (P6) | Página pública de verificação (`/verify`), sem login |
| Histórico completo: quem abriu, assinou, quando e de onde (P7) | Trilha de auditoria que não pode ser apagada nem editada |
| O signatário poder recusar e dizer o motivo (P8) | Botão de recusa com motivo |
| Só a verificação pode ser pública (P9) | O painel fica na rede interna; na internet só ficam a assinatura e a verificação |
| PDF final automático, enviado a todos e guardado (P10) | Finalização automática, e-mail com anexo e cópia no servidor de arquivos |
| Um servidor de arquivos interno no lugar de pendrive (P11) | Servidor de arquivos SiCA, usado pelo terminal ou pela aba Compartilhamento |
| Tudo que trafega precisa estar cifrado (P12) | Conexões protegidas com TLS (o "cadeado") |
| Só a empresa cria e envia documentos (P13) | Login com usuário e senha no painel |
| Link secreto, de uso único, que expira (P14) | Link imprevisível, que vale uma vez, expira em 7 dias e é invalidado ao reenviar |
| Termos de privacidade (LGPD) e poder trocar por certificado A1 (P15) | Página `/termos`; o certificado é trocado só na configuração |
| Não aceitar qualquer arquivo nem ser sobrecarregado (P16) | Só PDF de até 20 MB e limite de tentativas |
| Cifrar o servidor de arquivos interno (P17) | O servidor de arquivos exige conexão cifrada e um "crachá" digital (mTLS) |

Ainda falta um pedido: **expirar ou cancelar um documento parado** (P17).

---

## 4. Quem usa o quê

| Pessoa | O que faz | Como entra | Onde |
|---|---|---|---|
| **Funcionária da Angel** | Envia contratos, acompanha, baixa o PDF final, troca arquivos internos | Usuário e senha | Painel, **só na rede da empresa** |
| **Cliente ou fornecedor** | Lê, assina ou recusa o contrato | Pelo link que recebeu por e-mail | Página de assinatura |
| **Qualquer pessoa** | Confere se um PDF é autêntico | Sem login | Página de verificação |

---

## 5. Por dentro, em palavras simples

O Angel Signature é uma aplicação **cliente-servidor**: um programa **servidor** guarda e
entrega as informações, e os programas **clientes** pedem essas informações pela rede.

```
     Funcionária                 Cliente (Maria)            Qualquer pessoa
     (navegador)                  (navegador)                 (navegador)
          │ usuário e senha             │ link do e-mail             │ sem login
          ▼                             ▼                            ▼
   ┌─────────────┐            ┌────────────────────────────────────────────┐
   │ Painel      │            │ Assinatura e verificação (parte pública)   │
   │ (interno)   │            └────────────────────────────────────────────┘
   └──────┬──────┘                              │
          └──────────────┬──────────────────────┘
                         ▼
              Núcleo do Angel Signature
         (documentos, assinaturas, selo, e-mail)
                         │  conexão cifrada + "crachá" digital
                         ▼
              Servidor de arquivos (SiCA)  ◀── terminal (linha de comando)
```

- **Servidor de arquivos (SiCA):** é o coração cliente-servidor do projeto. Ele recebe
  pedidos como "liste os arquivos", "guarde este arquivo" e "me entregue aquele
  arquivo", e responde. Dá para usá-lo pelo **terminal** ou pela aba Compartilhamento.
- **Cadeado (TLS):** tudo que passa entre cliente e servidor vai cifrado. Quem
  interceptar só vê dados embaralhados.
- **Crachá digital (mTLS):** além do cadeado, o servidor de arquivos só conversa com
  quem apresenta um certificado emitido pelo próprio sistema. Sem esse "crachá", a
  conexão é recusada antes de qualquer pedido.
- **Login do painel:** a senha não fica guardada como texto, só uma "impressão digital"
  dela (hash). Depois do login, o navegador recebe um passe temporário (JWT) que vale
  30 minutos e deixa de valer na hora em que a pessoa clica em Sair. Depois de 5 senhas
  erradas, a conta fica bloqueada por 15 minutos.
- **Duas portas:** a parte que o cliente usa (assinatura e verificação) fica separada do
  painel. Se a empresa abrir o sistema para a internet, só a parte pública fica exposta.
- **Selo digital e carimbo de tempo:** o PDF final recebe um selo que "trinca" se alguém
  mudar um único caractere, e uma data e hora fornecidas por um serviço externo (FreeTSA),
  que provam quando o documento foi fechado.
- **Auditoria:** cada passo (criado, enviado, aberto, assinado, recusado, finalizado) é
  anotado com data, hora, IP e navegador, e o banco não permite apagar nem editar essas
  anotações.
- **E-mail:** o sistema pode só mostrar o link na tela (modo de testes), entregar a uma
  caixa de e-mail local (Mailpit) ou enviar de verdade pelo **Resend**. Com o plano
  gratuito e sem domínio próprio, o Resend só entrega ao e-mail do dono da conta.

---

## 6. Como instalar e usar (programa instalável)

O Angel Signature pode ser instalado como um programa comum, com o Java **embutido**.
Quem instala não precisa de Java, Maven, Docker nem conhecimento técnico.

| Sistema | Arquivo | Como abrir |
|---|---|---|
| macOS | `AngelSignature-1.0.0.dmg` | Abra o `.dmg` e arraste para Aplicativos. Na primeira vez, clique com o botão direito em **Abrir** (o programa não é assinado pela Apple) |
| Windows | `AngelSignature-…-windows.zip` | Descompacte e abra `AngelSignature.exe`. Se o Windows avisar, clique em **Mais informações → Executar assim mesmo**. Uma janela preta mostra o que está acontecendo; fechá-la encerra o programa |
| Linux | pacote `.deb` (`angelsignature_…_amd64.deb`) | `sudo apt install ./<arquivo>.deb` e abra pelo menu (Escritório), ou rode `/opt/angelsignature/bin/AngelSignature` |

**Na primeira abertura**, o programa:

1. cria a pasta **`AngelSignature`** dentro da pasta do usuário (no Mac e no Linux,
   `~/AngelSignature`; no Windows, `C:\Users\<nome>\AngelSignature`);
2. cria ali o arquivo **`config.env`** com senhas sorteadas, incluindo a senha do usuário
   `admin` (linha `ADMIN_PASSWORD`);
3. gera os certificados de teste;
4. liga o servidor de arquivos e o painel, e abre o navegador em
   **http://localhost:8081**.

| Na pasta `AngelSignature` | O que é |
|---|---|
| `config.env` | Configurações e senhas. Não compartilhe |
| `data/` | Banco com documentos, usuários e auditoria |
| `storage/` | PDFs originais e finais |
| `server-files/` | Arquivos do servidor de arquivos, incluindo os PDFs finais |
| `certs/` | Certificados de teste |
| `logs/angel-signature.log` | O que o programa fez. No modo de testes, os links de assinatura aparecem aqui |

**Para enviar e-mails de verdade:** no `config.env`, troque `EMAIL_PROVIDER=console` por
`EMAIL_PROVIDER=resend`, preencha `RESEND_API_KEY` e abra o programa de novo.

**Para o cliente assinar de outro aparelho:** troque `localhost` em `BASE_URL` pelo IP do
computador na rede (ou por um endereço público, se a empresa publicar a parte pública).

**Quem gera os instaladores** (equipe): `scripts/gerar-executavel.sh` no Mac e no Linux,
e `scripts\gerar-executavel.ps1` no Windows. Para gerar os três de uma vez, use o
workflow **Executáveis** na aba Actions do GitHub.

---

## 7. O que o sistema não faz (e por quê)

- **Não é assinatura ICP-Brasil do signatário.** É assinatura eletrônica (Lei
  14.063/2020): a pessoa é identificada pelo acesso ao e-mail e pelo nome digitado. Se o
  link for encaminhado, outra pessoa consegue assinar. Por isso o link é pessoal, expira
  e tudo fica na auditoria.
- **O certificado incluído é de teste.** Leitores de PDF mostram o selo como "não
  confiável" até a empresa usar um certificado A1 real, o que é só configuração.
- **Ainda não expira nem cancela documentos parados.** Só o link de cada pessoa expira.
- **Um usuário por enquanto.** O sistema já está preparado para vários (com papéis),
  mas falta a tela de cadastro.

---

## 8. Como isso se encaixa no Projeto Integrador

O PI pede uma **aplicação cliente-servidor de consulta de informações**, com proteção da
comunicação, para uma necessidade real de uma instituição. No Angel Signature:

- **Consultas:** a funcionária consulta a situação dos documentos e a auditoria; qualquer
  pessoa consulta a autenticidade de um PDF; e o terminal consulta e baixa arquivos do
  servidor.
- **Cliente-servidor:** o servidor de arquivos SiCA recebe os pedidos pela rede, processa
  e responde; os clientes são o terminal e o navegador.
- **Segurança da comunicação:** TLS e mTLS com a biblioteca de segurança do próprio Java,
  além de login e separação entre a parte pública e a interna.
- **Necessidade real:** cada funcionalidade responde a uma pergunta da entrevista com o
  Igor (seção 3).
