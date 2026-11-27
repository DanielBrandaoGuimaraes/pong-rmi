package pong.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * Interface remota (contrato cliente/servidor) do Ping Pong.
 *
 * O cliente só envia INTENÇÕES (direção da raquete). Posição da raquete, bola,
 * colisões, placar e fases são calculados e validados exclusivamente no servidor.
 */
public interface PongService extends Remote {

    /** Entra na partida. Retorna o id (1 ou 2) e um token secreto. */
    ConexaoInfo conectarJogador(String nome)
            throws RemoteException, JogoCheioException, JogadaInvalidaException;

    /** Sai da partida voluntariamente. Se houver jogo em andamento, o oponente vence por W.O. */
    void desconectarJogador(int jogadorId, String token) throws RemoteException;

    /** Informa a direção desejada da raquete: -1 (sobe), 0 (para), +1 (desce). */
    void enviarJogada(int jogadorId, String token, int direcao)
            throws RemoteException, JogadorInvalidoException, JogadaInvalidaException;

    /** Retorna o retrato atual do jogo (leitura sem bloqueio no servidor). */
    EstadoJogo obterEstadoDoJogo() throws RemoteException;

    /** Sinal de vida; evita que o servidor considere o jogador desconectado por inatividade. */
    void heartbeat(int jogadorId, String token) throws RemoteException, JogadorInvalidoException;

    /** Pede "jogar novamente" após o fim da partida. A nova partida começa quando ambos pedirem. */
    void solicitarRevanche(int jogadorId, String token) throws RemoteException, JogadorInvalidoException;
}
