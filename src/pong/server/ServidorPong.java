package pong.server;

import pong.common.Config;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Collections;

/**
 * Ponto de entrada do servidor.
 *
 * Uso:  java pong.server.ServidorPong [porta] [ip-publico]
 *   porta       porta do RMI Registry (padrão 1099); o objeto remoto usa porta+1
 *   ip-publico  IP que será embutido nos stubs enviados aos clientes. Se omitido,
 *               é detectado automaticamente (primeiro IPv4 de rede local).
 */
public class ServidorPong {

    public static void main(String[] args) throws Exception {
        int porta = args.length > 0 ? Integer.parseInt(args[0]) : Config.PORTA_REGISTRY_PADRAO;
        String ip = args.length > 1 ? args[1] : detectarIpLocal();

        // Sem isso, em Linux o stub pode carregar 127.0.1.1 e clientes de outra máquina não conectam.
        System.setProperty("java.rmi.server.hostname", ip);

        PartidaPong partida = new PartidaPong(Config.TIMEOUT_JOGADOR_MS);
        PongServiceImpl servico = new PongServiceImpl(partida, porta + 1);

        Registry registry = LocateRegistry.createRegistry(porta);
        registry.rebind(Config.NOME_SERVICO, servico);
        partida.iniciar();

        System.out.println("==============================================");
        System.out.println(" Servidor PING PONG (Java RMI) no ar");
        System.out.println(" Registry : " + ip + ":" + porta + "  (objeto remoto na porta " + (porta + 1) + ")");
        System.out.println(" Servico  : " + Config.NOME_SERVICO);
        System.out.println(" Clientes devem conectar em: " + ip + "  porta " + porta);
        System.out.println(" (libere as portas " + porta + " e " + (porta + 1) + " no firewall)");
        System.out.println("==============================================");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            partida.parar();
            System.out.println("Servidor encerrado.");
        }));
    }

    static String detectarIpLocal() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return "127.0.0.1";
    }
}
