# Gera a pasta "Pronto-para-Minecraft" (ao lado de Construcao) a partir de Construcao\Pack-Direto.
# Ela contem so o que vai para a pasta do jogo: mods, config, resourcepacks + COMO-INSTALAR.txt.
$ErrorActionPreference = 'Stop'
$Raiz   = $PSScriptRoot
$Pack   = Join-Path $Raiz 'Pack-Direto'
$Pronto = Join-Path (Split-Path $Raiz -Parent) 'Pronto-para-Minecraft'

New-Item -ItemType Directory -Force $Pronto | Out-Null
foreach ($pasta in 'mods', 'config', 'resourcepacks') {
    if (-not (Test-Path "$Pack\$pasta")) { New-Item -ItemType Directory -Force "$Pack\$pasta" | Out-Null }
    robocopy "$Pack\$pasta" "$Pronto\$pasta" /MIR /NFL /NDL /NJH /NJS /NP /R:1 /W:1 | Out-Null
    if ($LASTEXITCODE -ge 8) { throw "robocopy falhou (codigo $LASTEXITCODE): $pasta" }
}
$qtd = @(Get-ChildItem "$Pronto\mods" -Filter *.jar -File).Count
$guia = [IO.File]::ReadAllText("$Pack\LEIA-ME.txt").Replace('{MODS}', "$qtd")
[IO.File]::WriteAllText("$Pronto\COMO-INSTALAR.txt", $guia, (New-Object Text.UTF8Encoding($false)))

# Manifesto para o instalador/atualizador (Construcao\Instalador): lista cada arquivo com tamanho e SHA-1.
# O CSMP.exe baixa este arquivo do GitHub e compara com a pasta do jogo de cada um.
$ver = Get-Content (Join-Path $Raiz 'Instalador\versao.txt') -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $ver) { $ver = '1' }
$linhas = New-Object System.Collections.Generic.List[string]
# so entra o que vai para o GitHub: o que o .gitignore ignora (cache/bibliotecas do MCEF etc.) fica de fora
$todos = foreach ($pasta in 'mods', 'config', 'resourcepacks') { Get-ChildItem "$Pronto\$pasta" -Recurse -File }
$nomeRaiz = Split-Path $Pronto -Leaf
$ignorados = @{}
git -c core.quotepath=off -C (Split-Path $Pronto -Parent) ls-files --others --ignored --exclude-standard -- $nomeRaiz |
    ForEach-Object { $ignorados[$_] = $true }
