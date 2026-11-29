package sica.common;

import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;

/**
 * Cria sockets TCP protegidos por TLS para o SiCA.
 *
 * <p>Papeis:</p>
 * <ul>
 *   <li><b>Servidor:</b> apresenta seu certificado (keystore PKCS#12, por padrao
 *       {@code certs/https.p12}) para provar sua identidade.</li>
 *   <li><b>Cliente:</b> so confia em servidores cujo certificado foi emitido pela
 *       AC informada (a AC de teste do projeto) e confere se o nome do servidor
 *       bate com o certificado.</li>
 * </ul>
 *
 * <p><b>mTLS:</b> o servidor tambem <i>exige</i> um certificado do cliente, emitido
 * pela mesma AC. Sem ele, o handshake falha antes de qualquer comando do SiCA.</p>
 *
 * <p>Depois do handshake o protocolo do SiCA continua igual: o TLS fica por
 * baixo dos streams, cifrando e protegendo contra alteracao tudo o que passa.</p>
 *
 * <p>Variaveis de ambiente: {@code SICA_TLS_KEYSTORE_PATH} e
 * {@code SICA_TLS_KEYSTORE_PASSWORD} (servidor); {@code SICA_TLS_CA} (AC em que ambos
 * confiam; padrao {@code certs/ac-teste.crt}); {@code SICA_CLIENT_KEYSTORE_PATH}
 * (padrao {@code certs/cliente.p12}) e {@code SICA_CLIENT_KEYSTORE_PASSWORD}
 * (cliente).</p>
 */
public final class Tls {

    private static final String[] PROTOCOLOS = {"TLSv1.3", "TLSv1.2"};
    private static final String CA_PADRAO = "certs/ac-teste.crt";
    private static final String CLIENTE_PADRAO = "certs/cliente.p12";
    private static final String SERVIDOR_PADRAO = "certs/https.p12";

    private Tls() {
    }

    /**
     * Abre o socket de escuta TLS usando as variaveis de ambiente
     * {@code SICA_TLS_KEYSTORE_PATH} (padrao {@code certs/https.p12}) e
     * {@code SICA_TLS_KEYSTORE_PASSWORD}. Se ausentes, usa {@code HTTPS_KEYSTORE_*}.
     * Ficam separadas do HTTPS do gateway para que o TCP use TLS mesmo com o
     * painel em HTTP local.
     */
    public static ServerSocket criarServidor(int porta) throws IOException {
        String caminho = primeiro("SICA_TLS_KEYSTORE_PATH", "HTTPS_KEYSTORE_PATH");
        String senha = primeiro("SICA_TLS_KEYSTORE_PASSWORD", "HTTPS_KEYSTORE_PASSWORD");
        if (senha == null) {
            throw new IOException("TLS obrigatorio: defina SICA_TLS_KEYSTORE_PASSWORD "
                    + "(senha do certificado do servidor TCP; rode 'source .env').");
        }
        Path keystore = Paths.get(caminho == null ? SERVIDOR_PADRAO : caminho);
        return criarServidor(porta, keystore, senha, caAmbiente());
    }

    private static String primeiro(String... nomes) {
        for (String nome : nomes) {
            String valor = System.getenv(nome);
            if (valor != null && !valor.isBlank()) {
                return valor;
            }
        }
        return null;
    }

    /** Abre o socket de escuta TLS com o keystore informado, sem exigir certificado do cliente. */
    public static ServerSocket criarServidor(int porta, Path keystore, String senha)
            throws IOException {
        return criarServidor(porta, keystore, senha, null);
    }

    /**
     * Abre o socket de escuta TLS. Se {@code acClientes} for informada, exige (mTLS)
     * que o cliente apresente um certificado emitido por essa AC.
     */
    public static ServerSocket criarServidor(int porta, Path keystore, String senha,
                                             Path acClientes) throws IOException {
        try {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(keystore)) {
                ks.load(in, senha.toCharArray());
            }
            KeyManagerFactory kmf =
                    KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, senha.toCharArray());

