package sica.assinatura.web;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import sica.assinatura.servico.ValidacaoException;
import sica.assinatura.servico.VerificacaoServico;
import sica.assinatura.util.Json;

public final class VerificacaoApi {

    private static final long MARGEM_MULTIPART = 64L * 1024;

    private final VerificacaoServico servico;
    private final long maxPdfBytes;

    public VerificacaoApi(VerificacaoServico servico, long maxPdfBytes) {
        this.servico = servico;
        this.maxPdfBytes = maxPdfBytes;
    }

    public void registrar(HttpServer server) {
        server.createContext("/verify", this::tratar);
    }

    private void tratar(HttpExchange ex) throws IOException {
        try {
            ex.getResponseHeaders().set("Cache-Control", "no-store");
            ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

            String caminho = ex.getRequestURI().getPath();

            if ("GET".equals(ex.getRequestMethod())) {
                switch (caminho) {
                    case "/verify" -> recurso(ex,
                            "/verificacao-web/index.html",
                            "text/html; charset=utf-8");
                    case "/verify/app.js" -> recurso(ex,
                            "/verificacao-web/app.js",
                            "text/javascript; charset=utf-8");
                    case "/verify/app.css" -> recurso(ex,
                            "/verificacao-web/app.css",
                            "text/css; charset=utf-8");
                    default -> Http.erro(ex, 404, "Rota nao encontrada.");
                }
                return;
            }

            if (!"/verify".equals(caminho)) {
                Http.erro(ex, 404, "Rota nao encontrada.");
                return;
            }

            Http.exigirMetodo(ex, "POST");

            byte[] corpo = Http.lerCorpo(
                    ex, maxPdfBytes + MARGEM_MULTIPART);

            List<Multipart.Parte> partes = Multipart.analisar(
                    ex.getRequestHeaders().getFirst("Content-Type"),
                    corpo);

            Multipart.Parte arquivo =
                    Multipart.arquivo(partes, "arquivo");

            if (arquivo == null
                    || arquivo.conteudo() == null
                    || arquivo.conteudo().length == 0) {
                throw new ValidacaoException(
                        "Envie um PDF no campo 'arquivo'.");
            }

            if (arquivo.conteudo().length > maxPdfBytes) {
                Http.erro(ex, 413, "PDF acima do tamanho permitido.");
                return;
            }

            VerificacaoServico.Resultado r =
                    servico.verificar(arquivo.conteudo());

            Http.json(ex, 200, Json.objeto(
                    "autentico", String.valueOf(r.autentico()),
                    "integro", String.valueOf(r.integro()),
                    "registrado", String.valueOf(r.registrado()),
                    "carimboPresente", String.valueOf(r.carimboPresente()),
                    "carimboValido", String.valueOf(r.carimboValido()),
                    "sha256", Json.texto(r.sha256()),
                    "envelopeId", Json.texto(r.envelopeId()),
                    "titulo", Json.texto(r.titulo()),
                    "dataCarimbo", Json.texto(r.dataCarimbo()),
                    "motivo", Json.texto(r.motivo())));
        } catch (Http.MetodoNaoPermitidoException e) {
            Http.erro(ex, 405, "Metodo nao permitido.");
        } catch (Http.CorpoGrandeException e) {
            Http.erro(ex, 413, "Requisicao maior que o limite permitido.");
        } catch (ValidacaoException e) {
            Http.erro(ex, 400, e.getMessage());
        } catch (Exception e) {
            System.err.println("[Verificacao] Erro interno: " + e);
            Http.erro(ex, 500, "Erro interno.");
        } finally {
            ex.close();
        }
    }

    private static void recurso(
            HttpExchange ex,
            String caminho,
            String contentType) throws IOException {
        ex.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'none'; script-src 'self'; "
                        + "style-src 'self'; connect-src 'self'; "
                        + "form-action 'self'; base-uri 'none'; "
                        + "frame-ancestors 'none'");

        try (InputStream in =
                     VerificacaoApi.class.getResourceAsStream(caminho)) {
            if (in == null) {
                Http.erro(ex, 404, "Recurso nao encontrado.");
                return;
            }

            Http.bytes(ex, 200, contentType, in.readAllBytes());
        }
    }
}
