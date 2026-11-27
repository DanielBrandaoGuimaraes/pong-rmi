package pong.common;

/** Exceção base (checada) das regras do jogo. Serializável porque cruza a rede via RMI. */
public class JogoException extends Exception {
    private static final long serialVersionUID = 1L;
    public JogoException(String msg) { super(msg); }
}
