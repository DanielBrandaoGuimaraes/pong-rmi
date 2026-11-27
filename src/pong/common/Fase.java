package pong.common;

/** Fases da máquina de estados da partida (controlada exclusivamente pelo servidor). */
public enum Fase {
    AGUARDANDO_JOGADORES, // menos de 2 jogadores conectados
    CONTAGEM,             // 3..2..1 antes do saque
    JOGANDO,              // bola em movimento
    PAUSA_PONTO,          // breve pausa após alguém pontuar
    FIM                   // alguém atingiu PONTOS_VITORIA (ou W.O.)
}
