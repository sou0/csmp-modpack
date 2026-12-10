param([int]$TimeoutSeg = 900, [switch]$SemSync)
# Teste de fumaca: sobe um servidor com mundo novo, confere se carrega, testa o datapack
# do Medidor de Caos por comandos, desliga e gera um relatorio.
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\comum.ps1"

$mundo = 'mundo-fumaca'
$inicio = Get-Date
$ts = Get-Date -Format 'yyyyMMdd-HHmmss'
$relDir = "$Teste\relatorios"
New-Item -ItemType Directory -Force $relDir | Out-Null
$relatorio = "$relDir\teste-create-som-$ts.txt"
$out = New-Object System.Collections.Generic.List[string]
function Say([string]$m) { Write-Host $m; $out.Add($m) }

# EULA precisa ter sido aceito por voce
$eula = "$Servidor\eula.txt"
if (-not (Test-Path $eula) -or -not (Select-String -Path $eula -Pattern '^eula=true' -Quiet)) {
    Say 'EULA do Minecraft ainda nao foi aceito. Leia https://aka.ms/MinecraftEULA e, se concordar, troque eula=false por eula=true em servidor\eula.txt'
    exit 2
}
if (Get-NetTCPConnection -LocalPort 25565 -State Listen -ErrorAction SilentlyContinue) {
    Say 'A porta 25565 ja esta em uso (outro servidor aberto?). Feche-o e tente de novo.'
    exit 2
}

# mundo novo a cada teste
$mundoDir = "$Servidor\$mundo"
if (Test-Path $mundoDir) { Remove-Item $mundoDir -Recurse -Force }
$logPath = "$Servidor\logs\latest.log"
if (Test-Path $logPath) { Remove-Item $logPath -Force -ErrorAction SilentlyContinue }

if (-not $SemSync) { Say '[1/4] Sincronizando com Pack-Direto...'; Sync-Servidor $mundo }

function Ler-Log {
    try {
        $fs = [IO.File]::Open($logPath, 'Open', 'Read', 'ReadWrite')
        $sr = New-Object IO.StreamReader($fs); $t = $sr.ReadToEnd(); $sr.Close(); return $t
    } catch { return '' }
}

Say '[2/4] Iniciando servidor (mundo novo)...'
$psi = New-Object Diagnostics.ProcessStartInfo
$psi.FileName = $Java
$psi.WorkingDirectory = $Servidor
$psi.Arguments = "@user_jvm_args.txt @$WinArgs --world $mundo nogui"
$psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
$psi.RedirectStandardInput = $true; $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
$p = [Diagnostics.Process]::Start($psi)
$outTask = $p.StandardOutput.ReadToEndAsync(); $errTask = $p.StandardError.ReadToEndAsync()
# escreve comandos em UTF-8 SEM BOM (o BOM estragava o primeiro comando)
$stdin = New-Object IO.StreamWriter($p.StandardInput.BaseStream, (New-Object Text.UTF8Encoding($false)))
$stdin.AutoFlush = $true

$sw = [Diagnostics.Stopwatch]::StartNew(); $pronto = $false
while ($sw.Elapsed.TotalSeconds -lt $TimeoutSeg -and -not $p.HasExited) {
    Start-Sleep -Seconds 3
    if ((Ler-Log) -match '\]: Done \(') { $pronto = $true; break }
}
$tempoCarga = [int]$sw.Elapsed.TotalSeconds

