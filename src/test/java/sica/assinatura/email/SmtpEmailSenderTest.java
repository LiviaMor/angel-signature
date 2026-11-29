package sica.assinatura.email;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import sica.assinatura.config.Configuracao;

/** Testa o cliente SMTP contra um servidor SMTP falso que grava a conversa. */
class SmtpEmailSenderTest {

    ServerSocket servidor;

    @BeforeEach
    void subir() throws IOException {
        servidor = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
    }

    @AfterEach
    void parar() throws IOException {
        servidor.close();
    }

    /** Atende uma conexao; {@code rcpt} e a resposta dada ao RCPT TO. Devolve as linhas recebidas. */
    CompletableFuture<List<String>> atender(String rcpt) {
        return CompletableFuture.supplyAsync(() -> {
            List<String> recebido = new ArrayList<>();
            try (Socket s = servidor.accept()) {
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
                OutputStream out = s.getOutputStream();
                responder(out, "220 smtp falso");
                boolean dados = false;
                String linha;
                while ((linha = in.readLine()) != null) {
                    recebido.add(linha);
                    if (dados) {
                        if (linha.equals(".")) {
                            dados = false;
                            responder(out, "250 aceito");
                        }
                    } else if (linha.startsWith("EHLO")) {
                        responder(out, "250-smtp falso\r\n250 8BITMIME");
                    } else if (linha.startsWith("RCPT")) {
                        responder(out, rcpt);
                        if (!rcpt.startsWith("250")) {
                            return recebido;
                        }
                    } else if (linha.equals("DATA")) {
                        dados = true;
                        responder(out, "354 envie");
                    } else if (linha.equals("QUIT")) {
                        responder(out, "221 tchau");
                        return recebido;
                    } else {
                        responder(out, "250 ok");
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return recebido;
        });
    }

    static void responder(OutputStream out, String texto) throws IOException {
        out.write((texto + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    @Test
    void segueOProtocoloEMontaMensagemMime() throws Exception {
        CompletableFuture<List<String>> conversa = atender("250 ok");
        SmtpEmailSender s = new SmtpEmailSender("127.0.0.1", servidor.getLocalPort(),
                "Angel Signature <nao-responda@angel.local>");

        s.enviar(new Mensagem("fulano@exemplo.com", "Assinatura solicitada: Contrato de Locação",
                "Olá, João.\n.linha que começa com ponto", "<p>Olá</p>",
                List.of(new Mensagem.Anexo("final.pdf", new byte[] {'%', 'P', 'D', 'F'}))));

        List<String> linhas = conversa.get(5, TimeUnit.SECONDS);
        assertEquals("EHLO angel-signature", linhas.get(0));
        assertEquals("MAIL FROM:<nao-responda@angel.local>", linhas.get(1));
        assertEquals("RCPT TO:<fulano@exemplo.com>", linhas.get(2));
        assertEquals("DATA", linhas.get(3));
        assertEquals("QUIT", linhas.get(linhas.size() - 1));
        assertTrue(linhas.contains("To: <fulano@exemplo.com>"));
        assertTrue(linhas.stream().anyMatch(l -> l.startsWith("From: Angel Signature <")));
        assertTrue(linhas.stream().anyMatch(l -> l.startsWith("Subject: =?UTF-8?B?")), "assunto com acento codificado");
        assertTrue(linhas.stream().anyMatch(l -> l.startsWith("Content-Disposition: attachment; filename=\"final.pdf\"")));
        // Nenhuma linha do DATA pode ser so "." antes do fim, nem ter mais de 998 caracteres.
        int fim = linhas.lastIndexOf(".");
        assertFalse(linhas.subList(4, fim).contains("."));
        assertTrue(linhas.stream().allMatch(l -> l.length() <= 998));
        // O texto, decodificado do base64, preserva os acentos.
        String texto = decodificarParte(linhas, "text/plain; charset=UTF-8");
        assertTrue(texto.contains("Olá, João."));
    }

    @Test
    void falhaDoServidorViraEmailException() {
        atender("550 caixa inexistente");
        SmtpEmailSender s = new SmtpEmailSender("127.0.0.1", servidor.getLocalPort(), "a@b.local");

        EmailException e = assertThrows(EmailException.class,
                () -> s.enviar(new Mensagem("x@exemplo.com", "A", "t", "h")));
        assertTrue(e.getMessage().contains("550"));
    }

    @Test
    void servidorForaDoArViraEmailException() throws IOException {
        int porta = servidor.getLocalPort();
        servidor.close();
        SmtpEmailSender s = new SmtpEmailSender("127.0.0.1", porta, "a@b.local");

        assertThrows(EmailException.class, () -> s.enviar(new Mensagem("x@exemplo.com", "A", "t", "h")));
    }

    @Test
    void rejeitaEnderecoComQuebraDeLinha() {
        assertThrows(IllegalArgumentException.class,
                () -> SmtpEmailSender.endereco("x@exemplo.com\r\nRCPT TO:<outro@exemplo.com>"));
        assertEquals("a@b.local", SmtpEmailSender.endereco("Nome <a@b.local>"));
    }

    @Test
    void fabricaEscolheSmtp() {
        Configuracao c = new Configuracao(Map.of("EMAIL_PROVIDER", "smtp", "SMTP_HOST", "mailpit"));
        assertTrue(EmailSenders.criar(c) instanceof SmtpEmailSender);
    }

    /** Junta as linhas base64 da parte com o Content-Type dado e decodifica. */
    static String decodificarParte(List<String> linhas, String tipo) {
        int i = linhas.indexOf("Content-Type: " + tipo);
        while (!linhas.get(i).isEmpty()) {
            i++;
        }
        StringBuilder b64 = new StringBuilder();
        for (i++; !linhas.get(i).isEmpty() && !linhas.get(i).startsWith("--"); i++) {
            b64.append(linhas.get(i));
        }
        return new String(Base64.getDecoder().decode(b64.toString()), StandardCharsets.UTF_8);
    }
}
