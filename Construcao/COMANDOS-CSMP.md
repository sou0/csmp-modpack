# Comandos do CSMP

Todos ficam em **/csmp** e são só para operadores. No jogo, `/csmp` mostra os assuntos. Clicar em um assunto mostra os comandos dele, e clicar em um comando já o escreve no chat.

## Caos — `/csmp caos`
| Comando | O que faz |
|---|---|
| `/csmp caos` ou `/csmp caos ver` | Mostra o caos atual e o nível (Calmo, Tenso, Caótico, Apocalipse ou CAOS) |
| `/csmp caos adicionar <1-100>` | Soma ao caos |
| `/csmp caos remover <1-100>` | Tira do caos |
| `/csmp caos definir <0-100>` | Coloca o caos em um valor exato |
| `/csmp caos zerar` | Volta o caos para 0 |
| `/csmp caos config` | Mostra o ganho por morte, a queda, o intervalo, o clima e o finale |
| `/csmp caos config ganho <pontos>` | Quanto cada morte que conta soma (padrão 10) |
| `/csmp caos config queda <pontos>` | Quanto o caos cai a cada intervalo (padrão 1) |
| `/csmp caos config intervalo <segundos>` | De quanto em quanto tempo o caos cai (padrão 3600 = 1 h) |
| `/csmp caos config clima ligar\|desligar` | Liga ou desliga o clima que acompanha o caos |
| `/csmp caos falar <jogadores> <mensagem>` | O Caos fala na tela (caixa escura e vermelha) |
| `/csmp caos finale ligar\|desligar\|ver` | Música da fase 5 para todos |
| `/csmp caos sculk ver\|recuar` | Mostra o sculk do caos, ou desfaz o que ele espalhou perto de você |
| `/csmp caos sculk avancar <vezes>` | Adianta o tempo do sculk (para teste) |

As funções antigas do datapack (`function csmp_caos:admin/...`) continuam funcionando em blocos de comando.

## Pureza — `/csmp pureza`
| Comando | O que faz |
|---|---|
| `/csmp pureza falar <jogadores> <mensagem>` | A Pureza fala na tela (caixa branca e dourada) |

Nas falas do Caos e da Pureza, todo OP vê a mensagem no chat, com o nome de quem recebeu, mesmo sem ter enviado nem recebido.

## Teleporte com casulo de sculk — `/csmp teleporte`
| Comando | O que faz |
|---|---|
| `/csmp teleporte <jogadores> <x> <y> <z>` | Prende os jogadores em um casulo de sculk e os leva até as coordenadas |
| `/csmp teleporte <jogadores> <destino>` | O mesmo, mas até outro jogador ou entidade |

O jogador fica travado e sem levar dano durante a viagem, que leva uns 4 segundos. O casulo de partida se desfaz de cima para baixo, e o de chegada de baixo para cima. Se forem vários jogadores, eles chegam em roda.

## Sanidade — `/csmp sanidade`
| Comando | O que faz |
|---|---|
| `/csmp sanidade ver <jogador>` | Mostra a insanidade, a paranoia e se o jogador está preso no Vazio |
| `/csmp sanidade insanidade <jogador> <0-100>` | Define a insanidade |
| `/csmp sanidade paranoia <jogador> <0-100>` | Define a paranoia |
| `/csmp sanidade venda <jogador>` | Toca a animação da venda (para teste) |

## Vazio — `/csmp vazio`
| Comando | O que faz |
|---|---|
| `/csmp vazio prender <jogador>` | Marca o jogador como preso no Vazio |
| `/csmp vazio soltar <jogador>` | Tira a marca de preso |
| `/csmp vazio libertar <jogador>` | Tira o jogador do Vazio e o leva ao spawn |

## Localizar — `/csmp localizar`
| Comando | O que faz |
|---|---|
| `/csmp localizar bosque` | Mostra a Floresta das Bétulas mais perto |
| `/csmp localizar vazio <lugar>` | Mostra a rua, casa, loja, capela, praça, ruína ou estátua mais perto, no Vazio |

## Ritual — `/csmp ritual`
| Comando | O que faz |
|---|---|
| `/csmp ritual revelar\|esconder` | As estátuas passam a aceitar itens, ou ficam em silêncio |
| `/csmp ritual estado` | Mostra se os rituais estão revelados |
| `/csmp ritual completar` | Monta a estátua mais perto (para teste) |
| `/csmp ritual trocar <x> <z> [vx] [vz]` | Inicia a troca de terreno (para teste) |

