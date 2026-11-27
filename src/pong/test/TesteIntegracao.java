package pong.test;

import pong.common.*;
import pong.server.PartidaPong;
import pong.server.PongServiceImpl;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static pong.common.Config.*;

/**
 * Testes de integração do backend, usando RMI REAL (registry + stubs) em localhost.
 * Execução:  java -cp out pong.test.TesteIntegracao      (retorna código != 0 se algum teste falhar)
 */
public class TesteIntegracao {

    static int ok = 0, falhas = 0;
    static int proximaPorta = 12000;

    // ---------- infraestrutura mínima de teste ----------
    static void check(boolean cond, String desc) {
        if (cond) { ok++; System.out.println("   [OK]    " + desc); }
        else      { falhas++; System.out.println("   [FALHA] " + desc); }
    }

    static boolean esperar(BooleanSupplier c, long ms) throws InterruptedException {
        long fim = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < fim) {
            if (c.getAsBoolean()) return true;
            Thread.sleep(10);
        }
        return c.getAsBoolean();
    }

    static class Servidor implements AutoCloseable {
        final PartidaPong partida;
        final PongServiceImpl impl;
        final Registry registry;
        final PongService stub;

        Servidor(long timeoutMs) throws Exception {
            int porta = proximaPorta; proximaPorta += 2;
            partida = new PartidaPong(timeoutMs);
            impl = new PongServiceImpl(partida, porta + 1);
            registry = LocateRegistry.createRegistry(porta);
            registry.rebind(NOME_SERVICO, impl);
            partida.iniciar();
            stub = (PongService) LocateRegistry.getRegistry("127.0.0.1", porta).lookup(NOME_SERVICO);
        }

        @Override public void close() throws Exception {
            partida.parar();
            UnicastRemoteObject.unexportObject(impl, true);
            UnicastRemoteObject.unexportObject(registry, true);
        }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.rmi.server.hostname", "127.0.0.1");

        testeConexaoEValidacao();
        testeDisputaPelaVagaConcorrente();
        testeStressConcorrente();
        testeDesconexaoVoluntaria();
        testeTimeoutPorInatividade();
        testePartidaCompletaERevanche();

        System.out.println("\n==== RESULTADO: " + ok + " verificações OK, " + falhas + " falhas ====");
        System.exit(falhas == 0 ? 0 : 1);
    }

    // ---------- 1. Conexão, vagas e validação de parâmetros ----------
    static void testeConexaoEValidacao() throws Exception {
        System.out.println("\n[T1] Conexão, vagas e validação de entrada");
        try (Servidor s = new Servidor(TIMEOUT_JOGADOR_MS)) {
            ConexaoInfo a = s.stub.conectarJogador("Ana");
            ConexaoInfo b = s.stub.conectarJogador("Bruno");
            check(a.jogadorId == 1 && b.jogadorId == 2, "primeiro jogador recebe id 1 e o segundo id 2");
            check(!a.token.equals(b.token), "tokens distintos");

            try { s.stub.conectarJogador("Carlos"); check(false, "3º jogador deveria ser recusado"); }
            catch (JogoCheioException e) { check(true, "3º jogador recusado com JogoCheioException"); }

            try { s.stub.enviarJogada(1, "token-falso", 1); check(false, "token falso aceito"); }
            catch (JogadorInvalidoException e) { check(true, "token falso recusado (JogadorInvalidoException)"); }

            try { s.stub.enviarJogada(2, a.token, 1); check(false, "token de outro jogador aceito"); }
            catch (JogadorInvalidoException e) { check(true, "token de outro jogador recusado"); }

            try { s.stub.enviarJogada(1, a.token, 7); check(false, "direção 7 aceita"); }
            catch (JogadaInvalidaException e) { check(true, "direção fora de {-1,0,1} recusada (JogadaInvalidaException)"); }

            EstadoJogo est = s.stub.obterEstadoDoJogo();
            check(est.fase == Fase.CONTAGEM, "com 2 jogadores a fase passa para CONTAGEM");
            check("Ana".equals(est.nome1) && "Bruno".equals(est.nome2), "nomes propagados no estado");

            try (Servidor s2 = new Servidor(TIMEOUT_JOGADOR_MS)) {
                try { s2.stub.conectarJogador("   "); check(false, "nome vazio aceito"); }
                catch (JogadaInvalidaException e) { check(true, "nome vazio recusado"); }
                ConexaoInfo c = s2.stub.conectarJogador("NomeGigantissimoQueExcedeOLimite");
                check(s2.stub.obterEstadoDoJogo().nome1.length() == TAMANHO_MAX_NOME, "nome truncado em " + TAMANHO_MAX_NOME + " caracteres");
                check(c.jogadorId == 1, "servidor 2 independente");
            }
        }
    }

    // ---------- 2. Race condition clássica: N clientes disputando 2 vagas ----------
    static void testeDisputaPelaVagaConcorrente() throws Exception {
        System.out.println("\n[T2] 24 clientes disputando 2 vagas ao mesmo tempo");
        try (Servidor s = new Servidor(TIMEOUT_JOGADOR_MS)) {
            int n = 24;
            ExecutorService pool = Executors.newFixedThreadPool(n);
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<Integer>> fs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                final int k = i;
                fs.add(pool.submit(() -> {
                    largada.await();
                    try { return s.stub.conectarJogador("J" + k).jogadorId; }
                    catch (JogoCheioException e) { return 0; }
                }));
            }
            largada.countDown();
            int aceitos = 0; boolean id1 = false, id2 = false, duplicado = false;
            for (Future<Integer> f : fs) {
                int id = f.get(20, TimeUnit.SECONDS);
                if (id != 0) {
                    aceitos++;
                    if (id == 1) { if (id1) duplicado = true; id1 = true; }
                    if (id == 2) { if (id2) duplicado = true; id2 = true; }
                }
            }
            pool.shutdown();
            check(aceitos == 2, "exatamente 2 conexões aceitas (aceitas=" + aceitos + ")");
            check(id1 && id2 && !duplicado, "ids 1 e 2 atribuídos uma única vez cada");
        }
    }

    // ---------- 3. Stress: muitas chamadas simultâneas, invariantes do estado ----------
    static void testeStressConcorrente() throws Exception {
        System.out.println("\n[T3] Stress: escritas e leituras simultâneas (6 s), verificando invariantes");
        try (Servidor s = new Servidor(TIMEOUT_JOGADOR_MS)) {
            ConexaoInfo a = s.stub.conectarJogador("A");
            ConexaoInfo b = s.stub.conectarJogador("B");

            AtomicInteger violacoes = new AtomicInteger();
            AtomicInteger erros = new AtomicInteger();
            AtomicLong chamadas = new AtomicLong();
            AtomicLong maiorVersao = new AtomicLong();
            long fim = System.currentTimeMillis() + 6000;
            List<Thread> ts = new ArrayList<>();

            // 4 escritores (2 por jogador) mandando direções aleatórias sem parar
            for (int i = 0; i < 4; i++) {
                final ConexaoInfo c = (i % 2 == 0) ? a : b;
                Thread t = new Thread(() -> {
                    ThreadLocalRandom r = ThreadLocalRandom.current();
                    while (System.currentTimeMillis() < fim) {
                        try { s.stub.enviarJogada(c.jogadorId, c.token, r.nextInt(-1, 2)); chamadas.incrementAndGet(); }
                        catch (Exception e) { erros.incrementAndGet(); }
                    }
                });
                ts.add(t);
            }
            // 4 leitores verificando invariantes
            for (int i = 0; i < 4; i++) {
                Thread t = new Thread(() -> {
                    long versaoAnterior = 0; int p1Ant = 0, p2Ant = 0;
                    while (System.currentTimeMillis() < fim) {
                        try {
                            EstadoJogo e = s.stub.obterEstadoDoJogo();
                            chamadas.incrementAndGet();
                            boolean ruim = false;
                            if (e.raquete1Y < 0 || e.raquete1Y > ALTURA - RAQUETE_ALTURA) ruim = true;
                            if (e.raquete2Y < 0 || e.raquete2Y > ALTURA - RAQUETE_ALTURA) ruim = true;
                            if (e.bolaY < BOLA_RAIO - 1e-6 || e.bolaY > ALTURA - BOLA_RAIO + 1e-6) ruim = true;
                            if (e.placar1 > PONTOS_VITORIA || e.placar2 > PONTOS_VITORIA) ruim = true;
                            if (e.versao < versaoAnterior) ruim = true;          // versão nunca regride
                            if (e.placar1 < p1Ant || e.placar2 < p2Ant) ruim = true; // placar nunca regride
                            if (e.fase == Fase.FIM && e.vencedor == 0) ruim = true;
                            if (ruim) violacoes.incrementAndGet();
                            versaoAnterior = e.versao; p1Ant = e.placar1; p2Ant = e.placar2;
                            maiorVersao.accumulateAndGet(e.versao, Math::max);
                        } catch (Exception ex) { erros.incrementAndGet(); }
                    }
                });
                ts.add(t);
            }
            // heartbeat para ninguém cair por timeout durante o teste
            ts.forEach(Thread::start);
            for (Thread t : ts) t.join();

            check(erros.get() == 0, "nenhuma exceção em " + chamadas.get() + " chamadas remotas concorrentes");
            check(violacoes.get() == 0, "nenhuma violação de invariante (raquete/bola nos limites, placar e versão monotônicos)");
            check(maiorVersao.get() > 100, "game loop seguiu avançando durante o stress (versão=" + maiorVersao.get() + ")");
        }
    }

    // ---------- 4. Desconexão voluntária => W.O. ----------
    static void testeDesconexaoVoluntaria() throws Exception {
        System.out.println("\n[T4] Desconexão durante a partida (W.O.)");
        try (Servidor s = new Servidor(TIMEOUT_JOGADOR_MS)) {
            ConexaoInfo a = s.stub.conectarJogador("Ana");
            ConexaoInfo b = s.stub.conectarJogador("Bruno");
            check(esperar(() -> rmi(s).fase == Fase.JOGANDO, 6000), "partida chega à fase JOGANDO após a contagem");
            s.stub.desconectarJogador(b.jogadorId, b.token);
            EstadoJogo e = s.stub.obterEstadoDoJogo();
            check(e.fase == Fase.FIM && e.vencedor == 1, "saída do jogador 2 => FIM com vitória do jogador 1 (W.O.)");
            check(e.nome2 == null, "vaga do jogador 2 liberada");
            try { s.stub.enviarJogada(b.jogadorId, b.token, 1); check(false, "token de quem saiu ainda vale"); }
            catch (JogadorInvalidoException ex) { check(true, "token de quem saiu deixa de valer"); }
            // Ana pede revanche sozinha => volta a aguardar
            s.stub.solicitarRevanche(a.jogadorId, a.token);
            check(s.stub.obterEstadoDoJogo().fase == Fase.AGUARDANDO_JOGADORES, "revanche sem oponente => AGUARDANDO_JOGADORES");
            s.stub.conectarJogador("Carla");
            check(s.stub.obterEstadoDoJogo().fase == Fase.CONTAGEM, "novo oponente entra e nova partida inicia");
        }
    }

    // ---------- 5. Queda de rede simulada: cliente some sem avisar ----------
    static void testeTimeoutPorInatividade() throws Exception {
        System.out.println("\n[T5] Cliente some sem avisar (timeout de 1,2 s)");
        try (Servidor s = new Servidor(1200)) {
            ConexaoInfo a = s.stub.conectarJogador("Ana");
            ConexaoInfo b = s.stub.conectarJogador("Bruno");
            ScheduledExecutorService hb = Executors.newScheduledThreadPool(2);
            hb.scheduleAtFixedRate(() -> { try { s.stub.heartbeat(a.jogadorId, a.token); } catch (Exception ignored) { } },
                    0, 200, TimeUnit.MILLISECONDS);
            ScheduledFuture<?> hbB = hb.scheduleAtFixedRate(() -> { try { s.stub.heartbeat(b.jogadorId, b.token); } catch (Exception ignored) { } },
                    0, 200, TimeUnit.MILLISECONDS);
            // ambos vivos durante a contagem; só depois Bruno "cai" sem avisar
            check(esperar(() -> rmi(s).fase == Fase.JOGANDO, 6000), "com ambos enviando heartbeat, a partida começa normalmente");
            hbB.cancel(false);
            boolean caiu = esperar(() -> rmi(s).nome2 == null, 4000);
            check(caiu, "servidor removeu o jogador inativo");
            EstadoJogo e = s.stub.obterEstadoDoJogo();
            check(e.nome1 != null, "jogador ativo permaneceu conectado");
            check(e.fase == Fase.FIM && e.vencedor == 1, "jogador ativo vence por W.O. (fase=" + e.fase + ", vencedor=" + e.vencedor + ")");
            try { s.stub.enviarJogada(b.jogadorId, b.token, 0); check(false, "jogador expirado ainda aceito"); }
            catch (JogadorInvalidoException ex) { check(true, "jogador expirado recebe JogadorInvalidoException"); }
            hb.shutdownNow();
        }

        System.out.println("   (variante) cliente some ainda na contagem => volta a aguardar, sem W.O.");
        try (Servidor s = new Servidor(1200)) {
            ConexaoInfo a = s.stub.conectarJogador("Ana");
            s.stub.conectarJogador("Bruno");
            ScheduledExecutorService hb = Executors.newSingleThreadScheduledExecutor();
            hb.scheduleAtFixedRate(() -> { try { s.stub.heartbeat(a.jogadorId, a.token); } catch (Exception ignored) { } },
                    0, 200, TimeUnit.MILLISECONDS);
            check(esperar(() -> rmi(s).fase == Fase.AGUARDANDO_JOGADORES, 3000), "queda antes do saque => AGUARDANDO_JOGADORES");
            check(s.stub.obterEstadoDoJogo().vencedor == 0, "nenhum vencedor declarado");
            hb.shutdownNow();
        }
    }

    // ---------- 6. Partida completa entre bots + revanche ----------
    static void testePartidaCompletaERevanche() throws Exception {
        System.out.println("\n[T6] Partida completa: bot que acompanha a bola x jogador parado (pode levar ~1 min)");
        try (Servidor s = new Servidor(TIMEOUT_JOGADOR_MS)) {
            ConexaoInfo a = s.stub.conectarJogador("Bot");
            ConexaoInfo b = s.stub.conectarJogador("Parado");

            Thread bot = new Thread(() -> {
                int ultima = 99;
                try {
                    while (true) {
                        EstadoJogo e = s.stub.obterEstadoDoJogo();
                        if (e.fase == Fase.FIM) break;
                        double centro = e.raquete1Y + RAQUETE_ALTURA / 2.0;
                        int dir = Math.abs(centro - e.bolaY) < 6 ? 0 : (e.bolaY > centro ? 1 : -1);
                        if (dir != ultima) { s.stub.enviarJogada(a.jogadorId, a.token, dir); ultima = dir; }
                        Thread.sleep(8);
                    }
                } catch (Exception ex) { System.out.println("bot erro: " + ex); }
            });
            ScheduledExecutorService hb = Executors.newSingleThreadScheduledExecutor();
            hb.scheduleAtFixedRate(() -> {
                try { s.stub.heartbeat(a.jogadorId, a.token); s.stub.heartbeat(b.jogadorId, b.token); } catch (Exception ignored) { }
            }, 0, 1, TimeUnit.SECONDS);
            bot.start();

            boolean terminou = esperar(() -> rmi(s).fase == Fase.FIM, 150_000);
            EstadoJogo e = s.stub.obterEstadoDoJogo();
            check(terminou, "partida terminou (placar final " + e.placar1 + " x " + e.placar2 + ")");
            check(Math.max(e.placar1, e.placar2) == PONTOS_VITORIA, "vencedor atingiu exatamente " + PONTOS_VITORIA + " pontos");
            check(e.vencedor == (e.placar1 > e.placar2 ? 1 : 2), "campo 'vencedor' coerente com o placar");

            s.stub.solicitarRevanche(a.jogadorId, a.token);
            check(s.stub.obterEstadoDoJogo().fase == Fase.FIM, "com só 1 pedido de revanche, continua em FIM");
            s.stub.solicitarRevanche(b.jogadorId, b.token);
            EstadoJogo r = s.stub.obterEstadoDoJogo();
            check(r.fase == Fase.CONTAGEM && r.placar1 == 0 && r.placar2 == 0, "com os 2 pedidos, nova partida (0 x 0) em CONTAGEM");
            hb.shutdownNow();
        }
    }

    static EstadoJogo rmi(Servidor s) {
        try { return s.stub.obterEstadoDoJogo(); } catch (Exception e) { throw new RuntimeException(e); }
    }
}
