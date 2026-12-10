# Mostra ou esconde a barra do Medidor de Caos para todos (valor em #barra: 1 = mostra, 0 = esconde)
execute if score #barra csmp_cfg matches 0 run bossbar set csmp_caos:medidor visible false
execute unless score #barra csmp_cfg matches 0 run bossbar set csmp_caos:medidor visible true
