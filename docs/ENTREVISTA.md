# Entrevista — Levantamento de necessidades

| | |
|---|---|
| **Instituição** | Angel Signature — Anjos Tecnologia (empresa privada, tecnologia) |
| **Representante** | Igor |
| **Equipe** | Livia, Kassia, Luciana, Igor, Gustavo |
| **Objetivo** | Identificar a necessidade da instituição e definir as informações que a aplicação deve disponibilizar |

**E** = equipe · **R** = representante

---

## Perguntas e respostas

### Contexto atual

**P1. E:** Como a empresa coleta assinaturas hoje?
**R:** Mandamos o PDF por e-mail. A pessoa imprime, assina, escaneia e devolve. Às vezes leva dias, e o arquivo volta torto, incompleto ou nem volta.

**P2. E:** Quem assina esses documentos?
**R:** Principalmente pessoas de fora: clientes e fornecedores. Muitos não querem criar conta nem instalar programa só para assinar um contrato.

**P3. E:** Por que não usar uma plataforma pronta?
**R:** O custo por envelope pesa para uma empresa pequena. Queremos uma solução própria, com ferramentas gratuitas, que rode na nossa máquina.

### Problema

**P4. E:** Qual é a maior dificuldade do processo?
**R:** Não saber em que pé está cada documento. Preciso perguntar por e-mail quem já assinou e quem falta.

**P5. E:** Já tiveram problema para provar uma assinatura?
**R:** Sim. Com o PDF escaneado não dá para provar quando foi assinado nem se alguém mexeu no arquivo depois.

**P6. E:** Quem recebe o contrato assinado consegue conferir se ele é verdadeiro?
**R:** Hoje não. Gostaria que qualquer pessoa pudesse conferir o PDF sem precisar de acesso ao sistema.

### Informações a disponibilizar

**P7. E:** O que o emissor precisa consultar?
**R:** A lista de documentos, o status de cada signatário e, se der problema, o histórico completo: quem abriu, quem assinou, quando e de onde. Também um resumo com quantos documentos estão aguardando, concluídos e recusados.

**P8. E:** E o signatário, o que ele precisa ver e fazer?
**R:** Só o documento dele. Ele abre pelo link, confere, assina e depois baixa o PDF final. Se não concordar, precisa poder recusar e dizer o porquê.

**P9. E:** O que pode ser público?
**R:** Só a verificação de autenticidade. O conteúdo dos documentos e os dados das pessoas, nunca.

**P10. E:** Como o documento deve chegar ao fim do processo?
**R:** Quando o último assinar, quero o PDF pronto automaticamente, com as assinaturas no lugar certo e uma página de auditoria, enviado a todos por e-mail e guardado no nosso servidor de arquivos. Se algo falhar nessa etapa, quero poder refazer.

**P11. E:** Como os arquivos internos são trocados hoje?
**R:** Por pendrive ou e-mail. Seria útil um servidor de arquivos na rede interna, usado pelo terminal ou por uma página.

### Segurança e informações sensíveis

**P12. E:** Que dados são sensíveis?
**R:** O conteúdo dos contratos, nomes e e-mails. Tudo que trafega entre cliente e servidor precisa estar cifrado.

**P13. E:** Quem pode criar e enviar documentos?
**R:** Só nós, o emissor. Uma chave de acesso basta neste momento.

**P14. E:** O link enviado por e-mail basta para identificar o signatário?
**R:** Sim, desde que seja secreto, sirva uma vez só, expire e que o nome digitado seja conferido. Se o link vazar, reenviar precisa invalidar o anterior.

**P15. E:** Há exigências legais?
**R:** A LGPD, por isso precisamos de termos de privacidade publicados. Para validade ICP-Brasil completa, queremos poder trocar para um certificado A1 sem reescrever o sistema.

**P16. E:** E contra uso indevido?
**R:** O sistema não pode aceitar qualquer arquivo nem ser sobrecarregado. Limites de tamanho e de tentativas são bem-vindos.

### Prioridades

**P17. E:** O que mais seria desejável?
**R:** Cifrar também o servidor de arquivos interno e poder cancelar ou expirar um documento parado.

**P18. E:** Como vai avaliar se a solução atende?
**R:** Conseguir enviar um contrato, acompanhar as assinaturas, receber o PDF final e conferir a autenticidade, tudo sem custo e rodando localmente.

---

## Conclusões

**Necessidade:** a coleta de assinaturas é manual, lenta e não prova autoria, data nem integridade, e o emissor não tem visibilidade do andamento.
**Informações para consulta:** status dos documentos e signatários e trilha de auditoria (emissor); autenticidade do PDF (público).
**Restrições:** custo zero, execução local, dados sensíveis cifrados e nunca públicos.

### Requisitos levantados

| Pergunta | ID | Requisito |
|---|---|---|
| P1 | RF01 | Criar um documento com título e PDF (até 20 MB), registrando seu hash SHA-256 |
| P1, P2 | RF02 | Cadastrar signatários com nome, e-mail e posição da assinatura no PDF |
| P1, P14 | RF03 | Enviar convite por e-mail com link único, válido por 7 dias; o reenvio invalida o anterior |
| P2, P8 | RF04 | O signatário visualiza o documento no navegador, sem conta e sem instalar nada |
| P8, P14 | RF05 | Assinar com nome conferido, assinatura desenhada, aceite e hash conferido, uma única vez por link |
| P8 | RF06 | Recusar a assinatura informando o motivo |
| P5, P10 | RF07 | Gerar automaticamente o PDF final com assinaturas, página de auditoria, selo digital PAdES e carimbo de tempo |
| P10 | RF08 | Refazer a finalização em caso de falha |
| P10 | RF09 | Enviar o PDF final a todos por e-mail e publicá-lo no servidor de arquivos |
| P4, P7 | RF10 | Consultar os documentos e o status de cada signatário |
| P5, P7 | RF11 | Consultar a trilha de auditoria (data e hora, IP, navegador, hash) e os indicadores |
| P8 | RF12 | Baixar o PDF final (emissor e signatário) |
| P6, P9 | RF13 | Consulta pública da autenticidade de um PDF, sem acesso ao sistema |
| P11 | RF14 | Servidor de arquivos cliente-servidor (listar, enviar, baixar) pelo terminal e por página web |
| P15 | RF15 | Publicar os Termos de Privacidade e Uso |
| P12 | RNF01 | Comunicação cifrada entre cliente e servidor (TLS) |
| P13 | RNF02 | Gestão restrita ao emissor por chave de acesso |
| P14 | RNF03 | Link secreto e imprevisível, que não fica exposto no banco |
| P5 | RNF04 | Histórico de auditoria que não pode ser alterado nem apagado |
| P5 | RNF05 | O documento original nunca é sobrescrito; integridade comprovada por hash |
| P9, P12 | RNF06 | Não expor dados sensíveis (conteúdo, nomes, e-mails, links) |
| P16 | RNF07 | Limites de tamanho e de tentativas e validação dos arquivos recebidos |
| P3 | RNF08 | Usar apenas ferramentas gratuitas |
| P15 | RNF09 | Permitir trocar o certificado por um A1 ICP-Brasil só por configuração |
| P3, P18 | RNF10 | Executar localmente, sem infraestrutura de hospedagem |
| P17 | RD01 | (Desejável) Cifrar também o servidor de arquivos interno |
| P17 | RD02 | (Desejável) Expirar e cancelar documentos parados |
