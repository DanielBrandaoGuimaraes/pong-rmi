package pong.server;

import pong.common.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import static pong.common.Config.*;

/**
 * Regras e estado da partida. Esta classe é a ÚNICA dona do estado do jogo.
 *
 * ===== Modelo de concorrência =====
 * Três tipos de threads acessam esta classe ao mesmo tempo:
 *   (a) threads do RMI (uma por chamada remota em andamento): conectar, enviarJogada, ...
 *   (b) a thread do "game loop" (1 thread, 60 ticks/s): fisica, fases, timeouts
 *   (c) threads do RMI lendo o estado: obterEstadoDoJogo()
 *
 * - Todo estado mutável fica protegido por UM único ReentrantLock ('lock').
 *   Um lock só => impossível deadlock por ordem de aquisição; seções críticas são curtas.
 * - Leituras (c) NÃO pegam o lock: leem o campo volatile 'snapshot', que aponta para um
 *   objeto EstadoJogo IMUTÁVEL, publicado ao final de cada mutação (padrão copy-on-write).
 *   Assim nenhum cliente enxerga um estado "pela metade" e leituras não atrasam o game loop.
 * - Toda validação (token, direção, vaga) é feita dentro do lock => check-then-act atômico
 *   (ex.: dois clientes disputando a última vaga nunca recebem o mesmo id).
 */
public class PartidaPong {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final double DT = 1.0 / TICKS_POR_SEGUNDO;

    private final ReentrantLock lock = new ReentrantLock();
    private final long timeoutNs;
    private final Random rnd = new Random();

    // ---- Estado protegido por 'lock' (índices 1 e 2 = jogadores; 0 não usado) ----
    private Fase fase = Fase.AGUARDANDO_JOGADORES;
    private final String[] nome = new String[3];
    private final String[] token = new String[3];
    private final int[] direcao = new int[3];
    private final long[] ultimoContatoNs = new long[3];
    private final boolean[] revanche = new boolean[3];
    private final double[] raqueteY = new double[3];
    private final int[] placar = new int[3];
    private double bolaX, bolaY, bolaVx, bolaVy, velBola;
    private double temporizador;
    private int alvoSaque = 1;      // jogador para quem o próximo saque vai
    private int vencedor = 0;
    private String mensagem = "";
    private long versao = 0;

    // ---- Publicado para leitura sem lock ----
    private volatile EstadoJogo snapshot;

    private ScheduledExecutorService loop;

    public PartidaPong(long timeoutMs) {
        this.timeoutNs = timeoutMs * 1_000_000L;
        lock.lock();
        try {
            raqueteY[1] = raqueteY[2] = (ALTURA - RAQUETE_ALTURA) / 2.0;
            resetarBola();
            publicar();
        } finally {
            lock.unlock();
        }
    }

    // ======================================================================
    //  Ciclo de vida do game loop
    // ======================================================================

