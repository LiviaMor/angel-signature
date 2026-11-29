package sica.assinatura.servico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import sica.assinatura.modelo.Usuario;
import sica.assinatura.repositorio.Banco;
import sica.assinatura.seguranca.TokenSessao;
import sica.assinatura.servico.AutenticacaoServico.CredenciaisInvalidasException;

class AutenticacaoServicoTest {

    static final String SENHA = "senha-correta-123";

    @TempDir
    Path pasta;

    Banco banco;
    AutenticacaoServico auth;

    @BeforeEach
    void preparar() throws Exception {
        banco = new Banco(pasta.resolve("auth.db"));
        banco.inicializar();
        auth = new AutenticacaoServico(banco,
                new TokenSessao("segredo-de-teste-com-pelo-menos-32-bytes!", Duration.ofMinutes(30)));
        auth.garantirAdminInicial("admin", SENHA);
    }

    @Test
    void loginCorretoEmiteSessaoValida() throws Exception {
        TokenSessao.Emitido e = auth.entrar("admin", SENHA, "10.0.0.1", "JUnit");
        Usuario u = auth.validar(e.token());
        assertNotNull(u);
        assertEquals("admin", u.login());
        assertEquals(Usuario.ADMIN, u.papel());
        assertEquals(1, contar("SELECT COUNT(*) FROM auth_events WHERE tipo = 'login.ok'"));
    }

    @Test
    void senhaErradaEUsuarioInexistenteTemAMesmaMensagem() {
        CredenciaisInvalidasException a = assertThrows(CredenciaisInvalidasException.class,
                () -> auth.entrar("admin", "errada", null, null));
        CredenciaisInvalidasException b = assertThrows(CredenciaisInvalidasException.class,
                () -> auth.entrar("ninguem", SENHA, null, null));
        assertEquals(a.getMessage(), b.getMessage());
    }

    @Test
    void cincoFalhasBloqueiamAteComASenhaCorreta() throws Exception {
        for (int i = 0; i < AutenticacaoServico.MAX_FALHAS; i++) {
            assertThrows(CredenciaisInvalidasException.class,
                    () -> auth.entrar("admin", "errada", null, null));
        }
        assertThrows(CredenciaisInvalidasException.class, () -> auth.entrar("admin", SENHA, null, null));
        assertEquals(1, contar("SELECT COUNT(*) FROM auth_events WHERE tipo = 'user.locked'"));
        assertEquals(1, contar("SELECT COUNT(*) FROM auth_events WHERE tipo = 'login.locked'"));
    }

    @Test
    void loginCorretoZeraAsFalhas() throws Exception {
        for (int i = 0; i < AutenticacaoServico.MAX_FALHAS - 1; i++) {
            assertThrows(CredenciaisInvalidasException.class,
                    () -> auth.entrar("admin", "errada", null, null));
        }
        auth.entrar("admin", SENHA, null, null);
        assertThrows(CredenciaisInvalidasException.class, () -> auth.entrar("admin", "errada", null, null));
        assertNotNull(auth.entrar("admin", SENHA, null, null));
    }

    @Test
    void logoutRevogaOToken() throws Exception {
        String token = auth.entrar("admin", SENHA, null, null).token();
        auth.sair(token, null, null);
        assertNull(auth.validar(token));
    }

    @Test
    void contaDesativadaPerdeASessao() throws Exception {
        String token = auth.entrar("admin", SENHA, null, null).token();
        executar("UPDATE usuarios SET ativo = 0");
        assertNull(auth.validar(token));
        assertThrows(CredenciaisInvalidasException.class, () -> auth.entrar("admin", SENHA, null, null));
    }

    @Test
    void adminInicialSoECriadoUmaVez() throws Exception {
        assertNull(auth.garantirAdminInicial("outro", "outra-senha-123"));
        assertEquals(1, contar("SELECT COUNT(*) FROM usuarios"));
    }

    @Test
    void semSenhaInicialGeraUmaAleatoria() throws Exception {
        Banco outro = new Banco(pasta.resolve("outro.db"));
        outro.inicializar();
        AutenticacaoServico a = new AutenticacaoServico(outro,
                new TokenSessao("segredo-de-teste-com-pelo-menos-32-bytes!", Duration.ofMinutes(5)));
        String gerada = a.garantirAdminInicial("admin", null);
        assertNotNull(gerada);
        assertNotNull(a.entrar("admin", gerada, null, null));
    }

    @Test
    void senhaCurtaOuLoginInvalidoNaoSaoAceitos() {
        assertThrows(ValidacaoException.class, () -> auth.criarUsuario("maria", "curta", Usuario.EMISSOR));
        assertThrows(ValidacaoException.class, () -> auth.criarUsuario("a b", "senha-longa-123", Usuario.EMISSOR));
        assertThrows(ConflitoException.class, () -> auth.criarUsuario("ADMIN", "senha-longa-123", Usuario.EMISSOR));
    }

    @Test
    void senhaNaoFicaEmClaroNoBanco() throws Exception {
        assertEquals(0, contar("SELECT COUNT(*) FROM usuarios WHERE senha_hash LIKE '%" + SENHA + "%'"));
    }

    @Test
    void trilhaDeAutenticacaoESomenteInsercao() {
        assertThrows(SQLException.class, () -> executar("DELETE FROM auth_events"));
    }

    private int contar(String sql) throws SQLException {
        try (Connection c = banco.abrir(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private void executar(String sql) throws SQLException {
        try (Connection c = banco.abrir(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }
}
