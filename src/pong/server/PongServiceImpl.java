package pong.server;

import pong.common.*;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

/**
 * Objeto remoto. O RMI exporta esta instância e gera o "skeleton" dinamicamente;
 * cada chamada de cliente chega em uma thread do pool do RMI, portanto os métodos
 * aqui são apenas delegações finas: a sincronização mora em PartidaPong.
 */
public class PongServiceImpl extends UnicastRemoteObject implements PongService {
    private static final long serialVersionUID = 1L;

    private final transient PartidaPong partida;

    /** @param portaObjeto porta TCP fixa do objeto exportado (0 = aleatória). Fixar facilita firewall. */
    public PongServiceImpl(PartidaPong partida, int portaObjeto) throws RemoteException {
        super(portaObjeto);
        this.partida = partida;
    }

    @Override
    public ConexaoInfo conectarJogador(String nome) throws RemoteException, JogoCheioException, JogadaInvalidaException {
        return partida.conectar(nome);
    }

    @Override
    public void desconectarJogador(int jogadorId, String token) throws RemoteException {
        partida.desconectar(jogadorId, token);
    }

    @Override
    public void enviarJogada(int jogadorId, String token, int direcao)
            throws RemoteException, JogadorInvalidoException, JogadaInvalidaException {
        partida.registrarJogada(jogadorId, token, direcao);
    }

    @Override
    public EstadoJogo obterEstadoDoJogo() throws RemoteException {
        return partida.obterEstado();
    }

    @Override
    public void heartbeat(int jogadorId, String token) throws RemoteException, JogadorInvalidoException {
        partida.heartbeat(jogadorId, token);
    }

    @Override
    public void solicitarRevanche(int jogadorId, String token) throws RemoteException, JogadorInvalidoException {
        partida.solicitarRevanche(jogadorId, token);
    }
}
