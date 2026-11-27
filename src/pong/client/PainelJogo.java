package pong.client;

import pong.common.*;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

import static pong.common.Config.*;

/**
 * Tela do jogo. Só DESENHA o último estado recebido do servidor e traduz teclas
 * em "direção" (-1/0/+1). Nenhuma regra do jogo roda aqui.
 */
public class PainelJogo extends JPanel {

    private static final Color FUNDO = new Color(0x0B1020);
    private static final Color QUADRA = new Color(0x10172E);
    private static final Color LINHA = new Color(0x2A3566);
    private static final Color MINHA = new Color(0x2DD4BF);
    private static final Color ADVERSARIO = new Color(0xFB7185);
    private static final Color TEXTO = new Color(0xE6EAF5);
    private static final Color TEXTO_SUAVE = new Color(0x8F9ABB);

    private final ConexaoRemota con;
    private final int meuId;
    private boolean subindo, descendo;
    private int ultimaDirecao = 0;

    private final JButton btnRevanche = new JButton("Jogar novamente");
    private final JButton btnSair = new JButton("Sair");
    private final JLabel lblInfo = new JLabel();
    private final Quadra quadra = new Quadra();
    private final Timer timer;

    public PainelJogo(ConexaoRemota con, Runnable aoSair) {
        this.con = con;
        this.meuId = con.jogadorId;
        setLayout(new BorderLayout());
        setBackground(FUNDO);
        add(quadra, BorderLayout.CENTER);

        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setBackground(new Color(0x131A33));
        barra.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        lblInfo.setForeground(TEXTO_SUAVE);
        lblInfo.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botoes.setOpaque(false);
        for (JButton b : new JButton[]{btnRevanche, btnSair}) { b.setFocusable(false); botoes.add(b); }
        btnRevanche.setVisible(false);
        barra.add(lblInfo, BorderLayout.CENTER);
        barra.add(botoes, BorderLayout.EAST);
        add(barra, BorderLayout.SOUTH);

        btnRevanche.addActionListener(e -> { btnRevanche.setEnabled(false); con.solicitarRevanche(); });
        btnSair.addActionListener(e -> aoSair.run());

        configurarTeclas();

        // repinta ~60 fps; o estado vem da thread de polling (volátil)
        timer = new Timer(16, e -> { atualizarBarra(); quadra.repaint(); });
        timer.start();
    }

    public void parar() { timer.stop(); }

    // ---------------------------------------------------------------- teclado
    private void configurarTeclas() {
        bind("pressed W", () -> mudar(true, null));   bind("released W", () -> mudar(false, null));
        bind("pressed UP", () -> mudar(true, null));  bind("released UP", () -> mudar(false, null));
        bind("pressed S", () -> mudar(null, true));   bind("released S", () -> mudar(null, false));
        bind("pressed DOWN", () -> mudar(null, true)); bind("released DOWN", () -> mudar(null, false));
        bind("pressed SPACE", () -> { if (btnRevanche.isVisible() && btnRevanche.isEnabled()) btnRevanche.doClick(); });
    }