# arquivos acima do limite do GitHub: vao para o manifesto com o link de onde baixar ("u")
$externos = @{}
if (Test-Path (Join-Path $Raiz 'links-externos.txt')) {
    Get-Content (Join-Path $Raiz 'links-externos.txt') -Encoding UTF8 | Where-Object { $_.Trim() -and -not $_.StartsWith('#') } |
        ForEach-Object { $p = $_.Split('|'); $externos[$p[0].Trim()] = $p[1].Trim() }
}
$todos | Sort-Object FullName | ForEach-Object {
        $rel = $_.FullName.Substring($Pronto.Length + 1).Replace('\', '/')
        $u = ''
        if ($ignorados.ContainsKey("$nomeRaiz/$rel")) {
            if (-not $externos.ContainsKey($rel)) { return }
            $u = ", `"u`": `"$($externos[$rel])`""
        } elseif ($_.Length -gt 100MB) {
            throw "$rel passa de 100 MB (limite do GitHub): ponha no .gitignore e em links-externos.txt"
        }
        $h = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA1).Hash.ToLower()
        $relJson = $rel.Replace('"', '\"')
        $linhas.Add("    {`"c`": `"$relJson`", `"t`": $($_.Length), `"h`": `"$h`"$u}")
}
foreach ($rel in $externos.Keys) {
    if (-not (Test-Path (Join-Path $Pronto $rel))) { Write-Warning "links-externos.txt cita $rel, que nao esta no pack" }
}
$json = "{`n  `"versao`": `"$(Get-Date -Format 'yyyy-MM-dd HH:mm')`",`n  `"minecraft`": `"1.21.1`",`n  `"neoforge`": `"21.1.267`",`n" +
        "  `"instalador`": $ver,`n  `"arquivos`": [`n" + ($linhas -join ",`n") + "`n  ]`n}`n"
[IO.File]::WriteAllText("$Pronto\csmp-manifesto.json", $json, (New-Object Text.UTF8Encoding($false)))
Write-Host "Pasta pronta atualizada: $Pronto  ($qtd mods, $($linhas.Count) arquivos no manifesto)"

# Versao leve (PCs mais fracos): o pack normal menos o que esta em Pack-Leve\remover.txt, com o que estiver em
# Pack-Leve\config e Pack-Leve\mods (o atualizador da leve) por cima. Pronto-Leve so guarda esses arquivos proprios
# e o manifesto; o resto o CSMP.exe e o atualizador baixam da pasta normal (campo "o" = pasta de origem no GitHub).
$Leve = Join-Path $Raiz 'Pack-Leve'
$ProntoLeve = Join-Path (Split-Path $Raiz -Parent) 'Pronto-Leve'
if (Test-Path $Leve) {
    foreach ($pasta in 'config', 'mods') {
        New-Item -ItemType Directory -Force "$Leve\$pasta", "$ProntoLeve\$pasta" | Out-Null
        robocopy "$Leve\$pasta" "$ProntoLeve\$pasta" /MIR /NFL /NDL /NJH /NJS /NP /R:1 /W:1 | Out-Null
        if ($LASTEXITCODE -ge 8) { throw "robocopy falhou (codigo $LASTEXITCODE): Pack-Leve\$pasta" }
    }
    $tirar = @{}
    Get-Content "$Leve\remover.txt" -Encoding UTF8 | Where-Object { $_.Trim() -and -not $_.StartsWith('#') } |
        ForEach-Object { $tirar[$_.Trim()] = $true }
    $proprios = @{}
    $linhasLeve = New-Object System.Collections.Generic.List[string]
    $qtdLeve = @(Get-ChildItem "$ProntoLeve\mods" -Filter *.jar -File).Count
    Get-ChildItem "$ProntoLeve\config", "$ProntoLeve\mods" -Recurse -File | Sort-Object FullName | ForEach-Object {
        $rel = $_.FullName.Substring($ProntoLeve.Length + 1).Replace('\', '/')
        $proprios[$rel] = $true
        $h = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA1).Hash.ToLower()
        $linhasLeve.Add("    {`"c`": `"$($rel.Replace('"', '\"'))`", `"t`": $($_.Length), `"h`": `"$h`"}")
    }
    $faltando = @($tirar.Keys | Where-Object { -not (Test-Path (Join-Path $Pronto $_)) })
    if ($faltando.Count) { Write-Warning "Pack-Leve\remover.txt cita arquivos que nao estao no pack: $($faltando -join ', ')" }
    foreach ($l in $linhas) {
        $rel = [regex]::Match($l, '"c": "((?:[^"\\]|\\.)*)"').Groups[1].Value.Replace('\"', '"')
        if ($tirar.ContainsKey($rel) -or $proprios.ContainsKey($rel)) { continue }
        if ($rel.StartsWith('mods/') -and $rel.EndsWith('.jar')) { $qtdLeve++ }
        $linhasLeve.Add($l.Replace('{"c":', "{`"o`": `"$nomeRaiz/`", `"c`":"))
    }
    $jsonLeve = "{`n  `"versao`": `"$(Get-Date -Format 'yyyy-MM-dd HH:mm')`",`n  `"minecraft`": `"1.21.1`",`n  `"neoforge`": `"21.1.267`",`n" +
            "  `"instalador`": $ver,`n  `"arquivos`": [`n" + ($linhasLeve -join ",`n") + "`n  ]`n}`n"
    [IO.File]::WriteAllText("$ProntoLeve\csmp-manifesto.json", $jsonLeve, (New-Object Text.UTF8Encoding($false)))
    Write-Host "Versao leve atualizada: $ProntoLeve  ($qtdLeve mods, $($linhasLeve.Count) arquivos no manifesto)"
}
$global:LASTEXITCODE = 0
