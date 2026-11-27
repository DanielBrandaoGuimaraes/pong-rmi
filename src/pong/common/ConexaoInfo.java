package pong.common;

import java.io.Serializable;

/** Resposta de conectarJogador(): identifica o jogador e traz o token de autenticação. */
public final class ConexaoInfo implements Serializable {
    private static final long serialVersionUID = 1L;
    public final int jogadorId;   // 1 (esquerda) ou 2 (direita)
    public final String token;    // segredo usado nas chamadas seguintes

    public ConexaoInfo(int jogadorId, String token) {
        this.jogadorId = jogadorId;
        this.token = token;
    }
}
