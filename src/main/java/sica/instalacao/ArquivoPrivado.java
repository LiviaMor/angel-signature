package sica.instalacao;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

/** Deixa um arquivo legivel so pelo dono (permissao 600) onde o sistema permite. */
public final class ArquivoPrivado {

    private ArquivoPrivado() {
    }

    public static void restringir(Path arquivo) throws IOException {
        try {
            Files.setPosixFilePermissions(arquivo, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException e) {
            // Windows: a pasta do usuario ja e restrita ao proprio usuario.
        }
    }
}