$testes = New-Object System.Collections.Generic.List[object]
function Cmd([string]$c, [int]$ms = 2000) {
    $antes = (Ler-Log).Length
    $stdin.WriteLine($c)
    Start-Sleep -Milliseconds $ms
    Esperar-Carga $c
    $t = Ler-Log
    if ($t.Length -gt $antes) { return $t.Substring($antes) } else { return '' }
}
function Esperar-Carga([string]$c) {
    # com muitos mods os chunks do forceload demoram a gerar; espera os 4 cantos e o meio carregarem (ate 4 min)
    if ($c -notmatch 'execute in (\S+) run forceload add (-?\d+) (-?\d+) (-?\d+) (-?\d+)') { return }
    $d = $Matches[1]; $x1 = [int]$Matches[2]; $z1 = [int]$Matches[3]; $x2 = [int]$Matches[4]; $z2 = [int]$Matches[5]
    $pontos = @(@($x1, $z1), @($x1, $z2), @($x2, $z1), @($x2, $z2), @([int](($x1 + $x2) / 2), [int](($z1 + $z2) / 2)))
    $fim = (Get-Date).AddSeconds(240)
    foreach ($pt in $pontos) {
        while ((Get-Date) -lt $fim) {
            $antes = (Ler-Log).Length
            $stdin.WriteLine("execute in $d if loaded $($pt[0]) 0 $($pt[1])")
            Start-Sleep -Milliseconds 1500
            $t = Ler-Log
            if ($t.Length -gt $antes -and $t.Substring($antes) -match 'Test passed') { break }
            Start-Sleep -Seconds 2
        }
    }
}
function Teste([string]$nome, [bool]$ok, [string]$detalhe = '') {
    $testes.Add([pscustomobject]@{ Nome = $nome; Ok = $ok; Detalhe = $detalhe })
}


if ($pronto) {
    Say "Servidor carregou em ${tempoCarga}s. Testando o Emissor de Som no Create..."
    Start-Sleep -Seconds 20
    $null = Cmd ''
    $null = Cmd 'execute in minecraft:overworld run forceload add 690 690 710 710'
    function Montar([int]$z, [string]$bloco) {
        foreach ($x in 697..699) { $null = Cmd "execute in minecraft:overworld run setblock $x 220 $z create:piston_extension_pole[facing=east]" }
        $null = Cmd "execute in minecraft:overworld run setblock 701 220 $z $bloco"
        if ($bloco -eq 'csmp:emissor_som') {
            $null = Cmd "execute in minecraft:overworld run data merge block 701 220 $z {faixas:[{id:1,nome:`"mexe`",zonas:[{dx:0.0f,rx:20.0f,ry:20.0f,rz:20.0f,cheio:0.5f}]}]}"
        }
        $null = Cmd "execute in minecraft:overworld run setblock 700 220 $z create:mechanical_piston[facing=east,axis_along_first=true]"
        Start-Sleep -Seconds 3
        $null = Cmd "execute in minecraft:overworld run setblock 700 219 $z create:creative_motor[facing=up]"
    }
    Montar 700 'csmp:emissor_som'
    Montar 710 'minecraft:stone'
    Start-Sleep -Seconds 25
    foreach ($z in 700, 710) {
        $r = Cmd "execute in minecraft:overworld run data get block 700 220 $z Running"
        Say ("z=$z piston Running: " + $r.Trim())
        $r = Cmd "execute in minecraft:overworld if block 701 220 $z minecraft:air"
        Say ("z=$z bloco saiu do lugar (701 virou ar)? " + $r.Trim())
    }
    $r = Cmd 'execute in minecraft:overworld run data get entity @e[type=create:controlled_contraption,limit=1] Contraption.Actors'
    Say ('Contraption Actors: ' + $r.Trim())
    $r = Cmd 'execute if entity @e[type=create:controlled_contraption]'
    Say ('Existe contraption controlado? ' + $r.Trim())
    $r = Cmd 'execute in minecraft:overworld run data get block 700 220 700'
    Say ('Piston emissor dados: ' + ($r.Trim() -replace '\s+', ' '))
    $stdin.WriteLine('stop')
    $null = $p.WaitForExit(120000)
    if (-not $p.HasExited) { $p.Kill() }
} else {
    Say 'Servidor nao carregou.'
    if (-not $p.HasExited) { $p.Kill() }
}
Start-Sleep -Seconds 2
Say '--- linhas do log sobre CSMP/Create ---'
$log = Ler-Log
($log -split "`n") | Where-Object { $_ -match 'Create levou|Emissor de Som|Erro ao acompanhar|SomCompat|movement|MovementBehaviour|assembl|Contraption' } | Select-Object -First 25 | ForEach-Object { Say $_.Trim().Substring(0, [Math]::Min(300, $_.Trim().Length)) }
$out | Set-Content -Encoding UTF8 $relatorio