            SSLContext contexto = SSLContext.getInstance("TLS");
            TrustManagerFactory tmf = acClientes == null ? null : confiarEm(acClientes);
            contexto.init(kmf.getKeyManagers(), tmf == null ? null : tmf.getTrustManagers(), null);

            SSLServerSocket servidor = (SSLServerSocket)
                    contexto.getServerSocketFactory().createServerSocket(porta);
            servidor.setEnabledProtocols(PROTOCOLOS);
            // Sem certificado de cliente valido, o handshake e recusado.
            servidor.setNeedClientAuth(acClientes != null);
            return servidor;
        } catch (GeneralSecurityException e) {
            throw new IOException("Falha ao configurar o TLS do servidor: " + e.getMessage(), e);
        }
    }

    /**
     * Conecta ao servidor por TLS, confiando na AC indicada em {@code SICA_TLS_CA} e
     * apresentando o certificado de cliente de {@code SICA_CLIENT_KEYSTORE_PATH} (mTLS).
     */
    public static Socket conectar(String host, int porta) throws IOException {
        String caminho = System.getenv("SICA_CLIENT_KEYSTORE_PATH");
        Path keystore = Paths.get(caminho == null || caminho.isBlank() ? CLIENTE_PADRAO : caminho);
        String senha = System.getenv("SICA_CLIENT_KEYSTORE_PASSWORD");
        if (senha == null || senha.isBlank()) {
            throw new IOException("mTLS obrigatorio: defina SICA_CLIENT_KEYSTORE_PASSWORD "
                    + "(senha do certificado de cliente; rode 'source .env').");
        }
        return conectar(host, porta, caAmbiente(), keystore, senha);
    }

    /** Conecta ao servidor por TLS, confiando apenas na AC informada, sem certificado de cliente. */
    public static Socket conectar(String host, int porta, Path certificadoAc)
            throws IOException {
        return conectar(host, porta, certificadoAc, null, null);
    }

    /**
     * Conecta ao servidor por TLS, confiando apenas na AC informada. Se
     * {@code keystoreCliente} nao for nulo, apresenta esse certificado ao servidor (mTLS).
     */
    public static Socket conectar(String host, int porta, Path certificadoAc,
                                  Path keystoreCliente, String senhaCliente)
            throws IOException {
        try {
            TrustManagerFactory tmf = confiarEm(certificadoAc);
            KeyManager[] identidade = null;
            if (keystoreCliente != null) {
                KeyStore ks = KeyStore.getInstance("PKCS12");
                try (InputStream in = Files.newInputStream(keystoreCliente)) {
                    ks.load(in, senhaCliente.toCharArray());
                }
                KeyManagerFactory kmf =
                        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                kmf.init(ks, senhaCliente.toCharArray());
                identidade = kmf.getKeyManagers();
            }

            SSLContext contexto = SSLContext.getInstance("TLS");
            contexto.init(identidade, tmf.getTrustManagers(), null);

            SSLSocket socket = (SSLSocket) contexto.getSocketFactory().createSocket(host, porta);
            SSLParameters parametros = socket.getSSLParameters();
            parametros.setProtocols(PROTOCOLOS);
            // Confere se o nome do servidor (host) consta no certificado.
            parametros.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(parametros);
            socket.startHandshake();
            return socket;
        } catch (GeneralSecurityException e) {
            throw new IOException("Falha ao configurar o TLS do cliente: " + e.getMessage(), e);
        }
    }

    private static Path caAmbiente() {
        String ca = System.getenv("SICA_TLS_CA");
        return Paths.get(ca == null || ca.isBlank() ? CA_PADRAO : ca);
    }

    /** TrustManager que confia somente na AC do arquivo informado. */
    private static TrustManagerFactory confiarEm(Path certificadoAc)
            throws IOException, GeneralSecurityException {
        KeyStore confiaveis = KeyStore.getInstance(KeyStore.getDefaultType());
        confiaveis.load(null, null);
        try (InputStream in = Files.newInputStream(certificadoAc)) {
            Certificate ac = CertificateFactory.getInstance("X.509").generateCertificate(in);
            confiaveis.setCertificateEntry("ac-sica", ac);
        }
        TrustManagerFactory tmf =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(confiaveis);
        return tmf;
    }
}
