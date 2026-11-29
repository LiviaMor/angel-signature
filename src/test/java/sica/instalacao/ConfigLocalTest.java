package sica.instalacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigLocalTest {

    @TempDir
    Path pasta;

    @Test
    void interpretaFormatoDoEnv() {
        Map<String, String> v = ConfigLocal.interpretar(List.of(
                "# comentario", "", "A=1", "export B=\"dois\"", "C='tres'", "D=", "linha sem igual",
                "E = cinco ", "1X=invalida"));
        assertEquals(Map.of("A", "1", "B", "dois", "C", "tres", "E", "cinco"), v);
    }

    @Test
    void primeiraAberturaCriaConfigComSegredosAleatorios() throws Exception {
        assertTrue(ConfigLocal.garantir(pasta));
        assertFalse(ConfigLocal.garantir(pasta), "so cria na primeira vez");
        Map<String, String> v = ConfigLocal.ler(pasta);
        assertTrue(v.get("ADMIN_PASSWORD").length() >= 12);
        assertEquals(64, v.get("JWT_SECRET").length());
        assertNotEquals(v.get("SIGNING_CERT_PASSWORD"), v.get("SICA_CLIENT_KEYSTORE_PASSWORD"));
        assertEquals("console", v.get("EMAIL_PROVIDER"));

        Path outra = pasta.resolve("outra");
        ConfigLocal.garantir(outra);
        assertNotEquals(v.get("ADMIN_PASSWORD"), ConfigLocal.ler(outra).get("ADMIN_PASSWORD"));
    }

    @Test
    void caminhosRelativosValemAPartirDaPastaDeDados() throws Exception {
        Files.writeString(pasta.resolve(ConfigLocal.ARQUIVO),
                "SICA_DB_PATH=data/x.db\nSICA_SERVER_FILES_DIR=none\nSIGNING_CERT_PATH=/abs/s.p12\n");
        Map<String, String> v = ConfigLocal.ler(pasta);
        assertEquals(pasta.resolve("data/x.db").toString(), v.get("SICA_DB_PATH"));
        assertEquals("none", v.get("SICA_SERVER_FILES_DIR"));
        assertEquals(Path.of("/abs/s.p12").toString(), v.get("SIGNING_CERT_PATH"));
    }
}
