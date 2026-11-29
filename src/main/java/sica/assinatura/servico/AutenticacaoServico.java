package sica.assinatura.servico;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import sica.assinatura.modelo.Usuario;
import sica.assinatura.repositorio.Banco;
import sica.assinatura.repositorio.UsuarioRepositorio;
import sica.assinatura.repositorio.UsuarioRepositorio.Credencial;
import sica.assinatura.seguranca.Senhas;
import sica.assinatura.seguranca.TokenSessao;

/**
 * Login dos usuarios internos (emissores) com sessao em JWT.
 *
 * <ul>
 *   <li><b>Senha:</b> conferida contra o hash PBKDF2 ({@link Senhas}). Login
 *       inexistente tambem calcula um hash, para nao revelar pelo tempo de
 *       resposta quais usuarios existem.</li>
 *   <li><b>Mensagem unica:</b> usuario inexistente, senha errada, conta inativa ou
 *       bloqueada recebem a mesma resposta; o motivo real vai so para a auditoria
 *       ({@code auth_events}).</li>
 *   <li><b>Bloqueio:</b> {@value #MAX_FALHAS} falhas seguidas bloqueiam a conta por
 *       {@link #TEMPO_BLOQUEIO}. O limite por IP fica na camada web.</li>
 *   <li><b>Sessao:</b> JWT curto ({@link TokenSessao}); o logout revoga o {@code jti}
 *       no banco ate o token expirar. A cada requisicao o usuario e relido, entao
 *       desativar a conta encerra as sessoes abertas.</li>
 * </ul>
 */
public final class AutenticacaoServico {

    static final int MAX_FALHAS = 5;
    static final Duration TEMPO_BLOQUEIO = Duration.ofMinutes(15);
    private static final Pattern LOGIN = Pattern.compile("^[A-Za-z0-9._-]{3,64}$");
    private static final String CREDENCIAIS_INVALIDAS = "Usuario ou senha invalidos.";

    private final Banco banco;
    private final TokenSessao tokens;
    private final Clock relogio;

    public AutenticacaoServico(Banco banco, TokenSessao tokens) {
        this(banco, tokens, Clock.systemUTC());
    }

    AutenticacaoServico(Banco banco, TokenSessao tokens, Clock relogio) {
        this.banco = banco;
        this.tokens = tokens;
        this.relogio = relogio;
    }

