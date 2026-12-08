<# :
@echo off
setlocal
chcp 65001 >nul
title More Core (MC) 一键集群配置工具
set "MC_SETUP_SCRIPT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "[Console]::InputEncoding = [System.Text.Encoding]::UTF8; [Console]::OutputEncoding = [System.Text.Encoding]::UTF8; Invoke-Expression ([System.IO.File]::ReadAllText($env:MC_SETUP_SCRIPT, [System.Text.Encoding]::UTF8))"
set "MC_EC=%ERRORLEVEL%"
echo.
if not "%MC_EC%"=="0" (
    echo [错误] 脚本执行失败，退出码: %MC_EC%
)
pause
goto :eof
#>

$ErrorActionPreference = "Stop"

function Write-Info([string]$msg) { Write-Host "[信息] $msg" -ForegroundColor Cyan }
function Write-Ok([string]$msg)   { Write-Host "[完成] $msg" -ForegroundColor Green }
function Write-Warn([string]$msg) { Write-Host "[警告] $msg" -ForegroundColor Yellow }

function Read-IntDefault([string]$prompt, [int]$defaultVal, [int]$minVal, [int]$maxVal) {
    while ($true) {
        $raw = Read-Host "$prompt [默认: $defaultVal]"
        if ([string]::IsNullOrWhiteSpace($raw)) { return $defaultVal }
        $parsed = 0
        if ([int]::TryParse($raw.Trim(), [ref]$parsed) -and $parsed -ge $minVal -and $parsed -le $maxVal) {
            return $parsed
        }
        Write-Warn "请输入 $minVal 到 $maxVal 之间的整数。"
    }
}

function Read-YesNoDefault([string]$prompt, [bool]$defaultYes) {
    $hint = if ($defaultYes) { "Y/n" } else { "y/N" }
    while ($true) {
        $raw = Read-Host "$prompt [$hint]"
        if ([string]::IsNullOrWhiteSpace($raw)) { return $defaultYes }
        switch ($raw.Trim().ToLowerInvariant()) {
            "y"   { return $true }
            "yes" { return $true }
            "n"   { return $false }
            "no"  { return $false }
            default { Write-Warn "请输入 y 或 n。" }
        }
    }
}

function Parse-CoreSpec([string]$spec, [int]$maxCoreIdx) {
    $cores = New-Object System.Collections.Generic.SortedSet[int]
    foreach ($part in ($spec -split ",")) {
        $p = $part.Trim()
        if ([string]::IsNullOrWhiteSpace($p)) { continue }
        if ($p -match '^(\d+)-(\d+)$') {
            $a = [int]$Matches[1]
            $b = [int]$Matches[2]
            if ($a -gt $b) { $tmp = $a; $a = $b; $b = $tmp }
            for ($c = $a; $c -le $b; $c++) {
                if ($c -lt 0 -or $c -gt $maxCoreIdx) {
                    throw "核心编号 $c 超出范围 (0..$maxCoreIdx)"
                }
                [void]$cores.Add($c)
            }
        } elseif ($p -match '^\d+$') {
            $c = [int]$p
            if ($c -lt 0 -or $c -gt $maxCoreIdx) {
                throw "核心编号 $c 超出范围 (0..$maxCoreIdx)"
            }
            [void]$cores.Add($c)
        } else {
            throw "无效的核心格式: '$p'（请使用如 0,1 或 0-3）"
        }
    }
    if ($cores.Count -eq 0) { throw "至少需要指定 1 个核心" }
    return @($cores)
}

function Cores-ToHexMask([int[]]$cores) {
    [uint64]$mask = 0
    foreach ($c in $cores) {
        if ($c -ge 64) {
            throw "Windows start /affinity 仅支持 0..63 号逻辑核心（当前指定了 $c）"
        }
        $mask = $mask -bor ([uint64]1 -shl $c)
    }
    return ("0x{0:X}" -f $mask)
}

