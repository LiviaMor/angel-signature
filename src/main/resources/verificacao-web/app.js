'use strict';

const $ = (id) => document.getElementById(id);

const formulario = $('form-verificar');
const arquivo = $('arquivo');
const botao = $('botao-verificar');
const status = $('status-verificacao');
const resultado = $('resultado');

function mensagem(texto, erro = false) {
  status.hidden = !texto;
  status.textContent = texto;
  status.className = 'msg' + (erro ? ' erro' : '');
}

function dataUtc(iso) {
  if (!iso) return '—';

  const data = new Date(iso);
  if (Number.isNaN(data.getTime())) return iso;

  return new Intl.DateTimeFormat('pt-BR', {
    dateStyle: 'short',
    timeStyle: 'medium',
    timeZone: 'America/Sao_Paulo'
  }).format(data) + ' (horário de Brasília)';
}

function mostrarResultado(dados) {
  const autentico = dados.autentico === true;

  $('situacao').className = 'badge ' +
    (autentico ? 'concluido' : 'recusado');

  $('situacao').textContent = autentico
    ? 'Autêntico'
    : 'Não autenticado';

  $('titulo-resultado').textContent = autentico
    ? 'Documento autêntico e íntegro'
    : 'Verificação não aprovada';

  $('motivo').textContent = autentico
    ? 'O arquivo corresponde ao PDF final registrado e seu selo digital foi verificado.'
    : dados.motivo || 'Não foi possível confirmar a autenticidade.';

  $('documento').textContent = dados.titulo || 'Não identificado';
  $('envelope-id').textContent = dados.envelopeId || '—';
  $('hash').textContent = dados.sha256 || '—';

  $('registro').textContent = dados.registrado
    ? 'Encontrado no Angel Signature'
    : 'Não encontrado';

  $('integridade').textContent = autentico && dados.integro
    ? 'Confirmada'
    : 'Não confirmada';

  if (!dados.registrado || (!autentico && !dados.carimboPresente)) {
    $('carimbo').textContent = 'Não confirmado';
  } else if (!dados.carimboPresente) {
    $('carimbo').textContent = 'Não presente';
  } else {
    $('carimbo').textContent = dados.carimboValido
      ? 'Válido criptograficamente'
      : 'Inválido';
  }

  $('data-carimbo').textContent = dataUtc(dados.dataCarimbo);

  resultado.hidden = false;
}

async function erroDe(resposta) {
  try {
    const dados = await resposta.json();
    return dados.erro || 'Erro ' + resposta.status;
  } catch {
    return 'Erro ' + resposta.status;
  }
}

formulario.addEventListener('submit', async (evento) => {
  evento.preventDefault();

  if (!arquivo.files.length) {
    mensagem('Selecione um documento PDF.', true);
    arquivo.focus();
    return;
  }

  botao.disabled = true;
  resultado.hidden = true;
  mensagem('Verificando documento…');

  try {
    const resposta = await fetch('/verify', {
      method: 'POST',
      body: new FormData(formulario),
      cache: 'no-store'
    });

    if (!resposta.ok) {
      throw new Error(await erroDe(resposta));
    }

    const dados = await resposta.json();
    mostrarResultado(dados);
    mensagem('');
  } catch (erro) {
    mensagem(erro.message || 'Falha ao verificar o documento.', true);
  } finally {
    botao.disabled = false;
  }
});

arquivo.addEventListener('change', () => {
  resultado.hidden = true;
  mensagem('');
});
