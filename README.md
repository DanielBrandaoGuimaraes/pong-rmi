# Ping Pong Multiplayer — Java RMI

Trabalho Prático de Sistemas Distribuídos: jogo de Ping Pong em rede para 2 jogadores,
com servidor central autoritativo e comunicação remota via **Java RMI**.

## Requisitos
- JDK 17 ou superior (`javac -version`). Nenhuma biblioteca externa.

## Como executar

```bash
./compilar.sh          # (Windows: compilar.bat)

# Terminal 1 — servidor
./servidor.sh          # padrão: porta 1099 (objeto remoto em 1100)

# Terminais 2 e 3 — um cliente por jogador (podem ser máquinas diferentes)
./cliente.sh
```

Na tela do cliente informe o endereço do servidor (`localhost` se for na mesma máquina),
a porta (1099) e seu nome. Quando o 2º jogador entrar, começa a contagem de 3 s.

**Controles:** `W`/`S` ou `↑`/`↓`. Vence quem fizer 7 pontos. `Espaço` = jogar novamente.

### Em rede local (máquinas diferentes)
1. No servidor, libere as portas **1099** e **1100** (TCP) no firewall.
2. `./servidor.sh` — ele imprime o IP detectado. Se o IP estiver errado
   (ex.: interface de VPN/Docker), informe-o: `./servidor.sh 1099 192.168.0.10`.
3. Nos clientes, digite esse IP no campo *Servidor*.

## Testes automatizados
```bash
./testes.sh
```
Sobe servidor + stubs RMI reais em localhost e verifica: vagas e validações, disputa
concorrente de 24 clientes por 2 vagas, stress de ~145 mil chamadas simultâneas com
checagem de invariantes, W.O. por desconexão, timeout por inatividade e uma partida
completa entre bots com revanche.

## Estrutura
```
src/pong/common   contrato remoto (PongService), EstadoJogo, exceções, Config
src/pong/server   PartidaPong (regras + concorrência), PongServiceImpl, ServidorPong
src/pong/client   ClientePong, PainelConexao, PainelJogo, ConexaoRemota
src/pong/test     TesteIntegracao
docs/             relatório técnico (RELATORIO.docx) e diagramas
```

## Roteiro para a defesa (perguntas prováveis)
- *Por que o cliente só manda a direção e não a posição?* Servidor autoritativo:
  impede trapaça e inconsistência; posição/colisão/placar só existem no servidor.
- *Como evitam race conditions?* Um `ReentrantLock` protege todo o estado mutável em
  `PartidaPong`; validações e alterações ocorrem dentro do mesmo lock (ver `conectar`).
- *Por que `obterEstadoDoJogo()` não usa lock?* Lê um `snapshot` **volatile** imutável
  publicado ao fim de cada mutação (copy-on-write); leitura nunca vê estado parcial.
- *Quantas threads há no servidor?* 1 do game loop (60 Hz) + 1 por chamada RMI em andamento.
- *Como detectam queda de cliente?* `heartbeat` a cada 1 s; sem contato por 5 s o servidor
  remove o jogador e dá W.O. ao oponente (`PartidaPong.tick`).
- *Para que serve o token?* Autentica cada chamada; impede que um cliente controle a
  raquete do outro (comparação em tempo constante com `MessageDigest.isEqual`).
- *Por que polling e não callback?* Callbacks RMI exigem que o cliente exporte um objeto
  remoto e abra portas de entrada (problemas com NAT/firewall); o polling mantém todas as
  conexões de saída do cliente para o servidor.
