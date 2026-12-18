# Gera a pasta "Pronto-para-Minecraft" (ao lado de Construcao) a partir de Construcao\Pack-Direto.
# Ela contem so o que vai para a pasta do jogo: mods, config, resourcepacks + COMO-INSTALAR.txt.
$ErrorActionPreference = 'Stop'
$Raiz   = $PSScriptRoot
$Pack   = Join-Path $Raiz 'Pack-Direto'
$Pronto = Join-Path (Split-Path $Raiz -Parent) 'Pronto-para-Minecraft'

New-Item -ItemType Directory -Force $Pronto | Out-Null

# Historico de mods para o Guia (aba Novidades): compara os mods da ultima pasta gerada com os do Pack-Direto
# e anota o que entrou, saiu ou mudou de versao em config\csmp-guia\mods-historico.json.
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Get-InfoMod($jar) {
    $id = ''; $nome = ''
    try {
        $z = [IO.Compression.ZipFile]::OpenRead($jar)
        try {
            $e = $z.Entries | Where-Object { $_.FullName -eq 'META-INF/neoforge.mods.toml' -or $_.FullName -eq 'META-INF/mods.toml' } | Select-Object -First 1
            if ($e) {
                $r = New-Object IO.StreamReader($e.Open()); $t = $r.ReadToEnd(); $r.Close()
                $i = $t.IndexOf('[[mods]]')
                if ($i -ge 0) { $t = $t.Substring($i) }
                $id = [regex]::Match($t, 'modId\s*=\s*"([^"]+)"').Groups[1].Value
                $nome = [regex]::Match($t, 'displayName\s*=\s*"([^"]+)"').Groups[1].Value
            }
        } finally { $z.Dispose() }
    } catch { }
    $arq = Split-Path $jar -Leaf
    if (-not $id -or $id -eq 'minecraft') { $id = ([IO.Path]::GetFileNameWithoutExtension($arq) -replace '[-_ +]v?\d.*$', '') }
    if (-not $nome) { $nome = $id }
    [pscustomobject]@{ Id = $id; Nome = $nome; Arquivo = $arq }
}
$Historico = Join-Path $Pack 'config\csmp-guia\mods-historico.json'
if ((Test-Path "$Pronto\mods") -and (Test-Path (Split-Path $Historico -Parent))) {
    $antes = @{}; foreach ($j in Get-ChildItem "$Pronto\mods" -Filter *.jar -File) { $m = Get-InfoMod $j.FullName; $antes[$m.Id] = $m }
    $depois = @{}; foreach ($j in Get-ChildItem "$Pack\mods" -Filter *.jar -File) { $m = Get-InfoMod $j.FullName; $depois[$m.Id] = $m }
    $entraram = @($depois.Keys | Where-Object { -not $antes.ContainsKey($_) } | ForEach-Object { $depois[$_].Nome } | Sort-Object)
    $sairam = @($antes.Keys | Where-Object { -not $depois.ContainsKey($_) } | ForEach-Object { $antes[$_].Nome } | Sort-Object)
    $atualizados = @($depois.Keys | Where-Object { $antes.ContainsKey($_) -and $antes[$_].Arquivo -ne $depois[$_].Arquivo } |
        ForEach-Object { $depois[$_].Nome } | Sort-Object)
    if ($entraram.Count + $sairam.Count + $atualizados.Count -gt 0) {
        $lista = @()
        if (Test-Path $Historico) { $lista = @([IO.File]::ReadAllText($Historico) | ConvertFrom-Json) }
        $novo = [pscustomobject][ordered]@{ versao = (Get-Date -Format 'yyyy-MM-dd HH:mm'); entraram = $entraram; sairam = $sairam; atualizados = $atualizados }
        $lista = @($novo) + $lista
        $txt = ConvertTo-Json -InputObject $lista -Depth 4
        [IO.File]::WriteAllText($Historico, $txt, (New-Object Text.UTF8Encoding($false)))
        Write-Host "Guia: mods que mudaram anotados ($($entraram.Count) entraram, $($sairam.Count) sairam, $($atualizados.Count) atualizados)"
    }
}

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

    # Modo ultra leve: a leve menos Pack-UltraLeve\remover.txt e sem resourcepacks. Pronto-UltraLeve so tem o
    # manifesto; todo arquivo vem da pasta normal ou da leve (campo "o").
    $Ultra = Join-Path $Raiz 'Pack-UltraLeve'
    if (Test-Path "$Ultra\remover.txt") {
        $ProntoUltra = Join-Path (Split-Path $Raiz -Parent) 'Pronto-UltraLeve'
        New-Item -ItemType Directory -Force $ProntoUltra | Out-Null
        $tirarUltra = @{}
        Get-Content "$Ultra\remover.txt" -Encoding UTF8 | Where-Object { $_.Trim() -and -not $_.StartsWith('#') } |
            ForEach-Object { $tirarUltra[$_.Trim()] = $true }
        $faltando = @($tirarUltra.Keys | Where-Object { -not (Test-Path (Join-Path $Pronto $_)) })
        if ($faltando.Count) { Write-Warning "Pack-UltraLeve\remover.txt cita arquivos que nao estao no pack: $($faltando -join ', ')" }
        $linhasUltra = New-Object System.Collections.Generic.List[string]
        $qtdUltra = 0
        foreach ($l in $linhasLeve) {
            $rel = [regex]::Match($l, '"c": "((?:[^"\\]|\\.)*)"').Groups[1].Value.Replace('\"', '"')
            if ($tirarUltra.ContainsKey($rel) -or $rel.StartsWith('resourcepacks/')) { continue }
            if ($rel.StartsWith('mods/') -and $rel.EndsWith('.jar')) { $qtdUltra++ }
            if ($l.Contains('"o":')) { $linhasUltra.Add($l) } else { $linhasUltra.Add($l.Replace('{"c":', "{`"o`": `"Pronto-Leve/`", `"c`":")) }
        }
        $jsonUltra = "{`n  `"versao`": `"$(Get-Date -Format 'yyyy-MM-dd HH:mm')`",`n  `"minecraft`": `"1.21.1`",`n  `"neoforge`": `"21.1.267`",`n" +
                "  `"instalador`": $ver,`n  `"arquivos`": [`n" + ($linhasUltra -join ",`n") + "`n  ]`n}`n"
        [IO.File]::WriteAllText("$ProntoUltra\csmp-manifesto.json", $jsonUltra, (New-Object Text.UTF8Encoding($false)))
        Write-Host "Modo ultra leve atualizado: $ProntoUltra  ($qtdUltra mods, $($linhasUltra.Count) arquivos no manifesto)"
    }
}
$global:LASTEXITCODE = 0
