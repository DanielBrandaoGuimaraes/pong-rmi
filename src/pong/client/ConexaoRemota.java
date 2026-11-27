package pong.client;

import pong.common.*;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Camada de comunicação do cliente: encapsula o STUB RMI e garante que NENHUMA
 * chamada remota bloqueie a thread da interface gráfica (EDT).
 *
 *  - thread "polling"   : chama obterEstadoDoJogo() continuamente e guarda o último estado;
 *  - thread "heartbeat" : sinal de vida a cada 1 s (o servidor derruba quem some por 5 s);
 *  - executor "envio"   : fila serial para enviarJogada/revanche (preserva a ordem das jogadas).
 */
public class ConexaoRemota {

    public final String nome;
    public final int jogadorId;
    private final String token;
    private final PongService servico;

    private volatile EstadoJogo estado;
    private volatile long recebidoEmNs = System.nanoTime();
    private volatile long latenciaMs;
    private volatile Consumer<String> aoPerderConexao = m -> { };

    private final AtomicBoolean ativo = new AtomicBoolean(true);
    private final ExecutorService envio = Executors.newSingleThreadExecutor(daemon("envio"));
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(daemon("heartbeat"));
    private Thread polling;

    private ConexaoRemota(PongService servico, ConexaoInfo info, String nome) {
        this.servico = servico;
        this.jogadorId = info.jogadorId;
        this.token = info.token;
        this.nome = nome;
    }

    /** Localiza o servidor no RMI Registry e entra na partida. Bloqueante: chamar fora da EDT. */
    public static ConexaoRemota conectar(String host, int porta, String nome) throws Exception {
        Registry registry = LocateRegistry.getRegistry(host, porta);
        PongService servico = (PongService) registry.lookup(Config.NOME_SERVICO);
        ConexaoInfo info = servico.conectarJogador(nome);
        return new ConexaoRemota(servico, info, nome);
    }

    public void iniciar(Consumer<String> aoPerderConexao) {
        this.aoPerderConexao = aoPerderConexao;

        polling = new Thread(this::loopPolling, "polling");
        polling.setDaemon(true);
        polling.start();

        heartbeat.scheduleAtFixedRate(() -> {
            try {
                servico.heartbeat(jogadorId, token);
            } catch (JogadorInvalidoException e) {
                perder("Você foi desconectado pelo servidor (inatividade).");
            } catch (RemoteException ignored) {
                // falhas de rede são tratadas pelo polling
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    private void loopPolling() {
        int falhasSeguidas = 0;
        while (ativo.get()) {
            try {
                long t0 = System.nanoTime();
                EstadoJogo e = servico.obterEstadoDoJogo();
                long t1 = System.nanoTime();
                latenciaMs = (t1 - t0) / 1_000_000;
                estado = e;
                recebidoEmNs = t1;
                falhasSeguidas = 0;
                Thread.sleep(10);
            } catch (RemoteException e) {
                if (++falhasSeguidas >= 5) {
                    perder("Conexão com o servidor perdida.");
                    return;
                }
                try { Thread.sleep(100); } catch (InterruptedException ie) { return; }
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Envia a direção da raquete (-1, 0, +1) sem bloquear quem chamou. */
    public void enviarDirecao(int direcao) {
        envio.execute(() -> {
            try {
                servico.enviarJogada(jogadorId, token, direcao);
            } catch (JogadorInvalidoException e) {
                perder("Você foi desconectado pelo servidor.");
            } catch (RemoteException | JogoException ignored) {
                // RemoteException: o polling detecta a queda; JogoException: jogada descartada
            }
        });
    }

    public void solicitarRevanche() {
        envio.execute(() -> {
            try {
                servico.solicitarRevanche(jogadorId, token);
            } catch (RemoteException | JogadorInvalidoException ignored) { }
        });
    }

    /** Sai da partida (avisa o servidor, se possível) e encerra as threads. */
    public void desconectar() {
        if (ativo.getAndSet(false)) {
            try { servico.desconectarJogador(jogadorId, token); } catch (Exception ignored) { }
            encerrarThreads();
        }
    }

    private void perder(String motivo) {
        if (ativo.getAndSet(false)) {
            encerrarThreads();
            aoPerderConexao.accept(motivo);
        }
    }

    private void encerrarThreads() {
        heartbeat.shutdownNow();
        envio.shutdown();
        if (polling != null) polling.interrupt();
    }

    public EstadoJogo estado()      { return estado; }
    public long recebidoEmNs()      { return recebidoEmNs; }
    public long latenciaMs()        { return latenciaMs; }

    private static java.util.concurrent.ThreadFactory daemon(String nome) {
        return r -> { Thread t = new Thread(r, nome); t.setDaemon(true); return t; };
    }
}
