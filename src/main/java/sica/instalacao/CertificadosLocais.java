package sica.instalacao;

import java.io.IOException;
import java.io.OutputStream;
import java.io.StringWriter;
import java.math.BigInteger;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/**
 * Gera, em Java, os certificados de TESTE que o programa instalado precisa, sem
 * depender do OpenSSL nem do bash (que nao existem no Windows). Faz o mesmo que
 * os scripts {@code gerar-certificado-*.sh}:
 *
 * <ul>
 *   <li>{@code ac-teste.crt}: AC raiz de teste (publica), que emite os demais;</li>
 *   <li>{@code servico.p12}: certificado do selo PAdES dos PDFs;</li>
 *   <li>{@code https.p12}: TLS do servidor TCP (e do HTTPS, se ligado), para
 *       {@code localhost}, {@code 127.0.0.1}, {@code ::1} e o nome da maquina;</li>
 *   <li>{@code cliente.p12}: certificado de cliente do gateway (mTLS).</li>
 * </ul>
 *
 * <p>A chave privada da AC <b>nao</b> e gravada: ela so existe durante a geracao.
 * Para trocar os certificados, apague a pasta {@code certs} e abra o programa de novo
 * (todos sao gerados juntos, pela mesma AC nova).</p>
 */
public final class CertificadosLocais {

    private static final SecureRandom ALEATORIO = new SecureRandom();
    private static final String ORG = "O=Angel Signature (TESTE), C=BR";
    /** Uso de chave do Adobe para assinatura de documentos. */
    private static final ASN1ObjectIdentifier ADOBE_ASSINATURA_PDF =
            new ASN1ObjectIdentifier("1.2.840.113583.1.1.5");

    private CertificadosLocais() {
    }

    /** Senhas dos tres arquivos .p12. */
    public record Senhas(String servico, String servidorTls, String cliente) {
    }

    /** Indica se todos os arquivos ja existem na pasta. */
    public static boolean completos(Path pasta) {
        return Files.exists(pasta.resolve("ac-teste.crt")) && Files.exists(pasta.resolve("servico.p12"))
                && Files.exists(pasta.resolve("https.p12")) && Files.exists(pasta.resolve("cliente.p12"));
    }

    /**
     * Gera os certificados se algum estiver faltando. Como a chave da AC nao e
     * guardada, uma falta qualquer gera o conjunto inteiro de novo.
     *
     * @return {@code true} se gerou
     */
    public static boolean garantir(Path pasta, Senhas senhas) throws IOException {
        if (completos(pasta)) {
            return false;
        }
        Files.createDirectories(pasta);
        try {
            KeyPair ac = par(3072);
            X500Name nomeAc = new X500Name("CN=Angel Signature AC Raiz de Teste, " + ORG);
            X509Certificate certAc = emitir(nomeAc, ac, nomeAc, ac, Duration.ofDays(3650), Tipo.AC);
            gravarPem(pasta.resolve("ac-teste.crt"), certAc);

            KeyPair servico = par(3072);
            gravarP12(pasta.resolve("servico.p12"), "angel-signature", servico,
                    emitir(nomeAc, ac, new X500Name("CN=Angel Signature Servico de Assinatura (TESTE), " + ORG),
                            servico, Duration.ofDays(730), Tipo.SELO), certAc, senhas.servico());

            KeyPair tls = par(2048);
            gravarP12(pasta.resolve("https.p12"), "angel-signature-https", tls,
                    emitir(nomeAc, ac, new X500Name("CN=localhost, " + ORG), tls,
                            Duration.ofDays(397), Tipo.SERVIDOR), certAc, senhas.servidorTls());

            KeyPair cliente = par(2048);
            gravarP12(pasta.resolve("cliente.p12"), "sica-cliente", cliente,
                    emitir(nomeAc, ac, new X500Name("CN=Cliente SiCA gateway, " + ORG), cliente,
                            Duration.ofDays(365), Tipo.CLIENTE), certAc, senhas.cliente());
            return true;
        } catch (GeneralSecurityException | OperatorCreationException e) {
            throw new IOException("Falha ao gerar os certificados de teste: " + e.getMessage(), e);
        }
    }