    private int contador = 0;
    private void bind(String tecla, Runnable acao) {
        String nome = "acao" + (contador++);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(tecla), nome);
        getActionMap().put(nome, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { acao.run(); }
        });
    }

    private void mudar(Boolean sobe, Boolean desce) {
        if (sobe != null) subindo = sobe;
        if (desce != null) descendo = desce;
        int dir = (descendo ? 1 : 0) - (subindo ? 1 : 0);
        if (dir != ultimaDirecao) {          // só envia quando muda (ignora auto-repeat do teclado)
            ultimaDirecao = dir;
            con.enviarDirecao(dir);
        }
    }

    // ---------------------------------------------------------------- barra inferior
    private void atualizarBarra() {
        EstadoJogo e = con.estado();
        lblInfo.setText("Mover: W/S ou ↑/↓   •   Você é o Jogador " + meuId
                + (meuId == 1 ? " (esquerda)" : " (direita)") + "   •   Latência: " + con.latenciaMs() + " ms");
        boolean fim = e != null && e.fase == Fase.FIM;
        btnRevanche.setVisible(fim);
        if (fim) {
            boolean jaPedi = meuId == 1 ? e.revanche1 : e.revanche2;
            btnRevanche.setText(jaPedi ? "Aguardando adversário…" : "Jogar novamente (espaço)");
            btnRevanche.setEnabled(!jaPedi);
        }
    }

    // ---------------------------------------------------------------- desenho
    private class Quadra extends JComponent {
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(FUNDO);
            g.fillRect(0, 0, getWidth(), getHeight());

            double esc = Math.min(getWidth() / (double) LARGURA, getHeight() / (double) ALTURA);
            g.translate((getWidth() - LARGURA * esc) / 2, (getHeight() - ALTURA * esc) / 2);
            g.scale(esc, esc);
            g.setClip(0, 0, LARGURA, ALTURA);

            g.setColor(QUADRA);
            g.fillRect(0, 0, LARGURA, ALTURA);

            EstadoJogo e = con.estado();
            if (e == null) { texto(g, "Sincronizando…", 26, ALTURA / 2 + 8, TEXTO_SUAVE, true); g.dispose(); return; }

            // linha central tracejada
            g.setColor(LINHA);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{12f, 12f}, 0f));
            g.drawLine(LARGURA / 2, 0, LARGURA / 2, ALTURA);
            g.setStroke(new BasicStroke(1f));

            // placar e nomes
            g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 64));
            g.setColor(new Color(0xFFFFFF, false));
            desenharCentrado(g, String.valueOf(e.placar1), LARGURA / 4, 80, cor(1));
            desenharCentrado(g, String.valueOf(e.placar2), 3 * LARGURA / 4, 80, cor(2));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
            desenharCentrado(g, rotuloJogador(1, e.nome1), LARGURA / 4, 108, TEXTO_SUAVE);
            desenharCentrado(g, rotuloJogador(2, e.nome2), 3 * LARGURA / 4, 108, TEXTO_SUAVE);

            // raquetes
            raquete(g, RAQUETE_MARGEM, e.raquete1Y, e.nome1 != null, cor(1));
            raquete(g, LARGURA - RAQUETE_MARGEM - RAQUETE_LARGURA, e.raquete2Y, e.nome2 != null, cor(2));

            // bola (com extrapolação curta entre duas leituras do servidor)
            if (e.fase == Fase.JOGANDO || e.fase == Fase.CONTAGEM || e.fase == Fase.PAUSA_PONTO) {
                double dt = Math.min((System.nanoTime() - con.recebidoEmNs()) / 1e9, 0.06);
                double bx = e.bolaX, by = e.bolaY;
                if (e.fase == Fase.JOGANDO) {
                    bx += e.bolaVx * dt;
                    by = Math.max(BOLA_RAIO, Math.min(ALTURA - BOLA_RAIO, by + e.bolaVy * dt));
                }
                g.setColor(new Color(255, 255, 255, 40));
                g.fill(new Ellipse2D.Double(bx - BOLA_RAIO * 1.9, by - BOLA_RAIO * 1.9, BOLA_RAIO * 3.8, BOLA_RAIO * 3.8));
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Double(bx - BOLA_RAIO, by - BOLA_RAIO, BOLA_RAIO * 2, BOLA_RAIO * 2));
            }

            desenharSobreposicao(g, e);
            g.dispose();
        }

        private void desenharSobreposicao(Graphics2D g, EstadoJogo e) {
            switch (e.fase) {
                case AGUARDANDO_JOGADORES -> {
                    fundoTexto(g);
                    texto(g, "Aguardando oponente…", 30, ALTURA / 2 - 4, TEXTO, true);
                    texto(g, e.mensagem == null || e.mensagem.isEmpty()
                            ? "Peça para o outro jogador conectar neste servidor" : e.mensagem, 15, ALTURA / 2 + 28, TEXTO_SUAVE, false);
                }
                case CONTAGEM -> {
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 120));
                    desenharCentrado(g, String.valueOf(Math.max(1, e.contagem)), LARGURA / 2, ALTURA / 2 + 130, new Color(255, 255, 255, 210));
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
                    desenharCentrado(g, "Prepare-se, " + con.nome + "!", LARGURA / 2, ALTURA - 30, TEXTO_SUAVE);
                }
                case FIM -> {
                    fundoTexto(g);
                    boolean ganhei = e.vencedor == meuId;
                    texto(g, ganhei ? "VOCÊ VENCEU!" : "VOCÊ PERDEU", 44, ALTURA / 2 - 6, ganhei ? MINHA : ADVERSARIO, true);
                    String sub = (e.mensagem != null && !e.mensagem.isEmpty())
                            ? e.mensagem : "Placar final: " + e.placar1 + " × " + e.placar2;
                    texto(g, sub, 16, ALTURA / 2 + 28, TEXTO, false);
                }
                default -> { }
            }
        }

        private void fundoTexto(Graphics2D g) {
            g.setColor(new Color(11, 16, 32, 200));
            g.fill(new RoundRectangle2D.Double(150, ALTURA / 2 - 70, LARGURA - 300, 130, 24, 24));
        }
    }

    private Color cor(int jogador) { return jogador == meuId ? MINHA : ADVERSARIO; }

    private String rotuloJogador(int id, String nome) {
        if (nome == null) return "—";
        return id == meuId ? nome + " (você)" : nome;
    }

    private void raquete(Graphics2D g, double x, double y, boolean presente, Color c) {
        g.setColor(presente ? c : new Color(c.getRed(), c.getGreen(), c.getBlue(), 50));
        g.fill(new RoundRectangle2D.Double(x, y, RAQUETE_LARGURA, RAQUETE_ALTURA, 8, 8));
    }

    private static void desenharCentrado(Graphics2D g, String s, int cx, int baseY, Color c) {
        g.setColor(c);
        int w = g.getFontMetrics().stringWidth(s);
        g.drawString(s, cx - w / 2, baseY);
    }

    private static void texto(Graphics2D g, String s, int tam, int baseY, Color c, boolean negrito) {
        g.setFont(new Font(Font.SANS_SERIF, negrito ? Font.BOLD : Font.PLAIN, tam));
        desenharCentrado(g, s, LARGURA / 2, baseY, c);
    }
}
