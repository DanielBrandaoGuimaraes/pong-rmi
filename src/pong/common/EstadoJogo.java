package pong.common;

import java.io.Serializable;

/**
 * Retrato IMUTÁVEL do estado da partida. É o objeto serializado pelo RMI em
 * obterEstadoDoJogo(). Por ser imutável, pode ser lido por várias threads
 * sem sincronização e nunca é observado "pela metade".
 */
public final class EstadoJogo implements Serializable {
    private static final long serialVersionUID = 1L;

    public final long versao;          // incrementa a cada alteração (monotônico)
    public final Fase fase;
    public final double bolaX, bolaY;
    public final double bolaVx, bolaVy; // permite extrapolação no cliente
    public final double raquete1Y, raquete2Y; // topo de cada raquete
    public final int placar1, placar2;
    public final String nome1, nome2;   // null se a vaga estiver livre
    public final int contagem;          // segundos restantes na fase CONTAGEM
    public final int vencedor;          // 0 = ninguém, 1 ou 2
    public final String mensagem;       // texto informativo (ex.: "W.O.")
    public final boolean revanche1, revanche2;

    public EstadoJogo(long versao, Fase fase, double bolaX, double bolaY, double bolaVx, double bolaVy,
                      double raquete1Y, double raquete2Y, int placar1, int placar2,
                      String nome1, String nome2, int contagem, int vencedor, String mensagem,
                      boolean revanche1, boolean revanche2) {
        this.versao = versao; this.fase = fase;
        this.bolaX = bolaX; this.bolaY = bolaY; this.bolaVx = bolaVx; this.bolaVy = bolaVy;
        this.raquete1Y = raquete1Y; this.raquete2Y = raquete2Y;
        this.placar1 = placar1; this.placar2 = placar2;
        this.nome1 = nome1; this.nome2 = nome2;
        this.contagem = contagem; this.vencedor = vencedor; this.mensagem = mensagem;
        this.revanche1 = revanche1; this.revanche2 = revanche2;
    }
}
