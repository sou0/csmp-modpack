# Roda a cada 1 segundo
# travado (/csmp caos travar): o relogio da queda para junto
execute unless score #travado csmp_cfg matches 1 run scoreboard players add #contador csmp_caos 1
execute unless score #travado csmp_cfg matches 1 if score #contador csmp_caos >= #segundos csmp_cfg run function csmp_caos:decair
function csmp_caos:atualizar
function csmp_caos:clima/reaplicar
schedule function csmp_caos:loop 20t replace