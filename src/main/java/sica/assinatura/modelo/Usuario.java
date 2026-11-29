package sica.assinatura.modelo;

/**
 * Usuario interno do sistema (emissor). Nao inclui o hash da senha, que so o
 * repositorio e o servico de autenticacao manipulam.
 *
 * @param papel {@code ADMIN} ou {@code EMISSOR}
 */
public record Usuario(String id, String login, String papel, boolean ativo) {

    public static final String ADMIN = "ADMIN";
    public static final String EMISSOR = "EMISSOR";
}
