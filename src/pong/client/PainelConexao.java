package pong.client;

import pong.common.Config;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/** Tela inicial: endereço do servidor, porta e nome do jogador. */
public class PainelConexao extends JPanel {

    static final Color FUNDO = new Color(0x0B1020);
    static final Color CARTAO = new Color(0x131A33);
    static final Color TEXTO = new Color(0xE6EAF5);
    static final Color TEXTO_SUAVE = new Color(0x8F9ABB);
    static final Color DESTAQUE = new Color(0x2DD4BF);
    static final Color ERRO = new Color(0xFB7185);

    private final JTextField campoHost, campoPorta, campoNome;
    private final JButton botao = new JButton("Conectar");
    private final JLabel status = new JLabel(" ");

    public interface Conector { void conectar(String host, int porta, String nome); }

    public PainelConexao(String host, String porta, String nome, Conector conector) {
        setLayout(new GridBagLayout());
        setBackground(FUNDO);

        JPanel cartao = new JPanel(new GridBagLayout());
        cartao.setBackground(CARTAO);
        cartao.setBorder(BorderFactory.createEmptyBorder(28, 36, 28, 36));

        JLabel titulo = new JLabel("PING PONG");
        titulo.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
        titulo.setForeground(DESTAQUE);
        JLabel sub = new JLabel("Sistemas Distribuídos · Java RMI");
        sub.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        sub.setForeground(TEXTO_SUAVE);

        campoHost = campo(host);
        campoPorta = campo(porta);
        campoNome = campo(nome);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridwidth = 2; c.anchor = GridBagConstraints.WEST; c.insets = new Insets(0, 0, 2, 0);
        c.gridy = 0; cartao.add(titulo, c);
        c.gridy = 1; c.insets = new Insets(0, 0, 22, 0); cartao.add(sub, c);

        c.gridwidth = 1; c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(6, 0, 6, 12);
        linha(cartao, c, 2, "Servidor", campoHost);
        linha(cartao, c, 3, "Porta", campoPorta);
        linha(cartao, c, 4, "Seu nome", campoNome);

        botao.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        botao.setBackground(DESTAQUE);
        botao.setForeground(FUNDO);
        botao.setFocusPainted(false);
        botao.setOpaque(true);
        botao.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        c.gridx = 0; c.gridy = 5; c.gridwidth = 2; c.insets = new Insets(20, 0, 8, 0);
        cartao.add(botao, c);

        status.setForeground(TEXTO_SUAVE);
        status.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        c.gridy = 6; c.insets = new Insets(4, 0, 0, 0);
        cartao.add(status, c);

        add(cartao);

        Runnable acao = () -> {
            try {
                int p = Integer.parseInt(campoPorta.getText().trim());
                conector.conectar(campoHost.getText().trim(), p, campoNome.getText().trim());
            } catch (NumberFormatException e) {
                mostrarErro("Porta inválida.");
            }
        };
        botao.addActionListener(e -> acao.run());
        campoNome.addActionListener(e -> acao.run());
        campoHost.addActionListener(e -> acao.run());
    }

    private void linha(JPanel p, GridBagConstraints c, int y, String rotulo, JTextField campo) {
        JLabel l = new JLabel(rotulo);
        l.setForeground(TEXTO_SUAVE);
        c.gridx = 0; c.gridy = y; c.weightx = 0; p.add(l, c);
        c.gridx = 1; c.weightx = 1; p.add(campo, c);
    }

    private static JTextField campo(String valor) {
        JTextField f = new JTextField(valor, 16);
        f.setBackground(new Color(0x0B1020));
        f.setForeground(TEXTO);
        f.setCaretColor(TEXTO);
        f.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x2A3566)),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        return f;
    }

    public void ocupado(boolean ocupado) {
        botao.setEnabled(!ocupado);
        campoHost.setEnabled(!ocupado); campoPorta.setEnabled(!ocupado); campoNome.setEnabled(!ocupado);
        if (ocupado) { status.setForeground(TEXTO_SUAVE); status.setText("Conectando…"); }
    }

    public void mostrarErro(String msg) {
        status.setForeground(ERRO);
        status.setText("<html>" + msg.replace("<", "&lt;") + "</html>");
    }
}
