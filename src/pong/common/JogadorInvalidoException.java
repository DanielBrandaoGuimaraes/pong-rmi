package pong.common;

/** Lançada quando o id/token não corresponde a um jogador conectado (ex.: expirou por inatividade). */
public class JogadorInvalidoException extends JogoException {
    private static final long serialVersionUID = 1L;
    public JogadorInvalidoException() { super("Jogador inválido ou desconectado."); }
}
