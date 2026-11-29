package sica.assinatura.repositorio;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

import sica.assinatura.modelo.Usuario;

/**
 * SQL dos usuarios internos, das sessoes revogadas e da trilha de autenticacao.
 * Nenhuma regra de negocio: quem decide e o {@code AutenticacaoServico}.
 */
public final class UsuarioRepositorio {

    private UsuarioRepositorio() {
    }

    /** Usuario com os dados de credencial, so para uso do servico de autenticacao. */
    public record Credencial(Usuario usuario, String senhaHash, int falhas, String bloqueadoAte) {
    }

    public static int contar(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM usuarios");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public static void inserir(Connection c, Usuario u, String senhaHash) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO usuarios (id, login, senha_hash, papel, ativo, criado_em)"
                        + " VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, u.id());
            ps.setString(2, u.login());
            ps.setString(3, senhaHash);
            ps.setString(4, u.papel());
            ps.setInt(5, u.ativo() ? 1 : 0);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    public static Credencial porLogin(Connection c, String login) throws SQLException {
        return buscar(c, "login = ?", login);
    }

    public static Usuario porId(Connection c, String id) throws SQLException {
        Credencial cr = buscar(c, "id = ?", id);
        return cr == null ? null : cr.usuario();
    }

    private static Credencial buscar(Connection c, String filtro, String valor) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, login, papel, ativo, senha_hash, falhas_login, bloqueado_ate"
                        + " FROM usuarios WHERE " + filtro)) {
            ps.setString(1, valor);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Usuario u = new Usuario(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4) == 1);
                return new Credencial(u, rs.getString(5), rs.getInt(6), rs.getString(7));
            }
        }
    }

    /** Soma uma falha de login de forma atomica e devolve o novo total. */
    public static int incrementarFalhas(Connection c, String id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE usuarios SET falhas_login = falhas_login + 1 WHERE id = ?"
                        + " RETURNING falhas_login")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Define o contador de falhas e o bloqueio (ex.: zera apos login correto). */
    public static void atualizarFalhas(Connection c, String id, int falhas, String bloqueadoAte)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE usuarios SET falhas_login = ?, bloqueado_ate = ? WHERE id = ?")) {
            ps.setInt(1, falhas);
            ps.setString(2, bloqueadoAte);
            ps.setString(3, id);
            ps.executeUpdate();
        }
    }

    public static void revogarSessao(Connection c, String jti, Instant expiraEm) throws SQLException {
        try (PreparedStatement limpar = c.prepareStatement(
                "DELETE FROM sessoes_revogadas WHERE expira_em < ?");
             PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO sessoes_revogadas (jti, expira_em) VALUES (?,?)")) {
            // Sessoes ja expiradas nao precisam mais constar: o exp do JWT as barra.
            limpar.setString(1, Instant.now().toString());
            limpar.executeUpdate();
            ps.setString(1, jti);
            ps.setString(2, expiraEm.toString());
            ps.executeUpdate();
        }
    }

    public static boolean sessaoRevogada(Connection c, String jti) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM sessoes_revogadas WHERE jti = ?")) {
            ps.setString(1, jti);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Registra um evento de autenticacao (tabela somente insercao). */
    public static void registrarEvento(Connection c, String tipo, String login, String usuarioId,
                                       String ip, String userAgent) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO auth_events (tipo, login, usuario_id, ip, user_agent, ocorrido_em)"
                        + " VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, tipo);
            ps.setString(2, login);
            ps.setString(3, usuarioId);
            ps.setString(4, ip);
            ps.setString(5, userAgent);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        }
    }
}
