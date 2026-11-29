package sica.assinatura.web;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.Calendar;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

import sica.assinatura.PdfsDeTeste;
import sica.assinatura.config.Configuracao;
import sica.assinatura.email.EmailFalso;
import sica.assinatura.pdf.CertificadosDeTeste;
import sica.assinatura.pdf.SeloPades;
import sica.assinatura.repositorio.Banco;
import sica.assinatura.seguranca.Hashes;

class VerificacaoApiTest {

    private static final String BOUNDARY = "VerifyTestBoundary";

    @TempDir
    Path temp;

    private HttpServer server;
    private HttpClient cliente;
    private Banco banco;
    private String base;

    @BeforeEach
    void preparar() throws Exception {
        Path arquivoBanco = temp.resolve("api.db");

        Configuracao config = new Configuracao(Map.of(
                "ADMIN_PASSWORD", SessaoDeTeste.SENHA, "JWT_SECRET", SessaoDeTeste.SEGREDO,
                "SICA_DB_PATH", arquivoBanco.toString(),
                "SICA_STORAGE_DIR", temp.resolve("storage").toString(),
                "MAX_PDF_BYTES", "200000",
                "TSA_URL", "none"));

        banco = new Banco(arquivoBanco);

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        AssinaturaApi.criar(config, new EmailFalso())
                .registrar(server);

        server.start();

        cliente = HttpClient.newHttpClient();
        base = "http://127.0.0.1:"
                + server.getAddress().getPort();
    }

    @AfterEach
    void parar() {
        if (server != null) {
            server.stop(0);
        }
    }

    private byte[] multipart(byte[] arquivo) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        out.write(("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; "
                + "name=\"arquivo\"; filename=\"teste.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));

        out.write(arquivo);

        out.write(("\r\n--" + BOUNDARY + "--\r\n")
                .getBytes(StandardCharsets.UTF_8));

        return out.toByteArray();
    }

    private HttpResponse<String> enviar(byte[] pdf)
            throws Exception {

        HttpRequest requisicao = HttpRequest.newBuilder(
                        URI.create(base + "/verify"))
                .header("Content-Type",
                        "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(
                        multipart(pdf)))
                .build();

        return cliente.send(requisicao,
                HttpResponse.BodyHandlers.ofString());
    }

    private void registrarFinal(byte[] pdf) throws Exception {
        String id = UUID.randomUUID().toString();

        try (Connection c = banco.abrir();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO envelopes (
                         id, titulo, status, sha256_original,
                         sha256_final, caminho_original,
                         caminho_final, criado_em, concluido_em
                     ) VALUES (?, ?, 'COMPLETED', ?, ?, ?, ?, ?, ?)
                     """)) {

            ps.setString(1, id);
            ps.setString(2, "Documento HTTP");
            ps.setString(3, Hashes.sha256Hex(new byte[] {1}));
            ps.setString(4, Hashes.sha256Hex(pdf));
            ps.setString(5, id + "/original.pdf");
            ps.setString(6, id + "/final.pdf");
            ps.setString(7, Instant.now().toString());
            ps.setString(8, Instant.now().toString());

            ps.executeUpdate();
        }
    }

    @Test
    void verificaPdfAssinadoSemChaveDeAdministrador()
            throws Exception {

        byte[] original = PdfsDeTeste.simples("Contrato");

        byte[] assinado = new SeloPades(
                CertificadosDeTeste.servico(), null)
                .selar(original, "Teste", Calendar.getInstance());

        registrarFinal(assinado);

        HttpResponse<String> resposta = enviar(assinado);

        assertEquals(200, resposta.statusCode(), resposta.body());
        assertTrue(resposta.body().contains("\"autentico\":true"),
                resposta.body());
        assertTrue(resposta.body().contains("\"integro\":true"),
                resposta.body());
        assertTrue(resposta.body().contains("\"registrado\":true"),
                resposta.body());
    }

    @Test
    void pdfDesconhecidoRetornaResultadoNegativo()
            throws Exception {

        HttpResponse<String> resposta =
                enviar(PdfsDeTeste.simples("Desconhecido"));

        assertEquals(200, resposta.statusCode());
        assertTrue(resposta.body().contains("\"autentico\":false"));
        assertTrue(resposta.body().contains("\"registrado\":false"));
    }

    @Test
    void arquivoInvalidoRetorna400() throws Exception {
        HttpResponse<String> resposta =
                enviar("nao e PDF".getBytes(StandardCharsets.UTF_8));

        assertEquals(400, resposta.statusCode());
        assertTrue(resposta.body().contains("\"erro\""));
    }

    @Test
    void pdfAcimaDoLimiteRetorna413() throws Exception {
        byte[] grande = new byte[300_000];

        HttpResponse<String> resposta = enviar(grande);

        assertEquals(413, resposta.statusCode());
    }

    @Test
    void metodoNaoPermitidoRetorna405() throws Exception {
        HttpRequest requisicao = HttpRequest.newBuilder(
                        URI.create(base + "/verify"))
                .DELETE()
                .build();

        HttpResponse<String> resposta = cliente.send(
                requisicao, HttpResponse.BodyHandlers.ofString());

        assertEquals(405, resposta.statusCode());
    }

    @Test
    void conteudoNaoMultipartRetorna400() throws Exception {
        HttpRequest requisicao = HttpRequest.newBuilder(
                        URI.create(base + "/verify"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        HttpResponse<String> resposta = cliente.send(
                requisicao, HttpResponse.BodyHandlers.ofString());

        assertEquals(400, resposta.statusCode());
    }
}
