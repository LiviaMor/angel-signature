package sica.assinatura.servico;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import sica.assinatura.modelo.Envelope;
import sica.assinatura.modelo.StatusEnvelope;
import sica.assinatura.pdf.VerificadorPdf;
import sica.assinatura.repositorio.Banco;
import sica.assinatura.repositorio.EnvelopeRepositorio;
import sica.assinatura.seguranca.Hashes;

public final class VerificacaoServico {

    public record Resultado(
            boolean autentico,
            boolean integro,
            boolean registrado,
            boolean carimboPresente,
            boolean carimboValido,
            String sha256,
            String envelopeId,
            String titulo,
            String dataCarimbo,
            String motivo) {
    }

    private final Banco banco;
    private final boolean exigirCarimbo;

    public VerificacaoServico(Banco banco, boolean exigirCarimbo) {
        this.banco = banco;
        this.exigirCarimbo = exigirCarimbo;
    }

    public Resultado verificar(byte[] pdf) throws SQLException {
        if (pdf == null || pdf.length < 5 || pdf[0] != '%'
                || pdf[1] != 'P' || pdf[2] != 'D'
                || pdf[3] != 'F' || pdf[4] != '-') {
            throw new ValidacaoException("O arquivo enviado nao e um PDF.");
        }

        String sha256 = Hashes.sha256Hex(pdf);
        Envelope envelope;

        try (Connection c = banco.abrir()) {
            envelope = EnvelopeRepositorio.buscarPorHash(c, sha256)
                    .orElse(null);
        }

        if (envelope == null) {
            return falha(sha256, null, false,
                    "O SHA-256 nao corresponde a nenhum documento registrado.");
        }

        if (envelope.status() != StatusEnvelope.COMPLETED
                || !sha256.equals(envelope.sha256Final())) {
            return falha(sha256, envelope, true,
                    "O PDF esta registrado como original, mas nao e um documento final selado.");
        }

        List<VerificadorPdf.Assinatura> assinaturas;

        try {
            assinaturas = VerificadorPdf.verificar(pdf);
        } catch (IOException | RuntimeException e) {
            return falha(sha256, envelope, true,
                    "Nao foi possivel ler ou verificar o selo do PDF.");
        }

        if (assinaturas.isEmpty()) {
            return falha(sha256, envelope, true,
                    "O PDF nao possui assinatura digital.");
        }

        boolean temCarimbo = false;
        boolean carimboValido = true;
        Instant dataCarimbo = null;

        for (VerificadorPdf.Assinatura assinatura : assinaturas) {
            temCarimbo |= assinatura.temCarimbo();

            if (assinatura.temCarimbo()) {
                carimboValido &= assinatura.carimboValido();

                if (dataCarimbo == null) {
                    dataCarimbo = assinatura.dataCarimbo();
                }
            }

            if (!assinatura.criptografiaValida()
                    || !assinatura.cobreDocumentoInteiro()) {
                return falha(sha256, envelope, true,
                        assinatura.erro() == null
                                ? "Selo criptografico invalido."
                                : assinatura.erro());
            }

            if (!assinatura.temSigningCertificateV2()) {
                return falha(sha256, envelope, true,
                        "O selo nao contem o atributo signing-certificate-v2.");
            }

            if (exigirCarimbo && !assinatura.temCarimbo()) {
                return falha(sha256, envelope, true,
                        "O selo nao possui carimbo de tempo RFC 3161.");
            }

            if (assinatura.temCarimbo()
                    && !assinatura.carimboValido()) {
                return falha(sha256, envelope, true,
                        "Carimbo de tempo invalido.");
            }
        }

        return new Resultado(
                true, true, true,
                temCarimbo,
                temCarimbo && carimboValido,
                sha256,
                envelope.id(),
                envelope.titulo(),
                dataCarimbo == null ? null : dataCarimbo.toString(),
                null);
    }

    private static Resultado falha(
            String sha256,
            Envelope envelope,
            boolean registrado,
            String motivo) {
        return new Resultado(
                false, false, registrado,
                false, false, sha256,
                envelope == null ? null : envelope.id(),
                envelope == null ? null : envelope.titulo(),
                null, motivo);
    }
}
