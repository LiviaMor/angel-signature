package sica.assinatura.servico;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.Calendar;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import sica.assinatura.PdfsDeTeste;
import sica.assinatura.pdf.CertificadosDeTeste;
import sica.assinatura.pdf.ClienteTsaHttp;
import sica.assinatura.pdf.SeloPades;
import sica.assinatura.pdf.TsaFalsa;
import sica.assinatura.repositorio.Banco;
import sica.assinatura.seguranca.Hashes;

class VerificacaoServicoTest {

    @TempDir
    Path temp;

    private Banco banco;
    private VerificacaoServico servico;

    @BeforeEach
    void preparar() throws Exception {
        banco = new Banco(temp.resolve("assinatura.db"));
        banco.inicializar();
        servico = new VerificacaoServico(banco, false);
    }

    private byte[] pdf() throws Exception {
        return PdfsDeTeste.simples("Documento de teste");
    }

    private String registrar(
            byte[] conteudo,
            String status,
            boolean finalizado) throws Exception {

        String id = UUID.randomUUID().toString();
        String hash = Hashes.sha256Hex(conteudo);

        try (Connection c = banco.abrir();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO envelopes (
                         id, titulo, status, sha256_original,
                         sha256_final, caminho_original,
                         caminho_final, criado_em, concluido_em
                     ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """)) {

            ps.setString(1, id);
            ps.setString(2, "Documento de teste");
            ps.setString(3, status);
            ps.setString(4, finalizado
                    ? Hashes.sha256Hex(new byte[] {1, 2, 3})
                    : hash);
            ps.setString(5, finalizado ? hash : null);
            ps.setString(6, id + "/original.pdf");
            ps.setString(7, finalizado ? id + "/final.pdf" : null);
            ps.setString(8, Instant.now().toString());
            ps.setString(9, finalizado
                    ? Instant.now().toString() : null);
            ps.executeUpdate();
        }

        return id;
    }

    private byte[] selarSemCarimbo(byte[] original) throws Exception {
        SeloPades selo = new SeloPades(
                CertificadosDeTeste.servico(), null);

        return selo.selar(
                original, "Selo de teste", Calendar.getInstance());
    }

    private byte[] selarComCarimbo(
            byte[] original, String urlTsa) throws Exception {

        SeloPades selo = new SeloPades(
                CertificadosDeTeste.servico(),
                new ClienteTsaHttp(urlTsa));

        return selo.selar(
                original, "Selo de teste", Calendar.getInstance());
    }

    @Test
    void rejeitaArquivoNaoPdf() {
        assertThrows(ValidacaoException.class,
                () -> servico.verificar(
                        "arquivo qualquer".getBytes()));
    }

    @Test
    void rejeitaArquivoVazio() {
        assertThrows(ValidacaoException.class,
                () -> servico.verificar(new byte[0]));
    }

    @Test
    void rejeitaArquivoNulo() {
        assertThrows(ValidacaoException.class,
                () -> servico.verificar(null));
    }

    @Test
    void rejeitaPdfNaoRegistrado() throws Exception {
        var resultado = servico.verificar(pdf());

        assertFalse(resultado.autentico());
        assertFalse(resultado.integro());
        assertFalse(resultado.registrado());
        assertNull(resultado.envelopeId());
        assertNotNull(resultado.motivo());
    }

    @Test
    void reconheceOriginalMasNaoAutenticaComoFinal()
            throws Exception {

        byte[] conteudo = pdf();
        String id = registrar(conteudo, "DRAFT", false);

        var resultado = servico.verificar(conteudo);

        assertFalse(resultado.autentico());
        assertTrue(resultado.registrado());
        assertEquals(id, resultado.envelopeId());
        assertEquals(Hashes.sha256Hex(conteudo),
                resultado.sha256());
    }

    @Test
    void rejeitaPdfFinalSemAssinaturaDigital()
            throws Exception {

        byte[] conteudo = pdf();
        registrar(conteudo, "COMPLETED", true);

        var resultado = servico.verificar(conteudo);

        assertFalse(resultado.autentico());
        assertTrue(resultado.registrado());
        assertTrue(resultado.motivo()
                .contains("nao possui assinatura digital"));
    }

    @Test
    void rejeitaPdfAdulteradoMesmoSeOriginalEstiverRegistrado()
            throws Exception {

        byte[] original = pdf();
        registrar(original, "COMPLETED", true);

        byte[] adulterado = original.clone();
        adulterado[adulterado.length - 1] ^= 1;

        assertNotEquals(
                Hashes.sha256Hex(original),
                Hashes.sha256Hex(adulterado));

        var resultado = servico.verificar(adulterado);

        assertFalse(resultado.autentico());
        assertFalse(resultado.integro());
        assertFalse(resultado.registrado());
    }

    @Test
    void aprovaPdfAssinadoComCarimboValido()
            throws Exception {

        try (TsaFalsa tsa = new TsaFalsa()) {
            byte[] finalPdf = selarComCarimbo(pdf(), tsa.url());
            String id = registrar(finalPdf, "COMPLETED", true);

            VerificacaoServico verificacao =
                    new VerificacaoServico(banco, true);

            var resultado = verificacao.verificar(finalPdf);

            assertTrue(resultado.autentico(), resultado.motivo());
            assertTrue(resultado.integro());
            assertTrue(resultado.registrado());
            assertTrue(resultado.carimboPresente());
            assertTrue(resultado.carimboValido());
            assertNotNull(resultado.dataCarimbo());
            assertEquals(id, resultado.envelopeId());
            assertEquals("Documento de teste", resultado.titulo());
            assertEquals(Hashes.sha256Hex(finalPdf),
                    resultado.sha256());
            assertNull(resultado.motivo());
            assertEquals(1, tsa.pedidos.get());
        }
    }

    @Test
    void aprovaPdfSemCarimboQuandoOpcional()
            throws Exception {

        byte[] finalPdf = selarSemCarimbo(pdf());
        registrar(finalPdf, "COMPLETED", true);

        var resultado = servico.verificar(finalPdf);

        assertTrue(resultado.autentico(), resultado.motivo());
        assertTrue(resultado.integro());
        assertTrue(resultado.registrado());
        assertFalse(resultado.carimboPresente());
        assertFalse(resultado.carimboValido());
        assertNull(resultado.dataCarimbo());
    }

    @Test
    void rejeitaPdfSemCarimboQuandoObrigatorio()
            throws Exception {

        byte[] finalPdf = selarSemCarimbo(pdf());
        registrar(finalPdf, "COMPLETED", true);

        VerificacaoServico verificacao =
                new VerificacaoServico(banco, true);

        var resultado = verificacao.verificar(finalPdf);

        assertFalse(resultado.autentico());
        assertFalse(resultado.integro());
        assertTrue(resultado.registrado());
        assertTrue(resultado.motivo().contains("RFC 3161"));
    }

    @Test
    void rejeitaPdfAssinadoQueNaoEstaRegistrado()
            throws Exception {

        try (TsaFalsa tsa = new TsaFalsa()) {
            byte[] finalPdf = selarComCarimbo(pdf(), tsa.url());

            var resultado = servico.verificar(finalPdf);

            assertFalse(resultado.autentico());
            assertFalse(resultado.registrado());
            assertNotNull(resultado.motivo());
        }
    }

    @Test
    void rejeitaAdulteracaoDePdfAssinado()
            throws Exception {

        try (TsaFalsa tsa = new TsaFalsa()) {
            byte[] finalPdf = selarComCarimbo(pdf(), tsa.url());
            registrar(finalPdf, "COMPLETED", true);

            byte[] adulterado = finalPdf.clone();
            adulterado[adulterado.length - 1] ^= 1;

            var resultado = servico.verificar(adulterado);

            assertFalse(resultado.autentico());
            assertFalse(resultado.integro());
            assertFalse(resultado.registrado());
            assertNotEquals(Hashes.sha256Hex(finalPdf),
                    resultado.sha256());
        }
    }
}
