package sica.instalacao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import sica.assinatura.pdf.CertificadoAssinatura;
import sica.common.Tls;

/** Os certificados gerados em Java funcionam no TLS/mTLS do SiCA e no selo dos PDFs. */
class CertificadosLocaisTest {

    static final CertificadosLocais.Senhas SENHAS =
            new CertificadosLocais.Senhas("senha-selo", "senha-tls", "senha-cliente");

    @TempDir
    Path pasta;

    @Test
    void geraUmaVezEReaproveita() throws Exception {
        assertTrue(CertificadosLocais.garantir(pasta, SENHAS));
        assertTrue(CertificadosLocais.completos(pasta));
        assertFalse(CertificadosLocais.garantir(pasta, SENHAS));
        assertFalse(Files.exists(pasta.resolve("ac-teste.key")), "a chave da AC nao e gravada");
    }

    @Test
    void certificadoDoSeloCarregaComoEmProducao() throws Exception {
        CertificadosLocais.garantir(pasta, SENHAS);
        CertificadoAssinatura c = CertificadoAssinatura.carregar(pasta.resolve("servico.p12"), "senha-selo");
        assertNotNull(c.certificado());
    }

    @Test
    void servidorEClienteConversamPorMtls() throws Exception {
        CertificadosLocais.garantir(pasta, SENHAS);
        Path ac = pasta.resolve("ac-teste.crt");
        try (ServerSocket servidor = Tls.criarServidor(0, pasta.resolve("https.p12"), "senha-tls", ac)) {
            Thread eco = new Thread(() -> {
                try (Socket s = servidor.accept();
                     DataInputStream in = new DataInputStream(s.getInputStream());
                     DataOutputStream out = new DataOutputStream(s.getOutputStream())) {
                    out.writeUTF("eco:" + in.readUTF());
                } catch (IOException ignorado) {
                    // teste falha pelo lado do cliente
                }
            });
            eco.setDaemon(true);
            eco.start();
            try (Socket s = Tls.conectar("localhost", servidor.getLocalPort(), ac,
                    pasta.resolve("cliente.p12"), "senha-cliente")) {
                DataOutputStream out = new DataOutputStream(s.getOutputStream());
                out.writeUTF("oi");
                out.flush();
                assertEquals("eco:oi", new DataInputStream(s.getInputStream()).readUTF());
            }
        }
    }
}
