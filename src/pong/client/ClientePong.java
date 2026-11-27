package pong.client;

import pong.common.Config;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Ponto de entrada do cliente.
 * Uso:  java pong.client.ClientePong [host] [porta] [nome]
 */
public class ClientePong extends JFrame {

    private final CardLayout cartas = new CardLayout();
    private final JPanel raiz = new JPanel(cartas);
    private final PainelConexao painelConexao;
    private PainelJogo painelJogo;
    private ConexaoRemota conexao;

    public ClientePong(String host, String porta, String nome) {
        super("Ping Pong — Sistemas Distribuídos (RMI)");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        painelConexao = new PainelConexao(host, porta, nome, this::conectar);
        raiz.add(painelConexao, "conexao");
        setContentPane(raiz);
        setSize(860, 640);
        setMinimumSize(new Dimension(520, 420));
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { sairDoJogo(false); dispose(); System.exit(0); }
        });
    }

    /** Executa a conexão em segundo plano para não congelar a interface. */
    private void conectar(String host, int porta, String nome) {
        if (host.isEmpty() || nome.isEmpty()) { painelConexao.mostrarErro("Informe o servidor e o seu nome."); return; }
        painelConexao.ocupado(true);
        new SwingWorker<ConexaoRemota, Void>() {
            @Override protected ConexaoRemota doInBackground() throws Exception {
                return ConexaoRemota.conectar(host, porta, nome);
            }
            @Override protected void done() {
                painelConexao.ocupado(false);
                try {
                    iniciarJogo(get());
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    painelConexao.mostrarErro(traduzir(causa, host, porta));
                }
            }
        }.execute();
    }

    private void iniciarJogo(ConexaoRemota c) {
        conexao = c;
        painelJogo = new PainelJogo(c, () -> sairDoJogo(true));
        raiz.add(painelJogo, "jogo");
        cartas.show(raiz, "jogo");
        c.iniciar(motivo -> SwingUtilities.invokeLater(() -> {
            sairDoJogo(false);
            painelConexao.mostrarErro(motivo);
        }));
        painelJogo.requestFocusInWindow();
    }

    private void sairDoJogo(boolean avisarServidor) {
        if (conexao != null) {
            if (avisarServidor) conexao.desconectar();
            conexao = null;
        }
        if (painelJogo != null) {
            painelJogo.parar();
            raiz.remove(painelJogo);
            painelJogo = null;
        }
        cartas.show(raiz, "conexao");
    }

    private static String traduzir(Throwable t, String host, int porta) {
        if (t instanceof pong.common.JogoCheioException) return "A partida já está cheia (2 jogadores). Tente mais tarde.";
        if (t instanceof pong.common.JogoException) return t.getMessage();
        if (t instanceof java.rmi.NotBoundException) return "Serviço não encontrado em " + host + ":" + porta + ".";
        if (t instanceof java.rmi.ConnectException || t instanceof java.rmi.ConnectIOException)
            return "Não foi possível conectar a " + host + ":" + porta + ". O servidor está no ar? Firewall liberado?";
        return "Erro: " + t;
    }

    public static void main(String[] args) {
        // Sem esses limites, uma rede "morta" poderia travar uma chamada RMI por minutos.
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "4000");
        System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", "4000");
        System.setProperty("sun.rmi.transport.proxy.connectTimeout", "4000");

        String host = args.length > 0 ? args[0] : "localhost";
        String porta = args.length > 1 ? args[1] : String.valueOf(Config.PORTA_REGISTRY_PADRAO);
        String nome = args.length > 2 ? args[2] : System.getProperty("user.name", "Jogador");
        SwingUtilities.invokeLater(() -> new ClientePong(host, porta, nome).setVisible(true));
    }
}