## Mago — `/csmp mago`
| Comando | O que faz |
|---|---|
| `/csmp mago liberar <jogador>` | Libera a magia (o mesmo que o `/mago set` do mod) |
| `/csmp mago remover <jogador>` | Tira a magia |
| `/csmp mago ver <jogador>` | Mostra se o jogador tem magia |
| `/csmp mago lista` | Mostra quem tem magia (só jogadores online) |

Sem magia, glifos, pergaminhos, fios e páginas do códice aparecem como **Pergaminho Desconhecido** ("Apenas alguns
conseguem decifrar isto."). O desenho do item continua o mesmo, e um item renomeado na bigorna mantém o nome dado.

## Homem de Gelo — `/csmp homemdegelo`
| Comando | O que faz |
|---|---|
| `/csmp homemdegelo liberar <jogador>` | Transforma o jogador no Homem de Gelo (itens, buffs e debuffs abaixo) |
| `/csmp homemdegelo remover <jogador>` | Tira os poderes e os itens dele |
| `/csmp homemdegelo ver <jogador>` | Mostra se ele é o Homem de Gelo |
| `/csmp homemdegelo lista` | Mostra quem é (só jogadores online) |

Exige o Mowzie's Mobs (o Cristal de Gelo). Itens dele: **Cristal de Gelo nível III** (sopro com o triplo de dano, que
congela; slot 1 da barra), **Pacote de Gelo Compactado** (64 de gelo compactado no slot 9, recarrega a cada segundo) e,
só em bioma de frio, a **Espada de Gelo** (slot 2). Nenhum cai, sai do inventário dele (nem para baú) ou pode ser pego
e usado por outro jogador; ao morrer ele recebe tudo de novo.
- **Frio (bioma de neve/gelo):** força II, velocidade II, resistência II, regeneração, vida extra, cristal com 4,5x de dano, espada.
- **Calor (sol aberto de dia, bioma quente ou Nether):** fraqueza, lentidão, 3 corações a menos, cristal com 1,5x, fogo dói 2x.
- **Sempre:** imune ao congelamento, anda sobre a água (vira gelo e derrete), aura de frio que atrasa monstros por perto
  (maior no frio), cada golpe congela o alvo (a espada congela mais), fogo dói 1,5x, flocos de neve em volta.

## Permissão — `/csmp permissao`
| Comando | O que faz |
|---|---|
| `/csmp permissao cajado liberar <jogador> [cajado]` | Libera um cajado do Staff Mod. O jogador sempre terá um. |
| `/csmp permissao cajado bloquear <jogador>` | Bloqueia os cajados |
| `/csmp permissao commandblock liberar <jogadores>` | Libera o command block |
| `/csmp permissao commandblock bloquear <jogadores>` | Bloqueia o command block |

## Marco da Pureza (bloco, sem comando)
Cada jogador coloca o seu na base. Tocar em qualquer marco mostra no chat onde estão os dos outros (coordenadas,
distância e direção). Quem não colocou o próprio não vê ninguém. Vale um por pessoa: o último colocado é a base.
Receita: 5 calcitas, 1 lingote de ouro no meio e 1 fragmento de ametista em cima.

## Profeta Dourado
Segundo personagem, com a mesma conversa do Profeta. Coloca pelo "Ovo do Profeta Dourado" (criativo).

## O que mudou de nome
| Antes | Agora |
|---|---|
| `/csmp chaosfalar ...` | `/csmp caos falar ...` |
| `/csmp finale ...` | `/csmp caos finale ...` |
| `/csmp sculk`, `/csmp sculk passo <n>` | `/csmp caos sculk ver`, `/csmp caos sculk avancar <n>` |
| `function csmp_caos:admin/adicionar {valor:5}` | `/csmp caos adicionar 5` (a função continua existindo) |
| `/csmp insanidade ver\|definir` | `/csmp sanidade ver\|insanidade` |
| `/csmp paranoia definir` | `/csmp sanidade paranoia` |
| `/csmp venda animar` | `/csmp sanidade venda` |
| `/csmp preso marcar\|soltar`, `/csmp libertar` | `/csmp vazio prender\|soltar\|libertar` |
| `/csmp bosque`, `/csmp vazio <tipo>` | `/csmp localizar bosque`, `/csmp localizar vazio <tipo>` |
| `/csmp rituais ...`, `/csmp estatua completar`, `/csmp santuario trocar` | `/csmp ritual ...` |
| `/mago remover\|ver\|lista` | `/csmp mago remover\|ver\|lista` |
| `/csmp staff liberar\|bloquear` | `/csmp permissao cajado liberar\|bloquear` |
| `/csmp commandblock liberar\|bloquear` | `/csmp permissao commandblock liberar\|bloquear` |
