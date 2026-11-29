package sica.common;

import java.util.HashMap;
import java.util.Map;

/**
 * Fonte unica das variaveis de configuracao.
 *
 * <p>Normalmente as variaveis vem do ambiente do processo ({@code source .env}).
 * No programa instalado ({@link sica.Aplicacao}) nao ha terminal nem {@code .env}:
 * o lancador le o arquivo {@code config.env} da pasta de dados e registra os valores
 * aqui. Variaveis de ambiente reais tem prioridade sobre o arquivo.</p>
 */
public final class Ambiente {

    private static volatile Map<String, String> doArquivo = Map.of();

    private Ambiente() {
    }

    /** Registra valores lidos de arquivo (usados quando a variavel nao existe no ambiente). */
    public static void definir(Map<String, String> valores) {
        doArquivo = Map.copyOf(valores);
    }

    /** Valor da variavel: ambiente real primeiro, depois o arquivo; {@code null} se ausente. */
    public static String get(String nome) {
        String v = System.getenv(nome);
        return v != null ? v : doArquivo.get(nome);
    }

    /** Todas as variaveis (arquivo sobrescrito pelo ambiente real). */
    public static Map<String, String> todos() {
        Map<String, String> m = new HashMap<>(doArquivo);
        m.putAll(System.getenv());
        return m;
    }
}
