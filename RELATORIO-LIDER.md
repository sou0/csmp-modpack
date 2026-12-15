# CSMP: como o servidor foi em 13/12 e o que fazer

Dados da caixa-preta (o nosso mod de registro) e do console, das 12h de 13/12 às 3h de 14/12.

## Resumo
- **Nenhum crash e nenhuma queda.** O problema é lag.
- **TPS** (velocidade do servidor; o normal é 20): 19 a 20 com 1 ou 2 pessoas, uns 10 das 19h às 20h e **média 7,6 às 21h** (mínimo 5), com até 8 jogadores.
- **158 travadas de 1 segundo ou mais** (uns 5 minutos somados). A pior durou 7,3 s.
- **Não foi falta de plano na hora do lag:** às 21h a hospedagem não segurou o servidor nenhuma vez. A parte principal do jogo, que só usa 1 núcleo, estava entre 92% e 99% em 9 dos 10 relatórios de lag. Mais núcleos não resolve. Menos coisa para processar, ou um processador mais rápido, sim.

## O que mais pesava
1. **Muito mundo carregado:** em média 11.400 chunks às 21h. O view-distance está em 20.
2. **Mods, pela parte do tempo do servidor:**
   - Sable (física das naves e veículos do Create): 16%. Atenção: esse número conta todo momento em que algum código do Sable aparece na pilha do jogo, inclusive o trabalho normal do jogo que ele envolve. Não é só o cálculo da física. Depois que o líder apagou as entidades de física (medido em 15/12, 1 jogador, 49 min), o Sable ainda aparecia com 8% e o motor de física com 3%.
   - Create: Atmospherics (vento, mar e ondas): 5%
   - Aperture Innovations (portais): 3%
   - Create Deep Seas (submarino): 3%
   - Os outros, 2% ou menos cada (o nosso csmp-core: 2%)
   - O resto é o jogo processando blocos, chunks e entidades
3. **Entidades (picos):** 1.746 itens no chão, 291 ovelhas, 255 galinhas, 221 colas do Create e 184 carrinhos com baú. O lugar mais cheio fica perto de **x -224, z -256** (118 entidades).
4. **Travadas:** as piores vieram nos horários de explorar terreno novo, com o servidor parado esperando o terreno. O nosso csmp-core aparece em cerca de metade do tempo travado. A suspeita é a parte da floresta de bétulas, **ainda não confirmada**.

## Erros do console
- **Sable, rede UDP: 1.938 erros repetidos.** Enche o log (38 MB). Não derruba o servidor.
- **Archaion (mod):** duas salas da construção "ancient keep" vêm com o arquivo vazio dentro do próprio mod, e a sala principal da arena não encaixa. A construção nasce incompleta.
- **Voice chat:** 8 avisos de "descartando pacotes de voz, servidor sobrecarregado". É a voz cortando por causa do lag.
- **Desligamento travado:** às 22:06 passou de 90 s sem fechar, preso descarregando o terreno.
- **Simple Radio:** 3 vezes não achou um rádio que procurava.
- **Copycats:** um bloco sem configuração de física. Não faz nada.
- **Lithium:** o Youer (programa do servidor) tira o mod ao ligar, por ser incompatível. Não adianta recolocar.

## Bugs do jogo que vocês relataram
- Command block duplicando e ficando depois da morte: **corrigido, falta subir**
- Olhos de bétula sendo pegos: **corrigido, falta subir**
- Árvores da floresta de bétulas quebráveis: **corrigido, falta subir**
- JEI aparecendo só para OP: **não consegui repetir**; preciso de um print de quem não é OP
- Crash ao clicar na cama (Villager Retaliation): **corrigido no dia 13**

## Mods de otimização, Lithium e plano
- **Chunk Sending e Smooth Chunk:** estão no servidor desde 29/11, então os números acima já contam com eles.
- **Better Chunk Loading:** entrou no religamento das 22h. O lag forte continuou depois (TPS perto de 9 às 23h).
- Os três mexem com carregar, enviar e salvar terreno. Não diminuem o peso de entidades nem da física das naves.
- **Lithium:** poderia ajudar em parte do que pesa, mas o Youer o remove de propósito, por considerar função repetida. Forçar é arriscado.
- **Aumentar o plano:** mais memória ou mais núcleos quase não muda o lag da noite. Só ajudaria um processador mais rápido por núcleo, e o site da Enxada não diz qual cada plano usa. Perguntar ao suporte: "Qual o processador (modelo e velocidade) e quantos núcleos tem o nosso plano e os planos acima?"

## Plano de otimização
**Etapa 1: ajustes que dá para desfazer**
1. View-distance de 20 para 10. Cada jogador passa a carregar um quarto do mundo de hoje e enxerga até 160 blocos.
2. Desligar o UDP do Sable, para parar os 1.938 erros.
3. Gerar o mapa antes com o Chunky (já instalado), com o servidor vazio e uma borda no mundo. É para acabar com as travadas de terreno novo.
4. Ir até x -224, z -256 e olhar as fazendas. Nada é apagado nem morto sem decisão do líder.

**Etapa 2: nosso mod**