function Format-CoreList([int[]]$cores) {
    return ($cores -join ",")
}

function Build-AutoCoreAssignments([int]$nodeCount, [int]$totalCores) {
    $result = @{}
    $usableCores = [Math]::Min($totalCores, 64)
    if ($usableCores -le $nodeCount) {
        for ($i = 0; $i -lt $nodeCount; $i++) {
            $result[$i] = @($i % $usableCores)
        }
        return $result
    }
    $proxyCount = if ($usableCores -ge ($nodeCount + 2)) { 2 } else { 1 }
    $result[0] = @(0..($proxyCount - 1))

    $remStart = $proxyCount
    $remCores = $usableCores - $proxyCount
    $workers = $nodeCount - 1
    $basePerWorker = [Math]::Floor($remCores / $workers)
    $extra = $remCores % $workers
    $cursor = $remStart
    for ($w = 1; $w -le $workers; $w++) {
        $take = $basePerWorker + $(if ($w -le $extra) { 1 } else { 0 })
        $result[$w] = @($cursor..($cursor + $take - 1))
        $cursor += $take
    }
    return $result
}

function Show-ChunkDomainPreview([int]$workerSize, [int]$regionSize) {
    $stepChunks = [int][Math]::Pow(2, $regionSize)
    $stepBlocks = $stepChunks * 16
    Write-Host ""
    Write-Info "当前分片预览 (worker_size=$workerSize, region_size=$regionSize, 每环步长=$stepChunks 区块 / $stepBlocks 方块)："
    for ($w = 1; $w -le $workerSize; $w++) {
        $outerC = $w * $stepChunks
        $outerB = $w * $stepBlocks
        if ($w -eq 1 -and $workerSize -eq 1) {
            Write-Host "  - Worker 1 : 负责全图全部区块"
        } elseif ($w -eq 1) {
            Write-Host ("  - Worker 1 (中心区) : 区块 [{0}..{1}] x [{0}..{1}]  (约 {2}..{3} 方块)" -f (-$stepChunks), ($stepChunks - 1), (-$stepBlocks), ($stepBlocks - 1))
        } elseif ($w -lt $workerSize) {
            $innerC = ($w - 1) * $stepChunks
            $innerB = ($w - 1) * $stepBlocks
            Write-Host ("  - Worker {0} (第 {0} 环) : 外框区块 [{1}..{2}] 减去内框 [{3}..{4}]  (外框方块 {5}..{6})" -f $w, (-$outerC), ($outerC - 1), (-$innerC), ($innerC - 1), (-$outerB), ($outerB - 1))
        } else {
            $innerC = ($w - 1) * $stepChunks
            $innerB = ($w - 1) * $stepBlocks
            Write-Host ("  - Worker {0} (最外环) : 区块 [{1}..{2}] 之外的所有区域  (即 |X|或|Z| >= {3} 格外)" -f $w, (-$innerC), ($innerC - 1), $innerB)
        }
    }
}

function Set-PropertyValue([string]$filePath, [string]$key, [string]$value) {
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    $lines = New-Object System.Collections.Generic.List[string]
    if (Test-Path $filePath) {
        foreach ($line in [System.IO.File]::ReadAllLines($filePath, $utf8NoBom)) {
            $lines.Add($line)
        }
    }
    $updated = $false
    $escapedKey = [Regex]::Escape($key)
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "^\s*$escapedKey\s*=") {
            $lines[$i] = "$key=$value"
            $updated = $true
            break
        }
    }
    if (-not $updated) {
        $lines.Add("$key=$value")
    }
    [System.IO.File]::WriteAllLines($filePath, $lines, $utf8NoBom)
}

function Get-PropertyValue([string]$filePath, [string]$key, [string]$defaultVal) {
    if (-not (Test-Path $filePath)) { return $defaultVal }
    $escapedKey = [Regex]::Escape($key)
    foreach ($line in Get-Content $filePath -Encoding UTF8) {
        if ($line -match "^\s*$escapedKey\s*=\s*(.*)$") {
            $v = $Matches[1].Trim()
            if (-not [string]::IsNullOrWhiteSpace($v)) { return $v }
        }
    }
    return $defaultVal
}

