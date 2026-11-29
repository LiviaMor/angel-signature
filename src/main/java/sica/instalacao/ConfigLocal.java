package sica.instalacao;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pasta de dados e arquivo {@code config.env} do programa instalado.
 *
 * <p>O programa instalado fica numa pasta somente leitura (Aplicativos, Program
 * Files, /opt). Por isso tudo o que muda (configuracao, banco, PDFs, certificados,
 * log) vai para uma pasta do usuario: {@code ~/AngelSignature} (ou
 * {@code ANGEL_HOME}). Na primeira abertura o {@code config.env} e criado com
 * senhas e segredos aleatorios; depois ele e so lido.</p>
 */
public final class ConfigLocal {

    public static final String ARQUIVO = "config.env";

    /** Variaveis com caminhos: se relativos, valem a partir da pasta de dados. */
    private static final Set<String> CAMINHOS = Set.of("SICA_DB_PATH", "SICA_STORAGE_DIR",
            "SICA_SERVER_FILES_DIR", "SIGNING_CERT_PATH", "HTTPS_KEYSTORE_PATH", "SICA_TLS_CA",
            "SICA_TLS_KEYSTORE_PATH", "SICA_CLIENT_KEYSTORE_PATH");

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private ConfigLocal() {
    }

    /** {@code ANGEL_HOME}, se definida; senao {@code <pasta do usuario>/AngelSignature}. */
    public static Path pastaDados() {
        String home = System.getenv("ANGEL_HOME");
        if (home != null && !home.isBlank()) {
            return Path.of(home).toAbsolutePath();
        }
        return Path.of(System.getProperty("user.home"), "AngelSignature");
    }

    /**
     * Cria o {@code config.env} se ele nao existir.
     *
     * @return {@code true} se criou (primeira abertura)
     */
    public static boolean garantir(Path pasta) throws IOException {
        Path arquivo = pasta.resolve(ARQUIVO);
        if (Files.exists(arquivo)) {
            return false;
        }
        Files.createDirectories(pasta);
        Files.writeString(arquivo, modelo(), StandardCharsets.UTF_8);
        ArquivoPrivado.restringir(arquivo);
        return true;
    }

    /** Le o arquivo e resolve os caminhos relativos a partir da pasta de dados. */
    public static Map<String, String> ler(Path pasta) throws IOException {
        Map<String, String> valores = interpretar(
                Files.readAllLines(pasta.resolve(ARQUIVO), StandardCharsets.UTF_8));
        for (String chave : CAMINHOS) {
            String v = valores.get(chave);
            if (v != null && !v.isBlank() && !"none".equalsIgnoreCase(v)) {
                valores.put(chave, pasta.resolve(v).normalize().toString());
            }
        }
        return valores;
    }

    /**
     * Interpreta linhas {@code CHAVE=valor} (aceita {@code export} na frente, aspas
     * simples ou duplas, comentarios com {@code #} e linhas vazias).
     */
    static Map<String, String> interpretar(List<String> linhas) {
        Map<String, String> valores = new LinkedHashMap<>();
        for (String bruta : linhas) {
            String linha = bruta.strip();
            if (linha.isEmpty() || linha.startsWith("#")) {
                continue;
            }
            if (linha.startsWith("export ")) {
                linha = linha.substring(7).strip();
            }
            int igual = linha.indexOf('=');
            if (igual <= 0) {
                continue;
            }
            String chave = linha.substring(0, igual).strip();
            String valor = linha.substring(igual + 1).strip();
            if (valor.length() >= 2 && (valor.startsWith("\"") && valor.endsWith("\"")
                    || valor.startsWith("'") && valor.endsWith("'"))) {
                valor = valor.substring(1, valor.length() - 1);
            }
            if (chave.matches("[A-Za-z_][A-Za-z0-9_]*") && !valor.isEmpty()) {
                valores.put(chave, valor);
            }
        }
        return valores;
    }

    private static String modelo() {
        return """
                # Configuracao do Angel Signature (programa instalado).
                # Criado na primeira abertura, com senhas aleatorias. NAO compartilhe este arquivo.
                # Depois de editar, feche e abra o programa de novo.

                # --- Acesso ao painel (rede interna) ---
                # Primeiro usuario, criado so na primeira abertura. A senha abaixo so vale
                # para essa criacao: o banco guarda apenas o hash.
                ADMIN_USER=admin
                ADMIN_PASSWORD=%s
                # Segredo das sessoes (JWT). Trocar encerra todas as sessoes abertas.
                JWT_SECRET=%s

                # --- Portas ---
                # Painel (interno) em PAINEL_PORTA; assinatura e /verify (publico) em HTTP_PORTA.
                HTTP_PORTA=8080
                PAINEL_PORTA=8081
                SICA_PORTA=5050
                # 127.0.0.1 = painel so nesta maquina. Para outros computadores da empresa,
                # use o IP desta maquina na rede interna.
                PAINEL_ENDERECO=127.0.0.1
                # Endereco que vai nos links dos e-mails (porta publica). Para assinar de
                # outro aparelho, troque localhost pelo IP ou dominio desta maquina.
                BASE_URL=http://localhost:8080

                # --- E-mail ---
                # console: nao envia; o link aparece no log (logs/angel-signature.log)
                # resend:  envio real (preencha RESEND_API_KEY)
                # smtp:    servidor SMTP local (ex.: Mailpit em localhost:1025)
                EMAIL_PROVIDER=console
                # RESEND_API_KEY=
                # EMAIL_FROM=Angel Signature <onboarding@resend.dev>
                # SMTP_HOST=localhost
                # SMTP_PORT=1025

                # --- Carimbo de tempo (precisa de internet). "none" desliga (so testes). ---
                # TSA_URL=https://freetsa.org/tsr

                # --- Pastas (relativas a esta pasta) ---
                SICA_DB_PATH=data/assinatura.db
                SICA_STORAGE_DIR=storage
                SICA_SERVER_FILES_DIR=server-files

                # --- Certificados de TESTE (gerados sozinhos em certs/) ---
                SIGNING_CERT_PATH=certs/servico.p12
                SIGNING_CERT_PASSWORD=%s
                SICA_TLS_CA=certs/ac-teste.crt
                SICA_TLS_KEYSTORE_PATH=certs/https.p12
                SICA_TLS_KEYSTORE_PASSWORD=%s
                SICA_CLIENT_KEYSTORE_PATH=certs/cliente.p12
                SICA_CLIENT_KEYSTORE_PASSWORD=%s
                # HTTPS na web (painel e paginas publicas). Descomente para ligar:
                # HTTPS_KEYSTORE_PATH=certs/https.p12
                # HTTPS_KEYSTORE_PASSWORD= (a mesma de SICA_TLS_KEYSTORE_PASSWORD)
                """.formatted(senha(), HexFormat.of().formatHex(bytes(32)), senha(), senha(), senha());
    }

    private static String senha() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes(18));
    }

    private static byte[] bytes(int n) {
        byte[] b = new byte[n];
        ALEATORIO.nextBytes(b);
        return b;
    }
}
