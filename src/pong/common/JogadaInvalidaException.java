package pong.common;

/** Lançada quando os parâmetros da chamada violam as regras (nome vazio, direção fora de {-1,0,1}). */
public class JogadaInvalidaException extends JogoException {
    private static final long serialVersionUID = 1L;
    public JogadaInvalidaException(String msg) { super(msg); }
}
