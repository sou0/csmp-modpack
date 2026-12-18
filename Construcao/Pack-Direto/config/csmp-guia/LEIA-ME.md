# Guia do CSMP: como editar

O livro do guia (tecla J, ou /guia) lê tudo desta pasta. Mudou um arquivo daqui? Basta fechar e abrir o guia de novo
no jogo para ver: não precisa reiniciar nem recompilar nada.

- `capitulos/01-tutorial.md` — o tutorial inteiro, numa aba só. Cada `# Título {#id}` começa uma parte; o índice no começo do arquivo leva até elas.
- `novidades.md` — as notas de cada atualização. **Sempre que subir algo novo, escreva uma entrada no topo.**
- `mods-historico.json` — gerado sozinho pelo `gerar-pasta-pronta.ps1`: mods que entraram, saíram ou foram
  atualizados. Não precisa editar.
- `imagens/` — imagens PNG usadas com `@imagem`.

O guia abre sozinho para todo mundo quando aparece uma entrada nova em `novidades.md` ou quando os mods mudam.

## Cabeçalho do capítulo

```
---
titulo: Combate
descricao: Frase curta que aparece no sumário e no marcador.
icone: minecraft:iron_sword
cor: #7A2020
ordem: 5
---
```

O nome do arquivo (sem o número do começo) vira o id do capítulo: `05-combate.md` é `combate`.

## Texto

| Escreva | Para |
|---|---|
| `# Título` | título grande (começa página nova) |
| `## Subtítulo {#ancora}` | subtítulo; a âncora é opcional |
| `**negrito**`, `*itálico*` | destaque |
| `- item` | lista (recue 2 espaços para subitem) |
| `> texto` | caixa verde de DICA |
| `!> texto` | caixa vermelha de CUIDADO |
| `?> texto` | caixa roxa de SUSSURRO (história, mistério) |
| `---` | enfeite dourado de separação |
| `===` | pula para a próxima página |
| `[[create:wrench]]` | item com ícone; clicar abre a ficha com a receita |
| `[[create:wrench\|a chave]]` | o mesmo, com outro texto |
| `[[pagina:combate]]` | link para um capítulo |
| `[[pagina:tutorial#comida\|Comida]]` | link para uma parte do capítulo |
| `{tecla:key.push_to_talk}` | mostra a tecla que o jogador configurou |
| `{cor:#2E7D32\|texto}` | texto colorido |
| `@receita create:andesite_alloy` | a receita desenhada na página |
| `@itens minecraft:torch minecraft:lantern` | uma fileira de itens clicáveis |
| `@imagem foto.png 120 Legenda da foto` | imagem de `imagens/` (largura opcional, até 156) |
| `@centro texto` | linha centralizada |

## Novidades

```
# 17/12/2026 | Título da atualização
- O que mudou, em uma linha.
## Seção opcional
- Mais coisas.
```

A data vem antes da barra. A entrada mais nova fica no topo e ganha o selo NOVO para quem ainda não viu.

## Nomes de teclas

Use o nome interno da tecla (o mesmo que aparece em `options.txt`, sem o `key_`). Exemplos: `key.push_to_talk`,
`key.backpacked.open_backpack`, `keybinds.combat_roll.roll`, `key.jei.showRecipe`.
