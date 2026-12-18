# demo.ps1 - start, check and stop a ShadowBase demo with one command (PowerShell, any folder):
#
#   .\scripts\demo.ps1 mock          Frontend only, sample data. No Docker, no database. Quickest.
#   .\scripts\demo.ps1 start         The whole system in Docker (first time: several minutes)
#   .\scripts\demo.ps1 status        Is everything ready? Containers, app, API, Debezium connector
#   .\scripts\demo.ps1 traffic       Start the fake production traffic (a change every 2 seconds)
#   .\scripts\demo.ps1 traffic-stop  Stop the fake traffic
#   .\scripts\demo.ps1 stop          Stop everything (the data is kept)
#
# What to click and say during the demo: docs/DEMO.md
# If PowerShell says "running scripts is disabled", use:
#   powershell -ExecutionPolicy Bypass -File .\scripts\demo.ps1 mock
param(
    [Parameter(Position = 0)]
    [ValidateSet('help', 'mock', 'start', 'status', 'traffic', 'traffic-stop', 'stop')]
    [string]$Command = 'help'
)

$Root = Split-Path $PSScriptRoot -Parent
$EnvFile = Join-Path $Root '.env'

function Show-Help {
    Write-Host 'ShadowBase demo. Usage: .\scripts\demo.ps1 <command>'
    Write-Host '  mock          frontend only, sample data (no Docker)'
    Write-Host '  start         the whole system in Docker'
    Write-Host '  status        check that everything is ready'
    Write-Host '  traffic       start fake production traffic'
    Write-Host '  traffic-stop  stop the fake traffic'
    Write-Host '  stop          stop everything (data is kept)'
    Write-Host 'Walkthrough: docs/DEMO.md'
}

# Stops with a clear message if Docker is missing or not running.
function Assert-Docker {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Write-Host 'Docker is not installed. Install Docker Desktop, or use: .\scripts\demo.ps1 mock' -ForegroundColor Red
        exit 1
    }
    docker version --format '{{.Server.Version}}' *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Host 'Docker is not running. Start Docker Desktop, wait until it is ready, and try again.' -ForegroundColor Red
        exit 1
    }
}

# A random value for a password or secret (letters a-f and digits only, so it is safe in .env).
function New-Secret {
    return ([guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N'))
}

# First time only: make .env from .env.example, with random secrets. An existing .env is kept.
function Initialize-EnvFile {
    if (Test-Path $EnvFile) { return }
    $lines = Get-Content (Join-Path $Root '.env.example') -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^(MYSQL_ROOT_PASSWORD|DEBEZIUM_DB_PASSWORD|JWT_SECRET|SHADOWBASE_SERVICE_KEY)=') {
            $Matches[1] + '=' + (New-Secret)
        } else { $_ }
    }
    # No BOM: Docker Compose would read it as part of the first line.
    [IO.File]::WriteAllLines($EnvFile, [string[]]$lines, (New-Object Text.UTF8Encoding($false)))
    Write-Host 'Created .env with random passwords (it is in .gitignore).'
}

# true if the address answers.
function Test-Url([string]$Url) {
    try {
        Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 5 | Out-Null
        return $true
    } catch { return $false }
}

function Write-Check([string]$Name, [bool]$Ok, [string]$Hint) {
    if ($Ok) { Write-Host "  [ok]   $Name" -ForegroundColor Green }
    else { Write-Host "  [wait] $Name - $Hint" -ForegroundColor Yellow }
}

function Show-Status {
    docker compose ps --format 'table {{.Name}}\t{{.Status}}'
    Write-Host ''
    Write-Check 'App        http://localhost:3000' (Test-Url 'http://localhost:3000/') 'not answering yet'
    Write-Check 'Backend    http://localhost:8080' (Test-Url 'http://localhost:8080/api/health') 'see: docker logs shadowbase-backend'
    $running = $false
    try {
        $status = Invoke-RestMethod 'http://localhost:8083/connectors/shadowbase-mysql-connector/status' -TimeoutSec 5
        $running = ($status.connector.state -eq 'RUNNING') -and (@($status.tasks | Where-Object { $_.state -eq 'RUNNING' }).Count -gt 0)
    } catch { }
    Write-Check 'Debezium connector' $running 'see: docker logs shadowbase-connector-init'
}

Push-Location $Root
try {
    switch ($Command) {
        'help' { Show-Help }

        'mock' {
            if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
                Write-Host 'Node.js is not installed (npm was not found). Install Node.js 20.19+ or 22.12+.' -ForegroundColor Red
                exit 1
            }
            Set-Location (Join-Path $Root 'frontend')
            if (-not (Test-Path 'node_modules')) { npm ci }
            Write-Host 'Sign in with the "Fill in" button. Press Ctrl+C here to stop.'
            npm run dev -- --open
        }

        'start' {
            Assert-Docker
            Initialize-EnvFile
            # Pre-fills the column usage, so "Check Risk" shows CRITICAL without waiting for traffic.
            $env:SHADOWBASE_SEED_DEMO_STATS = 'true'
            docker compose up -d --build
            if ($LASTEXITCODE -ne 0) {
                Write-Host 'The start failed. See the messages above.' -ForegroundColor Red
                exit 1
            }
            Show-Status
            Write-Host ''
            Write-Host 'Open http://localhost:3000 (admin@shadowbase.dev / admin123) and follow docs/DEMO.md.'
            Write-Host 'Something on [wait]? Give it a minute, then run: .\scripts\demo.ps1 status'
        }

        'status' { Assert-Docker; Show-Status }

        'traffic' {
            Assert-Docker
            # --no-deps: only start the generator, do not touch the running services.
            docker compose --profile traffic up -d --no-deps traffic-generator
            if ($LASTEXITCODE -ne 0) { exit 1 }
            Write-Host 'Traffic is running. Watch it: docker logs -f shadowbase-traffic-generator'
        }

        'traffic-stop' { Assert-Docker; docker compose --profile traffic stop traffic-generator }

        'stop' {
            Assert-Docker
            docker compose --profile traffic down
            Write-Host 'Stopped. The data is kept (docker compose down -v would delete it).'
        }
    }
} finally {
    Pop-Location
}