    public void iniciar() {
        loop = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "game-loop");
            t.setDaemon(true);
            return t;
        });
        long periodoNs = 1_000_000_000L / TICKS_POR_SEGUNDO;
        // try/catch: uma exceção não tratada CANCELARIA silenciosamente o agendamento.
        loop.scheduleAtFixedRate(() -> {
            try {
                tick();
            } catch (Throwable t) {
                log("ERRO no game loop: " + t);
            }
        }, 0, periodoNs, TimeUnit.NANOSECONDS);
    }

    public void parar() {
        if (loop != null) loop.shutdownNow();
    }

    // ======================================================================
    //  Operações chamadas pelas threads RMI
    // ======================================================================

    public ConexaoInfo conectar(String nomeBruto) throws JogoCheioException, JogadaInvalidaException {
        String n = validarNome(nomeBruto);
        lock.lock();
        try {
            int id = nome[1] == null ? 1 : (nome[2] == null ? 2 : 0);
            if (id == 0) throw new JogoCheioException();

            nome[id] = n;
            token[id] = UUID.randomUUID().toString();
            direcao[id] = 0;
            revanche[id] = false;
            ultimoContatoNs[id] = System.nanoTime();

            log("Jogador " + id + " conectou: " + n);
            if (fase == Fase.AGUARDANDO_JOGADORES && nome[1] != null && nome[2] != null) {
                iniciarPartida();
            }
            publicar();
            return new ConexaoInfo(id, token[id]);
        } finally {
            lock.unlock();
        }
    }

    public void desconectar(int id, String tok) {
        lock.lock();
        try {
            if (autenticado(id, tok)) {
                removerJogador(id, "saiu voluntariamente");
                publicar();
            }
        } finally {
            lock.unlock();
        }
    }

    public void registrarJogada(int id, String tok, int dir) throws JogadorInvalidoException, JogadaInvalidaException {
        if (dir < -1 || dir > 1) {
            throw new JogadaInvalidaException("Direção inválida: " + dir + " (use -1, 0 ou 1).");
        }
        lock.lock();
        try {
            if (!autenticado(id, tok)) throw new JogadorInvalidoException();
            direcao[id] = dir;
            ultimoContatoNs[id] = System.nanoTime();
        } finally {
            lock.unlock();
        }
    }

    public void heartbeat(int id, String tok) throws JogadorInvalidoException {
        lock.lock();
        try {
            if (!autenticado(id, tok)) throw new JogadorInvalidoException();
            ultimoContatoNs[id] = System.nanoTime();
        } finally {
            lock.unlock();
        }
    }

    public void solicitarRevanche(int id, String tok) throws JogadorInvalidoException {
        lock.lock();
        try {
            if (!autenticado(id, tok)) throw new JogadorInvalidoException();
            ultimoContatoNs[id] = System.nanoTime();
            if (fase != Fase.FIM) return; // só faz sentido ao fim da partida
            revanche[id] = true;
            if (nome[1] != null && nome[2] != null) {
                if (revanche[1] && revanche[2]) iniciarPartida();
            } else {
                // oponente já saiu: volta a aguardar um novo adversário
                zerarPlacar();
                fase = Fase.AGUARDANDO_JOGADORES;
                vencedor = 0;
                mensagem = "";
                revanche[1] = revanche[2] = false;
            }
            publicar();
        } finally {
            lock.unlock();
        }
    }

    /** Leitura SEM lock: devolve o último snapshot imutável. */
    public EstadoJogo obterEstado() {
        return snapshot;
    }

    // ======================================================================
    //  Game loop (thread única)
    // ======================================================================

    void tick() {
        lock.lock();
        try {
            long agora = System.nanoTime();
            boolean mudou = false;

            // 1) Detecção de desconexão por inatividade (queda de rede / cliente travado)
            for (int id = 1; id <= 2; id++) {
                if (nome[id] != null && agora - ultimoContatoNs[id] > timeoutNs) {
                    removerJogador(id, "timeout (sem sinal de vida)");
                    mudou = true;
                }
            }

            // 2) Movimento das raquetes (velocidade fixa decidida pelo servidor)
            for (int id = 1; id <= 2; id++) {
                if (nome[id] != null && direcao[id] != 0) {
                    double antes = raqueteY[id];
                    raqueteY[id] = clamp(antes + direcao[id] * RAQUETE_VELOCIDADE * DT, 0, ALTURA - RAQUETE_ALTURA);
                    if (raqueteY[id] != antes) mudou = true;
                }
            }

            // 3) Máquina de estados
            switch (fase) {
                case CONTAGEM -> {
                    temporizador -= DT;
                    if (temporizador <= 0) { fase = Fase.JOGANDO; sacar(); }
                    mudou = true;
                }
                case JOGANDO -> { moverBola(); mudou = true; }
                case PAUSA_PONTO -> {
                    temporizador -= DT;
                    if (temporizador <= 0) { fase = Fase.JOGANDO; sacar(); }
                    mudou = true;
                }
                default -> { /* AGUARDANDO_JOGADORES e FIM: nada a simular */ }
            }

            if (mudou) publicar();
        } finally {
            lock.unlock();
        }
    }

    // ======================================================================
    //  Regras (sempre chamadas com o lock adquirido)
    // ======================================================================

    private void iniciarPartida() {
        zerarPlacar();
        vencedor = 0;
        mensagem = "";
        revanche[1] = revanche[2] = false;
        raqueteY[1] = raqueteY[2] = (ALTURA - RAQUETE_ALTURA) / 2.0;
        alvoSaque = rnd.nextBoolean() ? 1 : 2;
        resetarBola();
        fase = Fase.CONTAGEM;
        temporizador = CONTAGEM_INICIAL_S;
        log("Partida iniciada: " + nome[1] + " x " + nome[2]);
    }

    private void zerarPlacar() { placar[1] = placar[2] = 0; }

    private void resetarBola() {
        bolaX = LARGURA / 2.0;
        bolaY = ALTURA / 2.0;
        bolaVx = bolaVy = 0;
        velBola = BOLA_VELOCIDADE_INICIAL;
    }

    private void sacar() {
        double ang = Math.toRadians((rnd.nextDouble() * 2 - 1) * 25);
        double sentido = (alvoSaque == 2) ? 1 : -1;
        bolaVx = sentido * velBola * Math.cos(ang);
        bolaVy = velBola * Math.sin(ang);
    }

    private void moverBola() {
        final double r = BOLA_RAIO;
        bolaX += bolaVx * DT;
        bolaY += bolaVy * DT;

        // paredes superior/inferior
        if (bolaY - r < 0) { bolaY = r; bolaVy = Math.abs(bolaVy); }
        else if (bolaY + r > ALTURA) { bolaY = ALTURA - r; bolaVy = -Math.abs(bolaVy); }

        // raquete do jogador 1 (esquerda)
        double face1 = RAQUETE_MARGEM + RAQUETE_LARGURA;
        if (bolaVx < 0 && bolaX - r <= face1 && bolaX + r >= RAQUETE_MARGEM && tocaRaquete(1)) {
            rebater(1, face1 + r);
        }
        // raquete do jogador 2 (direita)
        double face2 = LARGURA - RAQUETE_MARGEM - RAQUETE_LARGURA;
        if (bolaVx > 0 && bolaX + r >= face2 && bolaX - r <= LARGURA - RAQUETE_MARGEM && tocaRaquete(2)) {
            rebater(2, face2 - r);
        }

        // gols
        if (bolaX + r < 0) pontuar(2);
        else if (bolaX - r > LARGURA) pontuar(1);
    }

    private boolean tocaRaquete(int p) {
        return bolaY + BOLA_RAIO >= raqueteY[p] && bolaY - BOLA_RAIO <= raqueteY[p] + RAQUETE_ALTURA;
    }

    private void rebater(int p, double novoX) {
        bolaX = novoX;
        double rel = clamp((bolaY - (raqueteY[p] + RAQUETE_ALTURA / 2.0)) / (RAQUETE_ALTURA / 2.0), -1, 1);
        double ang = Math.toRadians(rel * ANGULO_MAXIMO_GRAUS);
        velBola = Math.min(velBola * BOLA_ACELERACAO, BOLA_VELOCIDADE_MAXIMA);
        double sentido = (p == 1) ? 1 : -1;
        bolaVx = sentido * velBola * Math.cos(ang);
        bolaVy = velBola * Math.sin(ang);
    }

    private void pontuar(int p) {
        placar[p]++;
        resetarBola();
        log("Ponto para " + nome[p] + "  [" + placar[1] + " x " + placar[2] + "]");
        if (placar[p] >= PONTOS_VITORIA) {
            fase = Fase.FIM;
            vencedor = p;
            mensagem = "";
            revanche[1] = revanche[2] = false;
            log("FIM: vitória de " + nome[p]);
        } else {
            fase = Fase.PAUSA_PONTO;
            temporizador = PAUSA_APOS_PONTO_S;
            alvoSaque = 3 - p; // quem sofreu o ponto recebe o saque
        }
    }

    /** Remove um jogador e ajusta a máquina de estados. Chamado com o lock adquirido. */
    private void removerJogador(int id, String motivo) {
        int outro = 3 - id;
        log("Jogador " + id + " (" + nome[id] + ") removido: " + motivo);
        nome[id] = null;
        token[id] = null;
        direcao[id] = 0;
        revanche[id] = false;

        switch (fase) {
            case CONTAGEM -> {
                fase = Fase.AGUARDANDO_JOGADORES;
                zerarPlacar();
                resetarBola();
                mensagem = "O oponente saiu.";
            }
            case JOGANDO, PAUSA_PONTO -> {
                if (nome[outro] != null) {
                    fase = Fase.FIM;
                    vencedor = outro;
                    mensagem = "W.O.: o oponente desconectou.";
                    resetarBola();
                    revanche[1] = revanche[2] = false;
                } else {
                    fase = Fase.AGUARDANDO_JOGADORES;
                    zerarPlacar();
                }
            }
            case FIM -> revanche[outro] = false;
            default -> { }
        }
    }

    private boolean autenticado(int id, String tok) {
        if (id < 1 || id > 2 || tok == null || token[id] == null) return false;
        // comparação em tempo constante (evita ataque de temporização)
        return MessageDigest.isEqual(token[id].getBytes(StandardCharsets.UTF_8), tok.getBytes(StandardCharsets.UTF_8));
    }

    private static String validarNome(String n) throws JogadaInvalidaException {
        if (n == null) throw new JogadaInvalidaException("Nome não informado.");
        String limpo = n.trim().replaceAll("\\p{Cntrl}", "");
        if (limpo.isEmpty()) throw new JogadaInvalidaException("Nome não pode ser vazio.");
        return limpo.length() > TAMANHO_MAX_NOME ? limpo.substring(0, TAMANHO_MAX_NOME) : limpo;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Cria e publica um novo snapshot imutável. Chamado com o lock adquirido. */
    private void publicar() {
        versao++;
        int cont = (fase == Fase.CONTAGEM) ? (int) Math.ceil(Math.max(0, temporizador)) : 0;
        snapshot = new EstadoJogo(versao, fase, bolaX, bolaY, bolaVx, bolaVy,
                raqueteY[1], raqueteY[2], placar[1], placar[2], nome[1], nome[2],
                cont, vencedor, mensagem, revanche[1], revanche[2]);
    }

    static void log(String msg) {
        System.out.println("[" + LocalTime.now().format(HORA) + "] " + msg);
    }
}
