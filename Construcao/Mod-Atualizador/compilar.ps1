# Compila o atualizador (csmp-atualizador) e copia o jar para o pack Direto. Leve: nao precisa fechar o jogo.
$ErrorActionPreference = 'Stop'
$aqui = $PSScriptRoot
$construcao = Split-Path $aqui
$java = Get-ChildItem "$construcao\Ambiente-de-Teste\_ferramentas\java21" -Directory | Select-Object -First 1 -ExpandProperty FullName
$bibliotecas = "$construcao\Ambiente-de-Teste\servidor\libraries"
$saida = "$aqui\build"
if (Test-Path $saida) { Remove-Item $saida -Recurse -Force }
New-Item -ItemType Directory -Force "$saida\classes" | Out-Null

$cp = (Get-ChildItem $bibliotecas -Recurse -Filter *.jar | ForEach-Object { $_.FullName }) -join ';'
$fontes = Get-ChildItem "$aqui\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$ErrorActionPreference = 'Continue'   # avisos do compilador vao para stderr e nao devem abortar
& "$java\bin\javac.exe" -J-Xmx400m --release 21 -encoding utf-8 -proc:none -nowarn -cp $cp -d "$saida\classes" $fontes
if ($LASTEXITCODE -ne 0) { Write-Host 'FALHOU a compilacao.'; exit 1 }
Copy-Item "$aqui\src\META-INF" "$saida\classes" -Recurse -Force
[IO.File]::WriteAllText("$saida\MANIFEST.MF", "Automatic-Module-Name: br.csmp.atualizador`n")
$jar = "$saida\csmp-atualizador-1.0.0.jar"
# data fixa: recompilar sem mudar o codigo gera o mesmo arquivo, e ninguem baixa de novo a toa
& "$java\bin\jar.exe" --create --date=2026-01-01T00:00:00Z --file $jar --manifest "$saida\MANIFEST.MF" -C "$saida\classes" .
if ($LASTEXITCODE -ne 0) { Write-Host 'FALHOU ao montar o jar.'; exit 1 }
Copy-Item $jar "$construcao\Pack-Direto\mods" -Force
Write-Host "Copiado para $construcao\Pack-Direto\mods"
