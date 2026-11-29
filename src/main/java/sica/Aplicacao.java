package sica;

import java.awt.Desktop;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import sica.common.Ambiente;
import sica.instalacao.CertificadosLocais;
import sica.instalacao.ConfigLocal;
import sica.server.Servidor;
import sica.web.GatewayWeb;

/**
 * Ponto de entrada do programa instalado (executavel gerado pelo {@code jpackage}).
 *
 * <p>Faz sozinho, num unico processo, o que o {@code scripts/iniciar.sh} faz no
 * terminal:</p>
 * <ol>
 *   <li>cria a pasta de dados ({@code ~/AngelSignature}) e o {@code config.env} com
 *       senhas aleatorias, na primeira abertura;</li>
 *   <li>gera os certificados de teste em Java (sem OpenSSL);</li>
 *   <li>sobe o servidor de arquivos SiCA (TCP com TLS e mTLS) e o gateway web
 *       (painel interno e paginas publicas);</li>
 *   <li>grava o log em {@code logs/angel-signature.log} e abre o painel no navegador.</li>
 * </ol>
 *
 * <p>Fechar o programa (ou a janela do terminal, no Windows) encerra tudo.</p>
 */
public final class Aplicacao {

    private Aplicacao() {
    }

    public static void main(String[] args) throws Exception {
        Path pasta = ConfigLocal.pastaDados();
        Files.createDirectories(pasta.resolve("logs"));
        duplicarSaidaNoLog(pasta.resolve("logs").resolve("angel-signature.log"));

        boolean primeiraVez = ConfigLocal.garantir(pasta);
        Map<String, String> config = ConfigLocal.ler(pasta);
        Ambiente.definir(config);

        Path certs = Path.of(Ambiente.get("SICA_TLS_CA")).getParent();
        if (CertificadosLocais.garantir(certs, new CertificadosLocais.Senhas(
                Ambiente.get("SIGNING_CERT_PASSWORD"), Ambiente.get("SICA_TLS_KEYSTORE_PASSWORD"),
                Ambiente.get("SICA_CLIENT_KEYSTORE_PASSWORD")))) {
            System.out.println("[Angel] Certificados de teste gerados em " + certs);
        }

        int portaTcp = porta("SICA_PORTA", 5050);
        int portaPublica = porta("HTTP_PORTA", 8080);
        int portaPainel = porta("PAINEL_PORTA", portaPublica + 1);

        Path arquivos = Path.of(Ambiente.get("SICA_SERVER_FILES_DIR") == null
                ? pasta.resolve("server-files").toString() : Ambiente.get("SICA_SERVER_FILES_DIR"));
        Thread tcp = new Thread(() -> {
            try {
                new Servidor(portaTcp, arquivos).iniciar();
            } catch (IOException e) {
                System.err.println("[Angel] Servidor de arquivos parou: " + e.getMessage()
                        + " (a porta " + portaTcp + " esta em uso? Ajuste SICA_PORTA no config.env.)");
                System.exit(1);
            }
        }, "sica-servidor");
        tcp.start();
        esperarPorta(portaTcp);

        new GatewayWeb(portaPublica, "localhost", portaTcp).iniciar(portaPainel);

        String esquema = Ambiente.get("HTTPS_KEYSTORE_PATH") == null ? "http" : "https";
        String painel = esquema + "://localhost:" + portaPainel;
        System.out.println();
        System.out.println("==============================================================");
        System.out.println(" Angel Signature no ar");
        System.out.println("  Painel (empresa):   " + painel);
        System.out.println("  Assinatura/verify:  " + Ambiente.get("BASE_URL"));
        System.out.println("  Usuario: " + Ambiente.get("ADMIN_USER")
                + (primeiraVez ? " | senha: ADMIN_PASSWORD em " + pasta.resolve(ConfigLocal.ARQUIVO) : ""));
        System.out.println("  Dados e log:        " + pasta);
        System.out.println("==============================================================");
        abrirNavegador(painel);
    }

    private static int porta(String nome, int padrao) {
        String v = Ambiente.get(nome);
        return v == null ? padrao : Integer.parseInt(v.trim());
    }

    /** Espera o servidor TCP aceitar conexoes (ate 15 s) antes de subir o gateway. */
    private static void esperarPorta(int porta) throws InterruptedException {
        for (int i = 0; i < 60; i++) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", porta), 250);
                return;
            } catch (IOException ainda) {
                Thread.sleep(250);
            }
        }
        System.err.println("[Angel] O servidor de arquivos nao respondeu na porta " + porta + ".");
    }

    private static void abrirNavegador(String url) {
        if ("nao".equalsIgnoreCase(Ambiente.get("ABRIR_NAVEGADOR"))) {
            return;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception e) {
            System.out.println("[Angel] Abra no navegador: " + url);
        }
    }

    /**
     * Escreve a saida no terminal e no arquivo de log. No Mac e no Linux o programa
     * aberto pelo icone nao tem terminal: o log e onde ficam os avisos (e, com
     * {@code EMAIL_PROVIDER=console}, os links de assinatura).
     */
    private static void duplicarSaidaNoLog(Path log) throws IOException {
        OutputStream arquivo = new FileOutputStream(log.toFile(), true);
        // O log pode conter links de assinatura (modo console): so o dono le.
        sica.instalacao.ArquivoPrivado.restringir(log);
        System.setOut(new PrintStream(new Duplo(System.out, arquivo), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new Duplo(System.err, arquivo), true, StandardCharsets.UTF_8));
    }

    private static final class Duplo extends OutputStream {
        private final OutputStream a;
        private final OutputStream b;

        Duplo(OutputStream a, OutputStream b) {
            this.a = a;
            this.b = b;
        }

        @Override
        public synchronized void write(int c) throws IOException {
            a.write(c);
            b.write(c);
        }

        @Override
        public synchronized void write(byte[] buf, int off, int len) throws IOException {
            a.write(buf, off, len);
            b.write(buf, off, len);
        }

        @Override
        public synchronized void flush() throws IOException {
            a.flush();
            b.flush();
        }
    }
}
