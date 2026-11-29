package sica.assinatura.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfiguracaoTest {

    @Test
    void usaPadroesQuandoAmbienteVazio() {
        Configuracao c = new Configuracao(Map.of());

        assertEquals(Path.of("data/assinatura.db"), c.caminhoBanco());
        assertEquals(Path.of("storage"), c.diretorioStorage());
        assertEquals("https://freetsa.org/tsr", c.urlTsa());
        assertEquals(20L * 1024 * 1024, c.maxPdfBytes());
        assertEquals(7, c.tokenValidadeDias());
        assertEquals("admin", c.adminUsuario());
        assertNull(c.adminSenhaInicial());
        assertNull(c.jwtSecret());
        assertEquals(30, c.sessaoMinutos());
        assertNull(c.caminhoCertificado());
        assertNull(c.senhaCertificado());
        assertEquals("http://localhost:8080", c.baseUrl());
        assertEquals("console", c.emailProvider());
        assertNull(c.resendApiKey());
        assertEquals("Angel Signature <onboarding@resend.dev>", c.emailFrom());
    }

    @Test
    void normalizaEValidaBaseUrlEProvedor() {
        Configuracao c = new Configuracao(Map.of(
                "BASE_URL", "https://app.exemplo.com//", "EMAIL_PROVIDER", "Resend"));
        assertEquals("https://app.exemplo.com", c.baseUrl());
        assertEquals("resend", c.emailProvider());

        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("BASE_URL", "javascript:alert(1)")));
        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("EMAIL_PROVIDER", "sendmail")));
    }

    @Test
    void aceitaProvedorSmtpComHostEPorta() {
        Configuracao padrao = new Configuracao(Map.of("EMAIL_PROVIDER", "SMTP"));
        assertEquals("smtp", padrao.emailProvider());
        assertEquals("localhost", padrao.smtpHost());
        assertEquals(1025, padrao.smtpPorta());

        Configuracao c = new Configuracao(Map.of(
                "EMAIL_PROVIDER", "smtp", "SMTP_HOST", "mailpit", "SMTP_PORT", "2525"));
        assertEquals("mailpit", c.smtpHost());
        assertEquals(2525, c.smtpPorta());

        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("SMTP_PORT", "70000")));
    }

    @Test
    void leValoresDoAmbiente() {
        Configuracao c = new Configuracao(Map.of(
                "SICA_DB_PATH", "/tmp/x.db",
                "ADMIN_USER", "livia",
                "SESSAO_MINUTOS", "15",
                "SIGNING_CERT_PATH", "/tmp/s.p12",
                "SIGNING_CERT_PASSWORD", "senha",
                "MAX_PDF_BYTES", "1000",
                "TOKEN_VALIDADE_DIAS", "3"));

        assertEquals(Path.of("/tmp/x.db"), c.caminhoBanco());
        assertEquals("livia", c.adminUsuario());
        assertEquals(15, c.sessaoMinutos());
        assertEquals("/tmp/s.p12", c.caminhoCertificado());
        assertEquals("senha", c.senhaCertificado());
        assertEquals(1000L, c.maxPdfBytes());
        assertEquals(3, c.tokenValidadeDias());
    }

    @Test
    void valorEmBrancoContaComoAusente() {
        Configuracao c = new Configuracao(Map.of("JWT_SECRET", "   ", "TSA_URL", ""));

        assertNull(c.jwtSecret());
        assertEquals("https://freetsa.org/tsr", c.urlTsa());
    }

    @Test
    void rejeitaSessaoLongaDemais() {
        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("SESSAO_MINUTOS", "721")));
    }

    @Test
    void rejeitaNumeroInvalidoOuNaoPositivo() {
        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("MAX_PDF_BYTES", "abc")));
        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("MAX_PDF_BYTES", "0")));
        assertThrows(IllegalArgumentException.class,
                () -> new Configuracao(Map.of("TOKEN_VALIDADE_DIAS", "-1")));
    }
}
