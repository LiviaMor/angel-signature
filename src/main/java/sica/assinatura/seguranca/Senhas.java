package sica.assinatura.seguranca;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Hash de senhas com PBKDF2-HMAC-SHA256 (do proprio JDK, sem dependencia extra).
 *
 * <p>Cada senha recebe um sal aleatorio de 16 bytes e passa por
 * {@value #ITERACOES} iteracoes (valor recomendado pela OWASP para PBKDF2-SHA256).
 * O banco guarda apenas o texto {@code pbkdf2-sha256$iteracoes$sal$hash}; a senha
 * em claro nunca e armazenada.</p>
 */
public final class Senhas {

    /** Iteracoes recomendadas pela OWASP (2023) para PBKDF2-HMAC-SHA256. */
    static final int ITERACOES = 600_000;
    private static final int BYTES_SAL = 16;
    private static final int BITS_HASH = 256;
    private static final String PREFIXO = "pbkdf2-sha256";
    /** Tamanho minimo aceito para uma senha nova. */
    public static final int TAMANHO_MINIMO = 12;

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private Senhas() {
    }

    /** Gera o hash armazenavel de uma senha. */
    public static String hash(String senha) {
        byte[] sal = new byte[BYTES_SAL];
        ALEATORIO.nextBytes(sal);
        return formatar(ITERACOES, sal, derivar(senha, sal, ITERACOES));
    }

    /**
     * Confere a senha com o hash armazenado, em tempo constante. Devolve
     * {@code false} para hash em formato desconhecido.
     */
    public static boolean confere(String senha, String armazenado) {
        if (senha == null || armazenado == null) {
            return false;
        }
        String[] partes = armazenado.split("\\$");
        if (partes.length != 4 || !PREFIXO.equals(partes[0])) {
            return false;
        }
        try {
            int iteracoes = Integer.parseInt(partes[1]);
            byte[] sal = Base64.getDecoder().decode(partes[2]);
            byte[] esperado = Base64.getDecoder().decode(partes[3]);
            return MessageDigest.isEqual(esperado, derivar(senha, sal, iteracoes));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Hash fixo usado quando o usuario nao existe: o login gasta o mesmo tempo
     * que gastaria com um usuario real, sem revelar quais logins existem.
     */
    public static String hashFicticio() {
        return Ficticio.VALOR;
    }

    /** Gera uma senha aleatoria forte (24 caracteres, base64 url). */
    public static String gerarAleatoria() {
        byte[] b = new byte[18];
        ALEATORIO.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static final class Ficticio {
        static final String VALOR = hash(gerarAleatoria());
    }

    private static String formatar(int iteracoes, byte[] sal, byte[] hash) {
        Base64.Encoder b64 = Base64.getEncoder();
        return PREFIXO + "$" + iteracoes + "$" + b64.encodeToString(sal) + "$" + b64.encodeToString(hash);
    }

    private static byte[] derivar(String senha, byte[] sal, int iteracoes) {
        PBEKeySpec spec = new PBEKeySpec(senha.toCharArray(), sal, iteracoes, BITS_HASH);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 indisponivel na JVM.", e);
        } finally {
            spec.clearPassword();
        }
    }
}
