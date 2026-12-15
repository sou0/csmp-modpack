# CSMP: o que subiu

## Subiu em 15/12 à tarde (só o pack dos jogadores)
- Pasta de mods do líder de 15/12: 17 mods atualizados (Ars Additions, Ars Elemental, Cloth Config, Diegesis,
  FancyMenu, Field Guide, FWA, Moonlight, Sway, Veil Bonk e outros), 5 novos (FirstPerson, Respawn Recap,
  Immersive Paintings, Special Golems, TRMT Reimagined); saíram Visceral Combat e Wishlist.
- Otimização do cliente: Entity Culling, More Culling e FPS Reducer (normal e leve).
- Leve: FirstPerson e Respawn Recap ficam fora (mods de cliente novos).
- Testado: servidor de teste local carregou (115 s) e o cliente abriu até o menu (241 s), sem crash.
- No servidor real (sem mexer em mods): itens somem em 3 min, junção de itens e XP 6, flechas 15 s, e ajustes do
  Pufferfish e do Paper. Valem no próximo boot.

## Subiu em 15/12 (feito em 14/12, testado aqui no PC)
Só o `csmp-core`. Pack `3567cb9` e servidor `834f209`. O servidor foi ligado em 15/12 às 13:45 e carregou sem erro
nosso (depois foi desligado de novo até sexta 18/12).

- Command block: quem foi liberado tem sempre um, e só um; não cai na morte, não vai para baú, chão ou outra pessoa;
  cópias somem; quem não foi liberado e não é OP perde o que pegar
- Olhos de Bétula: quem não é OP não quebra e, se tiver o item, ele some
- Troncos dentro do bioma Bétulas Indóceis: inquebráveis para quem não é OP (vale também para tronco colocado por
  jogador lá dentro)
- Desenhos novos do líder no Amuleto e na Peça Rachada (visual: os jogadores só veem depois que o pack for publicado)

Não testado: cajado de command block segurando o bloco, bundle e shulker, moldura, e furadeira e serra do Create
(essas duas não são barradas pela proteção).

**Subiu em 13/12, por volta das 12:10** (pack normal e leve, servidor e plugins; servidor ligado e jogo atualizado
pelo atualizador). Cobre o que foi feito depois do envio de 12/12 (18:17 e 18:49).

## Mods
Só o `csmp-core` (nosso), igual nos jogadores e no servidor. Nenhum mod entra ou sai.

- Homem de Gelo: cristal e espada próprios, asas de gelo, força que muda com neve e clima
- Chapéu de Sol (receita com trigo): o sol deixa de afetar o Homem de Gelo
- Baú de Sculk (`/csmp bau`): base desorganizada, visual novo, inquebrável, some quando esvazia e devolve o chão
- Mesa das Cartas (`/csmp cartas`)
- Netherite: detritos ancestrais no fundo do mundo e nos baús das cidades antigas (só em terreno novo)
- Monstros mais fortes quanto mais fundo
- Olhos das árvores inquebráveis
- Barra de caos: letras somem junto; fala do Caos e da Pureza em runas
- Livro de receitas consertado ("This recipe could not be displayed")
- **Crash corrigido:** Villager Retaliation derrubava o servidor ao clicar numa cama com certos itens

### Sculk e Pureza (13/12, de manhã)
- `/tremor awaken`: o envio espera o servidor lento (antes desistia sem levar a pessoa)
- Tremor com tema de sculk: chão por onde passa (some depois), tela do envio, lugar de dentro
- Quem perde no tremor: a cratera vira um buraco de sculk (fica no mundo)
- `/csmp estatua <jogadores>` e `/csmp curar <nome>`: vira estátua de sculk em etapas (pernas aos 9 s, braços
  aos 15 s, cabeça aos 20 s), cada parte na posição em que estava (passada grande fica menor, com os pés no
  chão); quem usa em si mesmo precisa de outro OP ou do console para curar; não morre, continua depois de sair ou de o
  servidor reiniciar; antes de as pernas travarem, o chão natural por onde anda vira sculk de verdade
- `/csmp pureza teleportar <jogadores> <x y z ou jogador>`: terra dourada, feixe de luz, poço que abre e fecha

### Instrumentos (Immersive Melodies) com lag (13/12)
- A música toca pelo relógio do computador de cada um, em tempo real; o servidor só avisa o ponto certo (antes
  ficava lenta e voltando quando o servidor lagava)
- Teclado ao vivo / MIDI: a nota é repassada sem esperar o tick do servidor e quem ouve mantém o ritmo

### Vanish (13/12)
- `/vanish mostrar <nick>` / `ocultar <nick>` / `lista`: quem continua te vendo (autocompleta os nicks)
- `/vanish interagir`: ninguém te vê, mas te ouvem (voz, instrumento, chat e sons)
- Sair e entrar já em vanish não mostra mais "saiu/entrou no jogo"
- Ativo no servidor desde 12:29 de 13/12 (`vanishmod-neoforge-1.21.1-1.1.21.jar` recolocado na pasta `mods`)
- Não testado com microfone de verdade (voice chat)

## Plugins do servidor
- `CSMP-Regras` 1.4.0: `/construcao` por área exata; devolve o `/vanish` ao Vanishmod quando ele está no servidor
- `CSMP-CaixaPreta` (novo): avisa travamento, lag, crash e queda; salva mundo e jogadores a cada 3 min
  - anota travadinhas (com o mod), etapas do tremor, música, o que os jogadores fizeram, o que mais pesou,
    processos, memória e processador (o `csmp-core` manda o tremor e a música para ela)

## Avisos no Discord (na hora)
- Servidor **CSMP Avisos** (só você), canal `#geral`, webhook "CSMP Caixa-Preta"
- `ligar-discord.ps1` guarda o endereço na Secret `CSMP_WEBHOOK`; o "enviar os plugins" o põe no servidor

## Histórico no seu PC (GitHub)
- Modo novo no GitHub: "buscar os relatorios da caixa-preta (so le)"
- `buscar-relatorios.ps1` (em `CSMP-SERVIDOR`) baixa para `F:\produtos\CSMP-RELATORIOS`

## Falta fazer
1. Ligar a busca de relatórios de hora em hora: `.\buscar-relatorios.ps1 -Ligar`
2. Testar o aviso do Discord no jogo: `/caixapreta testar`
3. Gerar o mapa (Chunky), senão não nasce netherite no terreno já gerado.

## Ainda não testado
- Na caixa-preta: a memória e o limite de processador da hospedagem (só existem no Linux do servidor), e as linhas
  de "começou/pausou" música (o teste local só mostrou o resumo por minuto)
- `/construcao`, aviso de "não termina de desligar", a caixa-preta com todos os mods e o envio dos relatórios pelo
  GitHub (só dá para testar depois de subir)
- Envio do tremor com o lag real do servidor; tremor e Pureza no pack completo
- Como outro jogador vê a estátua e o feixe da Pureza
- Música de ouvido (medida pelos registros) e teclado MIDI de verdade