    private enum Tipo { AC, SELO, SERVIDOR, CLIENTE }

    private static KeyPair par(int bits) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(bits, ALEATORIO);
        return g.generateKeyPair();
    }

    private static X509Certificate emitir(X500Name emissor, KeyPair chaveEmissor, X500Name sujeito,
                                          KeyPair chave, Duration validade, Tipo tipo)
            throws GeneralSecurityException, OperatorCreationException, IOException {
        Instant agora = Instant.now();
        JcaX509v3CertificateBuilder b = new JcaX509v3CertificateBuilder(emissor,
                new BigInteger(64, ALEATORIO).abs().add(BigInteger.ONE),
                Date.from(agora.minus(Duration.ofMinutes(5))), Date.from(agora.plus(validade)),
                sujeito, chave.getPublic());
        JcaX509ExtensionUtils ext = new JcaX509ExtensionUtils();
        b.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(chave.getPublic()));
        if (tipo == Tipo.AC) {
            b.addExtension(Extension.basicConstraints, true, new BasicConstraints(0));
            b.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        } else {
            b.addExtension(Extension.authorityKeyIdentifier, false,
                    ext.createAuthorityKeyIdentifier(chaveEmissor.getPublic()));
            b.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            switch (tipo) {
                case SELO -> {
                    b.addExtension(Extension.keyUsage, true,
                            new KeyUsage(KeyUsage.digitalSignature | KeyUsage.nonRepudiation));
                    b.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(new KeyPurposeId[] {
                            KeyPurposeId.id_kp_emailProtection, KeyPurposeId.getInstance(ADOBE_ASSINATURA_PDF)}));
                }
                case SERVIDOR -> {
                    b.addExtension(Extension.keyUsage, true,
                            new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
                    b.addExtension(Extension.extendedKeyUsage, false,
                            new ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth));
                    b.addExtension(Extension.subjectAlternativeName, false, nomesDoServidor());
                }
                case CLIENTE -> {
                    b.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
                    b.addExtension(Extension.extendedKeyUsage, false,
                            new ExtendedKeyUsage(KeyPurposeId.id_kp_clientAuth));
                }
                default -> throw new IllegalStateException(tipo.name());
            }
        }
        return new JcaX509CertificateConverter().getCertificate(
                b.build(new JcaContentSignerBuilder("SHA256withRSA").build(chaveEmissor.getPrivate())));
    }

    /** localhost, 127.0.0.1, ::1 e, se disponivel, o nome desta maquina. */
    private static GeneralNames nomesDoServidor() {
        java.util.List<GeneralName> nomes = new java.util.ArrayList<>(java.util.List.of(
                new GeneralName(GeneralName.dNSName, "localhost"),
                new GeneralName(GeneralName.iPAddress, "127.0.0.1"),
                new GeneralName(GeneralName.iPAddress, "::1")));
        try {
            String maquina = InetAddress.getLocalHost().getHostName();
            if (maquina != null && maquina.matches("[A-Za-z0-9.-]+") && !maquina.equalsIgnoreCase("localhost")) {
                nomes.add(new GeneralName(GeneralName.dNSName, maquina));
            }
        } catch (IOException ignorado) {
            // sem nome de maquina: localhost basta para o uso local
        }
        return new GeneralNames(nomes.toArray(GeneralName[]::new));
    }

    private static void gravarPem(Path destino, X509Certificate cert) throws IOException {
        StringWriter texto = new StringWriter();
        try (JcaPEMWriter pem = new JcaPEMWriter(texto)) {
            pem.writeObject(cert);
        }
        Files.writeString(destino, texto.toString(), StandardCharsets.US_ASCII);
    }

    private static void gravarP12(Path destino, String apelido, KeyPair par, X509Certificate cert,
                                  X509Certificate ac, String senha)
            throws IOException, GeneralSecurityException {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry(apelido, par.getPrivate(), senha.toCharArray(), new Certificate[] {cert, ac});
        try (OutputStream out = Files.newOutputStream(destino)) {
            ks.store(out, senha.toCharArray());
        }
        ArquivoPrivado.restringir(destino);
    }
}