    /** Falha de login. A mensagem e sempre a mesma, qualquer que seja o motivo. */
    public static final class CredenciaisInvalidasException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        CredenciaisInvalidasException() {
            super(CREDENCIAIS_INVALIDAS);
        }
    }

    public Duration validadeSessao() {
        return tokens.validade();
    }

    /**
     * Cria o primeiro administrador se ainda nao houver nenhum usuario.
     *
     * @param senha senha inicial; se {@code null}, gera uma aleatoria
     * @return a senha gerada (para mostrar uma unica vez no log), ou {@code null}
     *         se ja havia usuarios ou se a senha foi informada
     */
    public String garantirAdminInicial(String login, String senha) throws SQLException {
        try (Connection c = banco.abrir()) {
            if (UsuarioRepositorio.contar(c) > 0) {
                return null;
            }
            String gerada = senha == null ? Senhas.gerarAleatoria() : null;
            criar(c, login, senha == null ? gerada : senha, Usuario.ADMIN);
            return gerada;
        }
    }

    /** Cadastra um usuario (login unico, senha com pelo menos 12 caracteres). */
    public Usuario criarUsuario(String login, String senha, String papel) throws SQLException {
        try (Connection c = banco.abrir()) {
            return criar(c, login, senha, papel);
        }
    }

    private Usuario criar(Connection c, String login, String senha, String papel)
            throws SQLException {
        if (login == null || !LOGIN.matcher(login).matches()) {
            throw new ValidacaoException("Login deve ter de 3 a 64 caracteres (letras, numeros, . _ -).");
        }
        if (senha == null || senha.length() < Senhas.TAMANHO_MINIMO) {
            throw new ValidacaoException("A senha deve ter pelo menos " + Senhas.TAMANHO_MINIMO
                    + " caracteres.");
        }
        if (!Usuario.ADMIN.equals(papel) && !Usuario.EMISSOR.equals(papel)) {
            throw new ValidacaoException("Papel invalido.");
        }
        if (UsuarioRepositorio.porLogin(c, login) != null) {
            throw new ConflitoException("Ja existe um usuario com esse login.");
        }
        Usuario u = new Usuario(UUID.randomUUID().toString(), login, papel, true);
        UsuarioRepositorio.inserir(c, u, Senhas.hash(senha));
        UsuarioRepositorio.registrarEvento(c, "user.created", login, u.id(), null, null);
        return u;
    }

    /**
     * Confere usuario e senha e emite a sessao.
     *
     * @throws CredenciaisInvalidasException em qualquer falha de credencial
     */
    public TokenSessao.Emitido entrar(String login, String senha, String ip, String userAgent)
            throws SQLException {
        String loginLimpo = login == null ? "" : login.trim();
        try (Connection c = banco.abrir()) {
            Credencial cr = loginLimpo.isEmpty() || loginLimpo.length() > 64
                    ? null : UsuarioRepositorio.porLogin(c, loginLimpo);
            String registrado = cr == null ? null : cr.usuario().login();
            if (cr == null) {
                Senhas.confere(senha == null ? "" : senha, Senhas.hashFicticio());
                UsuarioRepositorio.registrarEvento(c, "login.failed", limitar(loginLimpo), null, ip, userAgent);
                throw new CredenciaisInvalidasException();
            }
            Instant agora = relogio.instant();
            boolean senhaOk = Senhas.confere(senha == null ? "" : senha, cr.senhaHash());
            if (cr.bloqueadoAte() != null && agora.isBefore(Instant.parse(cr.bloqueadoAte()))) {
                UsuarioRepositorio.registrarEvento(c, "login.locked", registrado, cr.usuario().id(),
                        ip, userAgent);
                throw new CredenciaisInvalidasException();
            }
            if (!senhaOk || !cr.usuario().ativo()) {
                int falhas = UsuarioRepositorio.incrementarFalhas(c, cr.usuario().id());
                if (falhas >= MAX_FALHAS) {
                    UsuarioRepositorio.atualizarFalhas(c, cr.usuario().id(), 0,
                            agora.plus(TEMPO_BLOQUEIO).toString());
                    UsuarioRepositorio.registrarEvento(c, "user.locked", registrado,
                            cr.usuario().id(), ip, userAgent);
                }
                UsuarioRepositorio.registrarEvento(c, senhaOk ? "login.inactive" : "login.failed",
                        registrado, cr.usuario().id(), ip, userAgent);
                throw new CredenciaisInvalidasException();
            }
            UsuarioRepositorio.atualizarFalhas(c, cr.usuario().id(), 0, null);
            Usuario u = cr.usuario();
            TokenSessao.Emitido emitido = tokens.emitir(u.id(), u.login(), u.papel());
            UsuarioRepositorio.registrarEvento(c, "login.ok", u.login(), u.id(), ip, userAgent);
            return emitido;
        }
    }

    /**
     * Valida o token da requisicao. Devolve o usuario, ou {@code null} se o token
     * for invalido, expirado, revogado ou se a conta foi desativada.
     */
    public Usuario validar(String token) throws SQLException {
        Autenticado a = sessao(token);
        return a == null ? null : a.usuario();
    }

    /** Usuario e validade de uma sessao valida. */
    public record Autenticado(Usuario usuario, Instant expiraEm) {
    }

    /** Como {@link #validar}, mas devolve tambem quando a sessao expira. */
    public Autenticado sessao(String token) throws SQLException {
        TokenSessao.Sessao s = tokens.validar(token);
        if (s == null) {
            return null;
        }
        try (Connection c = banco.abrir()) {
            if (UsuarioRepositorio.sessaoRevogada(c, s.jti())) {
                return null;
            }
            Usuario u = UsuarioRepositorio.porId(c, s.usuarioId());
            return u == null || !u.ativo() ? null : new Autenticado(u, s.expiraEm());
        }
    }

    /** Encerra a sessao: o token deixa de valer mesmo antes de expirar. */
    public void sair(String token, String ip, String userAgent) throws SQLException {
        TokenSessao.Sessao s = tokens.validar(token);
        if (s == null) {
            return;
        }
        try (Connection c = banco.abrir()) {
            UsuarioRepositorio.revogarSessao(c, s.jti(), s.expiraEm());
            UsuarioRepositorio.registrarEvento(c, "logout", s.login(), s.usuarioId(), ip, userAgent);
        }
    }

    private static String limitar(String texto) {
        return texto.length() > 64 ? texto.substring(0, 64) : texto;
    }
}
