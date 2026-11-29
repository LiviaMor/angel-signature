package sica.assinatura.seguranca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class TokenSessaoTest {

    static final String SEGREDO = "segredo-de-teste-com-pelo-menos-32-bytes!";
    static final Instant AGORA = Instant.parse("2026-11-29T12:00:00Z");

    private static TokenSessao em(Instant instante, String segredo) {
        return new TokenSessao(segredo, Duration.ofMinutes(30), Clock.fixed(instante, ZoneOffset.UTC));
    }

    @Test
    void tokenEmitidoEValidoDentroDaValidade() {
        TokenSessao.Emitido e = em(AGORA, SEGREDO).emitir("u1", "admin", "ADMIN");
        TokenSessao.Sessao s = em(AGORA.plusSeconds(60), SEGREDO).validar(e.token());
        assertNotNull(s);
        assertEquals("u1", s.usuarioId());
        assertEquals("admin", s.login());
        assertEquals("ADMIN", s.papel());
        assertEquals(e.sessao().jti(), s.jti());
    }

    @Test
    void tokenExpiradoERecusado() {
        String t = em(AGORA, SEGREDO).emitir("u1", "admin", "ADMIN").token();
        assertNull(em(AGORA.plus(Duration.ofMinutes(30)), SEGREDO).validar(t));
    }

    @Test
    void tokenAssinadoComOutroSegredoERecusado() {
        String t = em(AGORA, "outro-segredo-tambem-com-mais-de-32-bytes").emitir("u1", "a", "ADMIN").token();
        assertNull(em(AGORA, SEGREDO).validar(t));
    }

    @Test
    void conteudoAlteradoERecusado() {
        String t = em(AGORA, SEGREDO).emitir("u1", "admin", "EMISSOR").token();
        String[] p = t.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(p[1]), StandardCharsets.UTF_8)
                .replace("EMISSOR", "ADMIN");
        String adulterado = p[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + p[2];
        assertNull(em(AGORA, SEGREDO).validar(adulterado));
    }

    @Test
    void algoritmoNoneERecusado() {
        String t = em(AGORA, SEGREDO).emitir("u1", "admin", "ADMIN").token();
        String payload = t.split("\\.")[1];
        String cabecalhoNone = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        assertNull(em(AGORA, SEGREDO).validar(cabecalhoNone + "." + payload + "."));
    }

    @Test
    void lixoOuVazioERecusado() {
        TokenSessao t = em(AGORA, SEGREDO);
        assertNull(t.validar(null));
        assertNull(t.validar(""));
        assertNull(t.validar("nao.e.jwt"));
        assertNull(t.validar("x".repeat(5000)));
    }

    @Test
    void segredoCurtoNaoEAceito() {
        assertThrows(IllegalArgumentException.class, () -> em(AGORA, "curto"));
        assertThrows(IllegalArgumentException.class, () -> em(AGORA, null));
    }
}
