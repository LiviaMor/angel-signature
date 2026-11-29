package sica.assinatura.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

import sica.assinatura.config.Configuracao;
import sica.assinatura.email.EmailFalso;

/** Login por HTTP, cookie de sessao, logout, CSRF, limite de tentativas e separacao publico/interno. */
class AutenticacaoApiTest {

    @TempDir
    Path pasta;

    HttpServer interno;
    HttpServer publico;
    HttpClient http = HttpClient.newHttpClient();
    String base;
    String basePublica;

    @BeforeEach
    void subir() throws Exception {
        Configuracao cfg = new Configuracao(Map.of(
                "SICA_DB_PATH", pasta.resolve("auth.db").toString(),
                "SICA_STORAGE_DIR", pasta.resolve("storage").toString(),
                "ADMIN_PASSWORD", SessaoDeTeste.SENHA,
                "JWT_SECRET", SessaoDeTeste.SEGREDO));
        AssinaturaApi api = AssinaturaApi.criar(cfg, new EmailFalso());
        interno = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        publico = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        api.registrarInterno(interno);
        api.registrarPublico(publico);
        interno.start();
        publico.start();
        base = "http://127.0.0.1:" + interno.getAddress().getPort();
        basePublica = "http://127.0.0.1:" + publico.getAddress().getPort();
    }

    @AfterEach
    void parar() {
        interno.stop(0);
        publico.stop(0);
    }

    private HttpResponse<String> login(String usuario, String senha, String origem) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + "/auth/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("login=" + usuario + "&senha=" + senha));
        if (origem != null) {
            b.header("Origin", origem);
        }
        return http.send(b.build(), BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String url, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).GET();
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        return http.send(b.build(), BodyHandlers.ofString());
    }

    @Test
    void loginGravaCookieHttpOnlySameSiteStrict() throws Exception {
        HttpResponse<String> r = login(SessaoDeTeste.USUARIO, SessaoDeTeste.SENHA, base);
        assertEquals(200, r.statusCode());
        String cookie = r.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.startsWith(AutenticacaoApi.COOKIE + "="), cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Strict"), cookie);
        assertTrue(cookie.contains("Max-Age=1800"), cookie);
        assertFalse(cookie.contains("Secure"), "HTTP local nao recebe Secure: " + cookie);
        assertFalse(r.body().contains("eyJ"), "o token nao vai no corpo: " + r.body());
    }

    @Test
    void senhaErradaRetorna401SemCookie() throws Exception {
        HttpResponse<String> r = login(SessaoDeTeste.USUARIO, "errada", null);
        assertEquals(401, r.statusCode());
        assertTrue(r.headers().firstValue("Set-Cookie").isEmpty());
    }

    @Test
    void meExigeSessaoELogoutAEncerra() throws Exception {
        assertEquals(401, get(base + "/auth/me", null).statusCode());
        String cookie = SessaoDeTeste.entrar(http, base);
        HttpResponse<String> me = get(base + "/auth/me", cookie);
        assertEquals(200, me.statusCode());
        assertTrue(me.body().contains("\"login\":\"admin\""), me.body());
        assertTrue(me.body().contains("\"papel\":\"ADMIN\""), me.body());
        assertFalse(me.body().contains("\"expiraEm\":null"), "/auth/me informa a validade: " + me.body());

        HttpResponse<String> sair = http.send(HttpRequest.newBuilder(URI.create(base + "/auth/logout"))
                .header("Cookie", cookie).POST(BodyPublishers.noBody()).build(), BodyHandlers.ofString());
        assertEquals(200, sair.statusCode());
        assertTrue(sair.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));
        assertEquals(401, get(base + "/auth/me", cookie).statusCode());
        assertEquals(401, get(base + "/envelopes", cookie).statusCode());
    }

    @Test
    void loginDeOutraOrigemERecusado() throws Exception {
        assertEquals(403, login(SessaoDeTeste.USUARIO, SessaoDeTeste.SENHA, "https://site-malicioso.example")
                .statusCode());
    }

    @Test
    void escritaComSessaoMasDeOutraOrigemERecusada() throws Exception {
        String cookie = SessaoDeTeste.entrar(http, base);
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/envelopes"))
                .header("Cookie", cookie)
                .header("Sec-Fetch-Site", "cross-site")
                .POST(BodyPublishers.noBody()).build(), BodyHandlers.ofString());
        assertEquals(401, r.statusCode());
    }

    @Test
    void muitasTentativasDeLoginRetornam429() throws Exception {
        int ultimo = 0;
        for (int i = 0; i < 11; i++) {
            ultimo = login("admin", "errada", null).statusCode();
        }
        assertEquals(429, ultimo);
    }

    @Test
    void servidorPublicoNaoExpoeLoginNemEnvelopes() throws Exception {
        assertEquals(404, get(basePublica + "/envelopes", null).statusCode());
        assertEquals(404, get(basePublica + "/auth/me", null).statusCode());
        assertEquals(200, get(basePublica + "/verify", null).statusCode());
    }
}
