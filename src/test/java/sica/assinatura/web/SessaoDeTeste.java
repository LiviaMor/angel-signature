package sica.assinatura.web;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

/** Credenciais de teste e login para obter o cookie de sessao do emissor. */
final class SessaoDeTeste {

    static final String USUARIO = "admin";
    static final String SENHA = "senha-de-teste-123";
    static final String SEGREDO = "segredo-jwt-de-teste-com-mais-de-32-bytes";

    private SessaoDeTeste() {
    }

    /** Faz login e devolve o valor para o cabecalho {@code Cookie}. */
    static String entrar(HttpClient http, String base) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/auth/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("login=" + USUARIO + "&senha=" + SENHA)).build(),
                BodyHandlers.ofString());
        if (r.statusCode() != 200) {
            throw new IllegalStateException("Login de teste falhou: " + r.statusCode() + " " + r.body());
        }
        String setCookie = r.headers().firstValue("Set-Cookie").orElseThrow();
        return setCookie.substring(0, setCookie.indexOf(';'));
    }
}
