package sica.assinatura.email;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

/**
 * Envia e-mails por SMTP simples (RFC 5321), usando apenas sockets do JDK.
 *
 * <p>Feito para o <b>servidor de e-mail local de desenvolvimento</b> (Mailpit,
 * no Docker): sem autenticacao e sem TLS. Nao use com um servidor SMTP real
 * na internet; em producao use o provedor {@code resend}.</p>
 *
 * <h2>Conversa SMTP</h2>
 * <pre>
 *   servidor: 220 pronto
 *   cliente:  EHLO angel-signature        servidor: 250 ...
 *   cliente:  MAIL FROM:&lt;remetente&gt;      servidor: 250
 *   cliente:  RCPT TO:&lt;destinatario&gt;     servidor: 250
 *   cliente:  DATA                        servidor: 354
 *   cliente:  (mensagem MIME) + "."       servidor: 250
 *   cliente:  QUIT                        servidor: 221
 * </pre>
 *
 * <p>A mensagem e montada em MIME: texto e HTML como alternativas, mais os
 * anexos. Todos os corpos vao em base64, o que evita problemas com acentos,
 * linhas longas e linhas comecando com ponto (que encerrariam o DATA).</p>
 */
public final class SmtpEmailSender implements EmailSender {

    private static final int TIMEOUT_CONEXAO_MS = 10_000;
    private static final int TIMEOUT_LEITURA_MS = 15_000;
    private static final Base64.Encoder MIME = Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.US_ASCII));

    private final String host;
    private final int porta;
    private final String remetenteCabecalho;
    private final String remetenteEndereco;

    /**
     * @param host      servidor SMTP (ex.: {@code mailpit})
     * @param porta     porta SMTP (ex.: {@code 1025})
     * @param remetente remetente, como {@code Nome <email@dominio>} ou so o e-mail
     */
    public SmtpEmailSender(String host, int porta, String remetente) {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("SMTP_HOST ausente.");
        }
        this.host = host;
        this.porta = porta;
        this.remetenteEndereco = endereco(remetente);
        this.remetenteCabecalho = cabecalhoEndereco(remetente);
    }

    @Override
    public void enviar(Mensagem m) throws EmailException {
        String destinatario = endereco(m.para());
        byte[] conteudo = montar(m, destinatario).getBytes(StandardCharsets.US_ASCII);
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, porta), TIMEOUT_CONEXAO_MS);
            socket.setSoTimeout(TIMEOUT_LEITURA_MS);
            BufferedReader entrada = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            OutputStream saida = socket.getOutputStream();

            esperar(entrada, 220);
            comando(saida, entrada, "EHLO angel-signature", 250);
            comando(saida, entrada, "MAIL FROM:<" + remetenteEndereco + ">", 250);
            comando(saida, entrada, "RCPT TO:<" + destinatario + ">", 250);
            comando(saida, entrada, "DATA", 354);
            saida.write(conteudo);
            // A mensagem ja termina em CRLF; a linha "." encerra o DATA.
            comando(saida, entrada, ".", 250);
            comando(saida, entrada, "QUIT", 221);
        } catch (IOException e) {
            throw new EmailException("Falha de comunicacao com o servidor SMTP " + host + ":" + porta
                    + ": " + e.getMessage(), e);
        }
    }

    /** Monta a mensagem MIME completa (cabecalhos + corpo), em ASCII puro. */
    private String montar(Mensagem m, String destinatario) {
        String misto = "misto-" + UUID.randomUUID();
        String alternativo = "alt-" + UUID.randomUUID();
        StringBuilder s = new StringBuilder();
        linha(s, "From: " + remetenteCabecalho);
        linha(s, "To: <" + destinatario + ">");
        linha(s, "Subject: " + codificarCabecalho(semQuebras(m.assunto())));
        linha(s, "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US)
                .format(ZonedDateTime.now()));
        linha(s, "Message-ID: <" + UUID.randomUUID() + "@angel-signature.local>");
        linha(s, "MIME-Version: 1.0");
        linha(s, "Content-Type: multipart/mixed; boundary=\"" + misto + "\"");
        linha(s, "");

        linha(s, "--" + misto);
        linha(s, "Content-Type: multipart/alternative; boundary=\"" + alternativo + "\"");
        linha(s, "");
        parte(s, alternativo, "text/plain; charset=UTF-8", null,
                texto(m.texto()).getBytes(StandardCharsets.UTF_8));
        parte(s, alternativo, "text/html; charset=UTF-8", null,
                texto(m.html()).getBytes(StandardCharsets.UTF_8));
        linha(s, "--" + alternativo + "--");

        for (Mensagem.Anexo a : m.anexos()) {
            String nome = codificarCabecalho(semQuebras(a.nome()).replace("\"", ""));
            parte(s, misto, tipoAnexo(a.nome()) + "; name=\"" + nome + "\"",
                    "attachment; filename=\"" + nome + "\"", a.conteudo());
        }
        linha(s, "--" + misto + "--");
        return s.toString();
    }

    private static void parte(StringBuilder s, String fronteira, String tipo, String disposicao,
                              byte[] corpo) {
        linha(s, "--" + fronteira);
        linha(s, "Content-Type: " + tipo);
        linha(s, "Content-Transfer-Encoding: base64");
        if (disposicao != null) {
            linha(s, "Content-Disposition: " + disposicao);
        }
        linha(s, "");
        linha(s, MIME.encodeToString(corpo));
    }

    private static void linha(StringBuilder s, String texto) {
        s.append(texto).append("\r\n");
    }

    /** Envia um comando e confere o codigo da resposta. */
    private static void comando(OutputStream saida, BufferedReader entrada, String cmd, int esperado)
            throws IOException, EmailException {
        saida.write((cmd + "\r\n").getBytes(StandardCharsets.US_ASCII));
        saida.flush();
        esperar(entrada, esperado);
    }

    /**
     * Le a resposta do servidor (que pode ter varias linhas: "250-..." continua,
     * "250 ..." encerra) e confere o codigo.
     */
    private static void esperar(BufferedReader entrada, int esperado) throws IOException, EmailException {
        String linha;
        do {
            linha = entrada.readLine();
            if (linha == null) {
                throw new IOException("conexao encerrada pelo servidor");
            }
        } while (linha.length() > 3 && linha.charAt(3) == '-');
        int codigo;
        try {
            codigo = Integer.parseInt(linha.substring(0, Math.min(3, linha.length())));
        } catch (NumberFormatException e) {
            throw new EmailException("Resposta SMTP invalida: " + linha);
        }
        if (codigo != esperado && !(esperado == 250 && codigo == 251)) {
            throw new EmailException("Servidor SMTP respondeu " + linha);
        }
    }

    /** Extrai o e-mail de {@code Nome <email>} e rejeita quebras de linha (injecao de comandos). */
    static String endereco(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("Endereco de e-mail ausente.");
        }
        if (valor.indexOf('\r') >= 0 || valor.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Endereco de e-mail invalido.");
        }
        String v = valor.trim();
        int ini = v.lastIndexOf('<');
        int fim = v.lastIndexOf('>');
        if (ini >= 0 && fim > ini) {
            v = v.substring(ini + 1, fim).trim();
        }
        if (v.isEmpty() || v.chars().anyMatch(c -> c < 0x21 || c > 0x7e || c == '<' || c == '>')) {
            throw new IllegalArgumentException("Endereco de e-mail invalido.");
        }
        return v;
    }

    /** Cabecalho {@code From}: o nome (se houver) codificado + o endereco. */
    private static String cabecalhoEndereco(String valor) {
        String email = endereco(valor);
        int ini = valor.lastIndexOf('<');
        String nome = ini > 0 ? semQuebras(valor.substring(0, ini)).trim().replace("\"", "") : "";
        return nome.isEmpty() ? "<" + email + ">" : codificarCabecalho(nome) + " <" + email + ">";
    }

    /** Codifica texto com acentos para cabecalho (RFC 2047); ASCII simples fica como esta. */
    static String codificarCabecalho(String texto) {
        if (texto.chars().allMatch(c -> c >= 0x20 && c < 0x7f)) {
            return texto;
        }
        return "=?UTF-8?B?" + Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8))
                + "?=";
    }

    private static String semQuebras(String texto) {
        return texto == null ? "" : texto.replaceAll("[\\r\\n]+", " ");
    }

    private static String texto(String texto) {
        return texto == null ? "" : texto;
    }

    private static String tipoAnexo(String nome) {
        return nome != null && nome.toLowerCase(Locale.ROOT).endsWith(".pdf")
                ? "application/pdf" : "application/octet-stream";
    }
}
