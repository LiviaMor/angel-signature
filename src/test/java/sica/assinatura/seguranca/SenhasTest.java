package sica.assinatura.seguranca;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SenhasTest {

    @Test
    void confereSenhaCorretaERecusaErrada() {
        String h = Senhas.hash("senha-forte-123");
        assertTrue(Senhas.confere("senha-forte-123", h));
        assertFalse(Senhas.confere("senha-forte-124", h));
        assertFalse(Senhas.confere("", h));
        assertFalse(Senhas.confere(null, h));
    }

    @Test
    void mesmaSenhaGeraHashesDiferentesPorCausaDoSal() {
        assertNotEquals(Senhas.hash("igual-igual-igual"), Senhas.hash("igual-igual-igual"));
    }

    @Test
    void hashNaoContemASenhaETemFormatoEsperado() {
        String h = Senhas.hash("minha-senha-secreta");
        assertFalse(h.contains("minha-senha-secreta"));
        assertTrue(h.startsWith("pbkdf2-sha256$" + Senhas.ITERACOES + "$"), h);
    }

    @Test
    void formatoDesconhecidoNaoConfere() {
        assertFalse(Senhas.confere("x", "texto-qualquer"));
        assertFalse(Senhas.confere("x", "pbkdf2-sha256$abc$$"));
        assertFalse(Senhas.confere("x", null));
    }
}
