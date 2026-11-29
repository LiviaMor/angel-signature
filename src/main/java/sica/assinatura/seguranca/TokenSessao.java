package sica.assinatura.seguranca;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Emite e valida o JWT da sessao do emissor (HS256, biblioteca Nimbus JOSE+JWT).
 *
 * <p>Regras da validacao, todas obrigatorias:</p>
 * <ul>
 *   <li>algoritmo exatamente {@code HS256} (recusa {@code none} e qualquer outro);</li>
 *   <li>assinatura valida com o segredo do servidor ({@code JWT_SECRET});</li>
 *   <li>emissor ({@code iss}) igual a {@value #EMISSOR};</li>
 *   <li>dentro da validade ({@code exp}), com tolerancia zero;</li>
 *   <li>presenca de {@code sub} (id do usuario) e {@code jti} (id da sessao, usado
 *       para revogar no logout).</li>
 * </ul>
 */
public final class TokenSessao {

    static final String EMISSOR = "angel-signature";
    /** HS256 exige segredo de pelo menos 256 bits. */
    public static final int BYTES_MINIMOS_SEGREDO = 32;

    private final byte[] segredo;
    private final Duration validade;
    private final Clock relogio;

    /** Dados extraidos de um token valido. */
    public record Sessao(String jti, String usuarioId, String login, String papel, Instant expiraEm) {
    }

    /** Token serializado recem-emitido e seus dados. */
    public record Emitido(String token, Sessao sessao) {
    }

    public TokenSessao(String segredo, Duration validade) {
        this(segredo, validade, Clock.systemUTC());
    }

    TokenSessao(String segredo, Duration validade, Clock relogio) {
        byte[] bytes = segredo == null ? new byte[0] : segredo.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < BYTES_MINIMOS_SEGREDO) {
            throw new IllegalArgumentException("JWT_SECRET deve ter pelo menos "
                    + BYTES_MINIMOS_SEGREDO + " bytes (ex.: openssl rand -hex 32).");
        }
        this.segredo = bytes;
        this.validade = validade;
        this.relogio = relogio;
    }

    public Duration validade() {
        return validade;
    }

    /** Emite um token novo para o usuario. */
    public Emitido emitir(String usuarioId, String login, String papel) {
        Instant agora = relogio.instant();
        Instant expira = agora.plus(validade);
        String jti = UUID.randomUUID().toString();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(EMISSOR)
                .subject(usuarioId)
                .claim("login", login)
                .claim("papel", papel)
                .jwtID(jti)
                .issueTime(Date.from(agora))
                .expirationTime(Date.from(expira))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        try {
            jwt.sign(new MACSigner(segredo));
        } catch (JOSEException e) {
            throw new IllegalStateException("Falha ao assinar o JWT.", e);
        }
        return new Emitido(jwt.serialize(), new Sessao(jti, usuarioId, login, papel, expira));
    }

    /** Valida o token; devolve {@code null} se for invalido por qualquer motivo. */
    public Sessao validar(String token) {
        if (token == null || token.isBlank() || token.length() > 4096) {
            return null;
        }
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())
                    || !jwt.verify(new MACVerifier(segredo))) {
                return null;
            }
            JWTClaimsSet c = jwt.getJWTClaimsSet();
            Date exp = c.getExpirationTime();
            if (!EMISSOR.equals(c.getIssuer()) || exp == null
                    || !relogio.instant().isBefore(exp.toInstant())
                    || c.getSubject() == null || c.getJWTID() == null) {
                return null;
            }
            return new Sessao(c.getJWTID(), c.getSubject(), c.getStringClaim("login"),
                    c.getStringClaim("papel"), exp.toInstant());
        } catch (ParseException | JOSEException e) {
            return null;
        }
    }
}
