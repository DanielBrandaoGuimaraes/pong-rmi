package pong.common;

/** Lançada quando já existem 2 jogadores conectados. */
public class JogoCheioException extends JogoException {
    private static final long serialVersionUID = 1L;
    public JogoCheioException() { super("A partida já possui 2 jogadores."); }
}