function Write-DslToml(
    [string]$filePath,
    [bool]$isProxy,
    [int]$workerId,
    [bool]$logTickTime,
    [int]$workerSize,
    [int]$regionSize,
    [int]$thisPort,
    [string[]]$connections
) {
    $parent = Split-Path -Parent $filePath
    if (-not (Test-Path $parent)) { New-Item -ItemType Directory -Path $parent -Force | Out-Null }
    $connQuoted = ($connections | ForEach-Object { "`"$_`"" }) -join ", "
    $content = @"
[Server]
is_proxy = $($isProxy.ToString().ToLowerInvariant())
worker_id = $workerId
log_tick_time = $($logTickTime.ToString().ToLowerInvariant())

[Nodes]
worker_size = $workerSize
region_size = $regionSize

["Auto start"]
use_arbiter = false
arbiter_addr = "http://localhost:8080"
this_port = $thisPort
connections = [$connQuoted]

[Tests]
auto_tp = false
tp_range = 1920
"@
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($filePath, $content, $utf8NoBom)
}

function Detect-LaunchCommand([string]$serverDir) {
    if (Test-Path (Join-Path $serverDir "run.bat")) {
        return "call run.bat nogui"
    }
    if (Test-Path (Join-Path $serverDir "start.bat")) {
        return "call start.bat"
    }
    $serverJar = Get-ChildItem -Path $serverDir -Filter "*.jar" -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch 'installer' } |
        Select-Object -First 1
    if ($serverJar) {
        return "java -Xms2G -Xmx4G -jar `"$($serverJar.Name)`" nogui"
    }
    return "call run.bat nogui"
}

function Copy-ServerFiles([string]$srcDir, [string]$dstDir, [bool]$copyWorld) {
    if (-not (Test-Path $dstDir)) {
        New-Item -ItemType Directory -Path $dstDir -Force | Out-Null
    }
    $excludeDirs = @("workers", "logs", "crash-reports", "backups", ".git")
    if (-not $copyWorld) {
        $excludeDirs += "world"
    }
    $excludeFiles = @("setup-cluster.bat", "setup-cluster.sh", "start-proxy.bat", "start-all.bat", "start-all.sh")

    $robocopyArgs = @(
        $srcDir,
        $dstDir,
        "/E",
        "/R:2",
        "/W:1",
        "/NFL",
        "/NDL",
        "/NJH",
        "/NJS",
        "/NP",
        "/XD"
    ) + $excludeDirs + @("/XF") + $excludeFiles

    & robocopy @robocopyArgs | Out-Null
    $rc = $LASTEXITCODE
    if ($rc -ge 8) {
        throw "robocopy 复制目录失败 ($srcDir -> $dstDir)，退出码: $rc"
    }
}

# ==================== Main ====================
$baseDir = Split-Path -Parent $env:MC_SETUP_SCRIPT
Set-Location $baseDir

Write-Host "============================================================" -ForegroundColor White
Write-Host "   More Core (MC) — 分布式 NeoForge 集群一键配置工具" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor White
Write-Info "当前基准服务端目录: $baseDir"
Write-Host "  (提示: 本目录将作为 Master Proxy，其余 Worker 将生成在 workers\worker-1..N)"

$modsDir = Join-Path $baseDir "mods"
if (-not (Test-Path $modsDir)) {
    Write-Warn "未检测到 mods\ 目录，请确认已将本脚本放到 NeoForge 服务端文件夹内（与 run.bat、mods 同级）！"
    if (-not (Read-YesNoDefault "是否仍要继续配置？" $false)) { exit 0 }
} else {
    $mcMod = Get-ChildItem -Path $modsDir -Filter "*.jar" -File | Where-Object { $_.Name -match 'dsl|more-core' } | Select-Object -First 1
    if ($mcMod) {
        Write-Ok "已检测到模组文件: $($mcMod.Name)"
    } else {
        Write-Warn "mods\ 目录中未检测到 dsl-*.jar（More Core），请确认已放入对应版本模组。"
        if (-not (Read-YesNoDefault "是否仍要继续配置？" $true)) { exit 0 }
    }
}

$cpuCount = [Environment]::ProcessorCount
if ($cpuCount -lt 1) { $cpuCount = 1 }
$maxCoreIdx = $cpuCount - 1
Write-Info "检测到本机逻辑 CPU 核心数: $cpuCount（核心编号范围: 0..$maxCoreIdx）"

Write-Host ""
$workerSize = Read-IntDefault "1) 请输入需要创建的 Worker 数量 (建议: 2~4，不超过物理核心数)" 2 1 64

Write-Host ""
Write-Host "2) 调整每个 Worker（核心节点）负责的区块范围 (region_size，每环宽度 = 2^region_size 区块)：" -ForegroundColor Cyan
Write-Host "   - region_size = 2 : 每环  4 区块 (约  64 格步长) -> 适合近距离测试跨界迁移"
Write-Host "   - region_size = 3 : 每环  8 区块 (约 128 格步长) -> 适合小型本地测试服"
Write-Host "   - region_size = 4 : 每环 16 区块 (约 256 格步长) -> 适合中小规模生存服"
Write-Host "   - region_size = 5 : 每环 32 区块 (约 512 格步长) -> [推荐默认值] 平衡负载且减少频繁跨界"
Write-Host "   - region_size = 6 : 每环 64 区块 (约1024 格步长) -> 适合大地图分散探索服"
while ($true) {
    $regionSize = Read-IntDefault "请输入 region_size (0..16)" 5 0 16
    Show-ChunkDomainPreview $workerSize $regionSize
    if (Read-YesNoDefault "是否使用以上区块分片范围？" $true) { break }
}

Write-Host ""
$proxyPropsPath = Join-Path $baseDir "server.properties"
$defaultProxyGamePort = [int](Get-PropertyValue $proxyPropsPath "server-port" "25565")
$proxyGamePort = Read-IntDefault "3) 请输入 Proxy 对外游戏端口 (玩家连接端口)" $defaultProxyGamePort 1 65535
$baseTunnelPort = Read-IntDefault "4) 请输入 Worker 1 内部隧道起始端口 (后续 Worker 依次 +1)" 25566 1024 (65535 - $workerSize)
$baseWorkerGamePort = Read-IntDefault "5) 请输入 Worker 1 内部 MC 端口 (仅本地占位，后续依次 +1)" 25571 1024 (65535 - $workerSize)

Write-Host ""
Write-Host "6) 基础访问控制设置（统一在 Proxy 生效，所有 Worker 自动关闭直连鉴权）：" -ForegroundColor Cyan
$curOnline = (Get-PropertyValue $proxyPropsPath "online-mode" "true").ToLowerInvariant() -eq "true"
$proxyOnlineMode = Read-YesNoDefault "   - 是否开启正版验证 (online-mode)？(选 N 允许离线/内网测试账号)" $curOnline

$curWhitelist = (Get-PropertyValue $proxyPropsPath "white-list" "false").ToLowerInvariant() -eq "true"
Write-Host "     (提示: MC 26.3 默认开启白名单；公开或测试服未加白会提示 Not white-listed)" -ForegroundColor DarkGray
$proxyWhitelist = Read-YesNoDefault "   - 是否开启白名单 (white-list)？(开启后需在 Proxy 控制台 /whitelist add <玩家>)" $curWhitelist
$proxyEnforceWhitelist = $false
if ($proxyWhitelist) {
    $curEnforce = (Get-PropertyValue $proxyPropsPath "enforce-whitelist" "false").ToLowerInvariant() -eq "true"
    $proxyEnforceWhitelist = Read-YesNoDefault "   - 是否开启 enforce-whitelist (重载白名单时立即踢出未加白在线玩家)？" $curEnforce
}

$hasWorld = Test-Path (Join-Path $baseDir "world")
$copyWorld = $false
if ($hasWorld) {
    Write-Host ""
    $copyWorld = Read-YesNoDefault "7) 检测到现有 world\ 存档，是否复制到各 Worker？(选 N 则各 Worker 按同一种子独立生成)" $false
}

Write-Host ""
Write-Host "8) 请选择进程绑定 CPU 核心 (CPU Affinity) 方式：" -ForegroundColor Cyan
Write-Host "   [1] 自动平均分配核心给 Proxy 与各个 Worker（推荐）"
Write-Host "   [2] 手动为 Proxy 与每个 Worker 分别指定核心（如 0,1 或 2-5）"
Write-Host "   [3] 不绑定核心（由操作系统自由调度）"
$bindChoice = Read-IntDefault "请选择 (1/2/3)" 1 1 3

$coreMap = @{}
if ($bindChoice -eq 1) {
    $coreMap = Build-AutoCoreAssignments ($workerSize + 1) $cpuCount
} elseif ($bindChoice -eq 2) {
    while ($true) {
        try {
            $rawP = Read-Host "请输入 Proxy 绑定的核心 (0..$maxCoreIdx，例如 0,1 或 0-1)"
            $coreMap[0] = Parse-CoreSpec $rawP $maxCoreIdx
            break
        } catch { Write-Warn $_.Exception.Message }
    }
    for ($w = 1; $w -le $workerSize; $w++) {
        while ($true) {
            try {
                $rawW = Read-Host "请输入 Worker $w 绑定的核心 (0..$maxCoreIdx，例如 2-7)"
                $coreMap[$w] = Parse-CoreSpec $rawW $maxCoreIdx
                break
            } catch { Write-Warn $_.Exception.Message }
        }
    }
}

$launchCmd = Detect-LaunchCommand $baseDir
Write-Info "检测到服务端启动命令: $launchCmd"

$connections = @()
for ($w = 1; $w -le $workerSize; $w++) {
    $tPort = $baseTunnelPort + $w - 1
    $connections += "127.0.0.1:$tPort`:$w"
}

# 1. 配置当前目录作为 Proxy
Write-Info "正在将当前目录配置为 Master Proxy..."
$eulaPath = Join-Path $baseDir "eula.txt"
if (-not (Test-Path $eulaPath)) {
    [System.IO.File]::WriteAllText($eulaPath, "eula=true`r`n", (New-Object System.Text.UTF8Encoding($false)))
}
Set-PropertyValue $proxyPropsPath "server-port" "$proxyGamePort"
Set-PropertyValue $proxyPropsPath "online-mode" ($proxyOnlineMode.ToString().ToLowerInvariant())
Set-PropertyValue $proxyPropsPath "white-list" ($proxyWhitelist.ToString().ToLowerInvariant())
Set-PropertyValue $proxyPropsPath "enforce-whitelist" ($proxyEnforceWhitelist.ToString().ToLowerInvariant())
Write-DslToml (Join-Path $baseDir "config\dsl-server.toml") $true 0 $false $workerSize $regionSize $proxyGamePort $connections

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$proxyAffFlag = ""
$proxyCoreNote = "未绑定（系统默认）"
if ($coreMap.ContainsKey(0)) {
    $hex = Cores-ToHexMask $coreMap[0]
    $proxyAffFlag = "/affinity $hex "
    $proxyCoreNote = "核心 $(Format-CoreList $coreMap[0]) (掩码 $hex)"
}
$startProxyBat = @"
@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo [More Core] 启动 Master Proxy（$proxyCoreNote）...
start "MoreCore-Proxy" $proxyAffFlag cmd /k "$launchCmd"
"@
[System.IO.File]::WriteAllText((Join-Path $baseDir "start-proxy.bat"), $startProxyBat, $utf8NoBom)

# 2. 复制服务端文件并生成每个 Worker
$workersRoot = Join-Path $baseDir "workers"
if (-not (Test-Path $workersRoot)) {
    New-Item -ItemType Directory -Path $workersRoot -Force | Out-Null
}

$workerNotes = @()
for ($w = 1; $w -le $workerSize; $w++) {
    $wDir = Join-Path $workersRoot "worker-$w"
    $tPort = $baseTunnelPort + $w - 1
    $gPort = $baseWorkerGamePort + $w - 1
    Write-Info "正在复制服务端文件与模组到 workers\worker-$w ..."
    Copy-ServerFiles $baseDir $wDir $copyWorld

    $wEula = Join-Path $wDir "eula.txt"
    Set-PropertyValue $wEula "eula" "true"

    $wProps = Join-Path $wDir "server.properties"
    Set-PropertyValue $wProps "server-port" "$gPort"
    Set-PropertyValue $wProps "online-mode" "false"
    Set-PropertyValue $wProps "white-list" "false"
    Set-PropertyValue $wProps "enforce-whitelist" "false"

    Write-DslToml (Join-Path $wDir "config\dsl-server.toml") $false $w $true $workerSize $regionSize $tPort $connections

    $wAffFlag = ""
    $wCoreNote = "未绑定（系统默认）"
    if ($coreMap.ContainsKey($w)) {
        $hex = Cores-ToHexMask $coreMap[$w]
        $wAffFlag = "/affinity $hex "
        $wCoreNote = "核心 $(Format-CoreList $coreMap[$w]) (掩码 $hex)"
    }
    $startWorkerBat = @"
@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo [More Core] 启动 Worker $w（$wCoreNote，隧道端口 $tPort）...
start "MoreCore-Worker-$w" $wAffFlag cmd /k "$launchCmd"
"@
    [System.IO.File]::WriteAllText((Join-Path $wDir "start-worker-$w.bat"), $startWorkerBat, $utf8NoBom)
    $workerNotes += "  - Worker $w : workers\worker-$w | 隧道端口=$tPort | MC端口=$gPort | $wCoreNote"
}

# 3. 生成总启动脚本 start-all.bat
$startWorkersLines = @()
for ($w = 1; $w -le $workerSize; $w++) {
    $startWorkersLines += "call `"%~dp0workers\worker-$w\start-worker-$w.bat`""
}
$startAllBat = @"
@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo ============================================================
echo   More Core (MC) 一键启动集群（共 $workerSize 个 Worker + 1 个 Proxy）
echo ============================================================
echo [1/2] 正在启动全部 Worker 节点...
$($startWorkersLines -join "`r`n")
echo.
echo 请等待所有 Worker 窗口均显示 "Done (...)!" 后，按任意键继续启动 Proxy...
pause >nul
echo [2/2] 正在启动 Master Proxy...
call "%~dp0start-proxy.bat"
echo 集群启动指令已全部发出！客户端可连接端口: $proxyGamePort
pause
"@
[System.IO.File]::WriteAllText((Join-Path $baseDir "start-all.bat"), $startAllBat, $utf8NoBom)

Write-Host ""
Write-Ok "集群配置全部完成！"
Write-Host "  - Master Proxy : 当前目录 ($baseDir) | 游戏端口=$proxyGamePort | online-mode=$proxyOnlineMode | white-list=$proxyWhitelist | $proxyCoreNote"
foreach ($n in $workerNotes) { Write-Host $n }
Write-Host ""
Write-Info "运维提示："
Write-Host "  - 白名单与黑名单封禁（/whitelist、/ban、/ban-ip）请在 Proxy 窗口操作。"
Write-Host "  - 游戏内 OP 权限（/op）需在各个 Worker 窗口同步或统一维护 ops.json。"
Write-Info "接下来只需双击运行 [start-all.bat] 即可按正确顺序启动全集群。"
