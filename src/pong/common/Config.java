package pong.common;

/**
 * Constantes compartilhadas entre cliente e servidor.
 * O servidor é a única fonte de verdade: o cliente só as usa para desenhar.
 */
public final class Config {
    private Config() {}

    // Rede
    public static final String NOME_SERVICO = "PongService";
    public static final int PORTA_REGISTRY_PADRAO = 1099;

    // Quadra (pixels lógicos)
    public static final int LARGURA = 800;
    public static final int ALTURA = 500;

    // Raquetes
    public static final int RAQUETE_LARGURA = 12;
    public static final int RAQUETE_ALTURA = 80;
    public static final int RAQUETE_MARGEM = 20;          // distância da raquete à parede
    public static final double RAQUETE_VELOCIDADE = 380;  // px/s

    // Bola
    public static final int BOLA_RAIO = 8;
    public static final double BOLA_VELOCIDADE_INICIAL = 320; // px/s
    public static final double BOLA_VELOCIDADE_MAXIMA = 720;  // px/s
    public static final double BOLA_ACELERACAO = 1.05;        // fator a cada rebatida
    public static final double ANGULO_MAXIMO_GRAUS = 55;

    // Regras
    public static final int PONTOS_VITORIA = 7;
    public static final double CONTAGEM_INICIAL_S = 3.0;
    public static final double PAUSA_APOS_PONTO_S = 1.0;

    // Servidor
    public static final int TICKS_POR_SEGUNDO = 60;
    public static final long TIMEOUT_JOGADOR_MS = 5000;   // sem contato => considerado desconectado
    public static final int TAMANHO_MAX_NOME = 16;
}
