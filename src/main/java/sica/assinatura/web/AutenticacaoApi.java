package sica.assinatura.web;

import java.io.IOException;
import java.net.URI;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import sica.assinatura.modelo.Usuario;
import sica.assinatura.seguranca.TokenSessao;
import sica.assinatura.servico.AutenticacaoServico;
import sica.assinatura.servico.AutenticacaoServico.CredenciaisInvalidasException;
import sica.assinatura.util.Json;

/**
 * Login do emissor e protecao das rotas internas.
 *
 * <h2>Rotas</h2>
 * <ul>
 *   <li>{@code POST /auth/login} &rarr; formulario {@code login} e {@code senha};
 *       devolve o usuario e grava o JWT no cookie {@value #COOKIE}.</li>
 *   <li>{@code POST /auth/logout} &rarr; revoga a sessao e apaga o cookie.</li>
 *   <li>{@code GET /auth/me} &rarr; usuario da sessao atual (401 sem sessao).</li>
 * </ul>
 *
 * <h2>Cookie</h2>
 * <p>{@code HttpOnly} (o JavaScript nao le o token, entao um XSS nao o rouba),
 * {@code SameSite=Strict} (outro site nao consegue usa-lo), {@code Path=/},
 * {@code Max-Age} igual a validade do JWT e {@code Secure} quando o gateway roda em
 * HTTPS. Em requisicoes que alteram dados, a origem tambem e conferida
 * ({@link #origemPermitida}).</p>
 */
public final class AutenticacaoApi {

    /** Nome do cookie da sessao. */
    public static final String COOKIE = "angel_sessao";
    private static final long LIMITE_FORMULARIO = 4L * 1024;

    private final AutenticacaoServico servico;
    private final boolean cookieSeguro;
    private final LimitadorTaxa limiteLogin;

    AutenticacaoApi(AutenticacaoServico servico, boolean cookieSeguro, LimitadorTaxa limiteLogin) {
        this.servico = servico;
        this.cookieSeguro = cookieSeguro;
        this.limiteLogin = limiteLogin;
    }

    public void registrar(HttpServer server) {
        server.createContext("/auth/", this::tratar);
    }

    /**
     * Usuario autenticado da requisicao, ou {@code null}. Para metodos que
     * alteram dados, exige tambem origem permitida.
     */
    public Usuario autenticar(HttpExchange ex) {
        String metodo = ex.getRequestMethod();
        boolean leitura = "GET".equals(metodo) || "HEAD".equals(metodo);
        if (!leitura && !origemPermitida(ex)) {
            return null;
        }
        try {
            return servico.validar(lerCookie(ex));
        } catch (SQLException e) {
            System.err.println("[Auth] Erro ao validar sessao: " + e.getMessage());
            return null;
        }
    }

    private void tratar(HttpExchange ex) throws IOException {
        try {
            switch (ex.getRequestURI().getPath()) {
                case "/auth/login" -> entrar(ex);
                case "/auth/logout" -> sair(ex);
                case "/auth/me" -> eu(ex);
                default -> Http.erro(ex, 404, "Rota nao encontrada.");
            }
        } catch (Http.MetodoNaoPermitidoException e) {
            Http.erro(ex, 405, "Metodo nao permitido.");
        } catch (Http.CorpoGrandeException e) {
            Http.erro(ex, 413, "Requisicao maior que o limite permitido.");
        } catch (Exception e) {
            System.err.println("[Auth] Erro interno: " + e);
            Http.erro(ex, 500, "Erro interno.");
        } finally {
            ex.close();
        }
    }

    private void entrar(HttpExchange ex) throws IOException, SQLException {
        Http.exigirMetodo(ex, "POST");
        if (!origemPermitida(ex)) {
            Http.erro(ex, 403, "Origem nao permitida.");
            return;
        }
        String ip = Http.ipOrigem(ex);
        if (!limiteLogin.permitir(ip)) {
            ex.getResponseHeaders().set("Retry-After", String.valueOf(limiteLogin.segundosParaLiberar(ip)));
            Http.erro(ex, 429, "Muitas tentativas. Aguarde e tente novamente.");
            return;
        }
        Map<String, String> f = Http.lerFormulario(ex, LIMITE_FORMULARIO, null);
        try {
            TokenSessao.Emitido e = servico.entrar(f.get("login"), f.get("senha"), ip, Http.userAgent(ex));
            ex.getResponseHeaders().add("Set-Cookie",
                    cookie(e.token(), servico.validadeSessao().toSeconds()));
            Http.json(ex, 200, usuarioJson(e.sessao().login(), e.sessao().papel(),
                    e.sessao().expiraEm().toString()));
        } catch (CredenciaisInvalidasException e) {
            Http.erro(ex, 401, e.getMessage());
        }
    }

    private void sair(HttpExchange ex) throws IOException, SQLException {
        Http.exigirMetodo(ex, "POST");
        if (!origemPermitida(ex)) {
            Http.erro(ex, 403, "Origem nao permitida.");
            return;
        }
        servico.sair(lerCookie(ex), Http.ipOrigem(ex), Http.userAgent(ex));
        ex.getResponseHeaders().add("Set-Cookie", cookie("", 0));
        Http.json(ex, 200, Json.objeto("ok", "true"));
    }

    private void eu(HttpExchange ex) throws IOException, SQLException {
        Http.exigirMetodo(ex, "GET");
        AutenticacaoServico.Autenticado a = servico.sessao(lerCookie(ex));
        if (a == null) {
            Http.erro(ex, 401, "Sessao ausente ou expirada.");
            return;
        }
        Http.json(ex, 200, usuarioJson(a.usuario().login(), a.usuario().papel(),
                a.expiraEm().toString()));
    }

    private static String usuarioJson(String login, String papel, String expiraEm) {
        return Json.objeto("login", Json.texto(login), "papel", Json.texto(papel),
                "expiraEm", Json.texto(expiraEm));
    }

    private String cookie(String valor, long maxAge) {
        return COOKIE + "=" + valor + "; Path=/; Max-Age=" + maxAge
                + "; HttpOnly; SameSite=Strict" + (cookieSeguro ? "; Secure" : "");
    }

    /** Le o valor do cookie de sessao, ou {@code null}. */
    static String lerCookie(HttpExchange ex) {
        for (String linha : ex.getRequestHeaders().getOrDefault("Cookie", java.util.List.of())) {
            for (String par : linha.split(";")) {
                String p = par.trim();
                if (p.startsWith(COOKIE + "=")) {
                    return p.substring(COOKIE.length() + 1);
                }
            }
        }
        return null;
    }

    /**
     * Defesa contra CSRF alem do {@code SameSite=Strict}: se o navegador informar
     * {@code Origin} ou {@code Sec-Fetch-Site}, a requisicao precisa vir do proprio
     * painel. Clientes sem navegador (curl, testes) nao enviam esses cabecalhos.
     */
    static boolean origemPermitida(HttpExchange ex) {
        String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
        if (site != null && !site.equals("same-origin") && !site.equals("none")) {
            return false;
        }
        String origem = ex.getRequestHeaders().getFirst("Origin");
        if (origem == null) {
            return true;
        }
        String host = ex.getRequestHeaders().getFirst("Host");
        try {
            URI u = URI.create(origem);
            String hostOrigem = u.getHost() + (u.getPort() == -1 ? "" : ":" + u.getPort());
            return host != null && hostOrigem.toLowerCase(Locale.ROOT).equals(host.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