5. Corrigir a checagem da floresta no csmp-core.
6. Melhorar a CSMP-CaixaPreta para registrar:
   - Medições o dia inteiro, guardadas em arquivo
   - O caminho completo do código em cada travada, e o terreno que ele esperava
   - Tempo gasto em cada parte do jogo (criaturas, máquinas, carregar e gerar terreno), por dimensão
   - Onde estão as entidades, quais itens estão no chão e o jogador mais perto
   - Blocos que funcionam sozinhos (máquinas do Create, funis), por tipo e lugar
   - Naves do Sable: quantas, tamanho, onde estão e quem está perto
   - Por jogador: lugar, velocidade, mundo carregado, ping e quedas
   - Configurações e lista de mods junto de cada relatório
   - Erros ao longo do tempo, por hora
   - Resumo diário pronto: TPS por hora e por número de jogadores

Cuidados: medir de tempos em tempos para a própria caixa-preta não pesar, apagar o que for antigo e não guardar conversas nem endereços de rede.

**Etapa 3: só se ainda pesar (o líder decide)**

7. Simulation-distance de 7 para 5. As coisas passam a funcionar em uma área com cerca de metade do tamanho, e fazendas só andam mais perto do jogador.
8. Diminuir ondas e vento do Atmospherics no servidor e limitar naves montadas paradas.
9. Dar mais memória ao servidor (hoje o teto é 5 GB e a máquina tem 10), se a Enxada deixar.

**Nada disso foi aplicado ainda, e o ganho de cada item não foi medido.** A ideia é fazer a etapa 1, rodar uma noite e comparar pela caixa-preta.

## Respostas do líder em 14/12 e o que muda
- **Sable:** sem entidades de física ativas, os 16% estavam inflados. O relatório mede "Sable aparece na pilha", não "Sable gasta". Com 1 jogador e sem naves, o Sable ainda ocupa 8% do tempo ocupado do servidor (e o motor de física, 3%). A medida de 13/12 vale como teto, não como custo real. Item 2 (UDP): pode mudar se o efeito for pequeno. Sem naves ativas o efeito é nenhum, e os erros param.
- **View-distance 20 para 10 (item 1): adiado.** Os jogadores, principalmente o Gabriel, já acham o alcance curto. Fica para depois do mapa pronto e da medição com a caixa-preta.
- **Mapa (item 3):** o Chunky já está instalado. Falta só decidir quando gerar, com o servidor vazio.
- **Fazendas em x -224, z -256 (item 4):** o líder não sabe qual é. A caixa-preta hoje só diz "118 entidades neste chunk", sem dizer de quê. Vai registrar o tipo de cada entidade e o dono mais próximo.
- **Nosso mod (itens 5 e 6):** pode mudar à vontade, desde que nada fique estranho ou com bug. Cada mudança é testada antes de subir.
- **Simulation-distance 7 para 5 e Atmospherics (itens 7 e 8):** vão ser testados depois, com medida. O Atmospherics fica como está por enquanto.
- **Memória (item 9):** depende do dinheiro e da permissão dos donos da Enxada (cerca de R$ 80 ou menos).
- **Ordem combinada:** ver a performance primeiro; o líder ainda tem coisas a acrescentar sobre os monólitos.

## Memória e coletor de lixo (descoberta de 15/12)
- **O que o painel diz:** limite do plano 5.120 MB de memória e 4 núcleos. O Java inicia com `-Xms128M -Xmx5120M`, sem nenhum ajuste de coletor de lixo (só o padrão do Java, G1). A máquina por dentro tem 10 GB, e na hora mais pesada o servidor usou 6,5 GB (64%).
- **Heap:** com 1 a 2 jogadores fica em cerca de 1,6 GB. Com 5 ou mais sobe para 3,9 a 4,3 GB, de um teto de 5 GB. Passou de 90% do teto em 13% do tempo e chegou a 5.112 de 5.120 MB.
- **Coletor de lixo:** gastou em média 3,2% do tempo. Em 18% dos intervalos de 10 s passou de 0,5 s, e o pior chegou a 3,5 s.
- **Travadas:** das 84 travadas de 1 s ou mais que deu para casar com uma medição, 47 (56%) tinham coletor de lixo no mesmo intervalo, com pelo menos metade da duração da travada. É uma associação, não prova. As medições cobrem só 3,7 horas dos momentos ruins.
- **Ideia para mais tarde (decisão do líder, por enquanto sem falar com o suporte):** se o servidor continuar com lag nas noites cheias, o caminho sem custo seria subir o teto do Java para `-Xms5120M -Xmx7168M` no comando de início (a máquina ficaria perto de 8,5 GB dos 10 GB). A nossa conta não lê nem muda o comando de início (erro 403). O upgrade pago só entraria se isso não for possível.
- **Salvamento de 3 em 3 minutos da caixa-preta:** conferido, custa de 70 a 114 ms (23 medidas). Não é o problema.
- **Já feito:** a caixa-preta passa a gravar cada pausa lenta do coletor de lixo (duração, motivo, memória antes e depois), para confirmar ou descartar isso com dado.
- **Feito com o servidor desligado (15/12):** UDP do Sable e estatísticas do bStats desligados (originais guardados em `.bak-csmp`).
