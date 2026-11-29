package sica.assinatura.seguranca;

/**
 * Usuario interno responsavel pela requisicao em andamento, para a auditoria.
 *
 * <p>O {@code HttpServer} do JDK atende cada requisicao inteira numa unica
 * thread. A camada web define o ator ao autenticar o emissor e o limpa ao
 * final ({@link #executarComo}); o repositorio de auditoria o le ao gravar cada
 * evento. Assim todo evento do emissor registra quem o causou, sem passar o
 * login por todas as assinaturas de metodo dos servicos.</p>
 */
public final class Ator {

    private static final ThreadLocal<String> ATUAL = new ThreadLocal<>();

    private Ator() {
    }

    /** Login do usuario interno da requisicao atual, ou {@code null}. */
    public static String atual() {
        return ATUAL.get();
    }

    /** Tarefa que pode lancar excecoes verificadas. */
    @FunctionalInterface
    public interface Tarefa {
        void executar() throws Exception;
    }

    /** Executa a tarefa com o ator definido, restaurando o anterior ao final. */
    public static void executarComo(String login, Tarefa tarefa) throws Exception {
        String anterior = ATUAL.get();
        ATUAL.set(login);
        try {
            tarefa.executar();
        } finally {
            if (anterior == null) {
                ATUAL.remove();
            } else {
                ATUAL.set(anterior);
            }
        }
    }
}
