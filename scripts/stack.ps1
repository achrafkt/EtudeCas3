<#
  Démarre / arrête la pile du TP (Windows PowerShell).

    .\scripts\stack.ps1 build                 # construit dist/eureka et dist/consul
    .\scripts\stack.ps1 start eureka          # Eureka server + voiture + client
    .\scripts\stack.ps1 start consul          # Consul (Docker) + voiture + client
    .\scripts\stack.ps1 stop  voiture         # arrête un seul service (tests de panne)
    .\scripts\stack.ps1 start-one voiture eureka
    .\scripts\stack.ps1 stop  all
#>
param(
    [Parameter(Mandatory)][ValidateSet('build', 'start', 'start-one', 'stop')][string]$Action,
    [string]$Target = 'eureka',
    [string]$Mode = 'eureka'
)

$Root = Split-Path -Parent $PSScriptRoot
$Dist = Join-Path $Root 'dist'
$Logs = Join-Path $Root 'logs'
New-Item -ItemType Directory -Force $Logs | Out-Null

function Wait-Http([string]$Url, [int]$TimeoutSec = 90) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 $Url | Out-Null; return $true } catch { Start-Sleep -Milliseconds 500 }
    }
    throw "Timeout en attendant $Url"
}

function Start-Jar([string]$Name, [string]$Jar, [string]$HealthUrl) {
    $p = Start-Process java -ArgumentList '-Xms256m', '-Xmx512m', '-jar', $Jar `
        -RedirectStandardOutput (Join-Path $Logs "$Name.log") `
        -RedirectStandardError (Join-Path $Logs "$Name.err.log") `
        -WindowStyle Hidden -PassThru
    Set-Content -Encoding ascii (Join-Path $Logs "$Name.pid") $p.Id
    Wait-Http $HealthUrl | Out-Null
    Write-Host "$Name demarre (PID $($p.Id))"
}

function Stop-Named([string]$Name) {
    $pidFile = Join-Path $Logs "$Name.pid"
    if (Test-Path $pidFile) {
        $id = [int](Get-Content $pidFile)
        try { Stop-Process -Id $id -Force -ErrorAction Stop; Write-Host "$Name arrete (PID $id)" } catch {}
        Remove-Item $pidFile
    }
}

function Start-Service-Jar([string]$Name, [string]$Mode) {
    switch ($Name) {
        'voiture' { Start-Jar 'voiture' (Join-Path $Dist "$Mode\service-voiture.jar") 'http://localhost:8081/actuator/health' }
        'client'  { Start-Jar 'client'  (Join-Path $Dist "$Mode\service-client.jar")  'http://localhost:8082/actuator/health' }
        'eureka'  { Start-Jar 'eureka'  (Join-Path $Dist 'eureka-server.jar')        'http://localhost:8761/actuator/health' }
        'consul'  {
            Push-Location $Root; docker compose up -d consul | Out-Null; Pop-Location
            Wait-Http 'http://localhost:8500/v1/status/leader' | Out-Null
            Write-Host 'consul demarre (Docker)'
        }
    }
}

switch ($Action) {
    'build' {
        Push-Location $Root
        mvn -q -B package -DskipTests
        New-Item -ItemType Directory -Force "$Dist\eureka", "$Dist\consul" | Out-Null
        Copy-Item eureka-server\target\eureka-server-1.0.0.jar "$Dist\eureka-server.jar"
        Copy-Item service-voiture\target\service-voiture.jar, service-client\target\service-client.jar "$Dist\eureka"
        mvn -q -B -Pconsul package -DskipTests -pl service-voiture,service-client
        Copy-Item service-voiture\target\service-voiture.jar, service-client\target\service-client.jar "$Dist\consul"
        Pop-Location
    }
    'start' {
        # $Target = eureka | consul
        Start-Service-Jar $Target $Target
        Start-Service-Jar 'voiture' $Target
        Start-Service-Jar 'client' $Target
    }
    'start-one' { Start-Service-Jar $Target $Mode }
    'stop' {
        if ($Target -eq 'all') {
            'client', 'voiture', 'eureka' | ForEach-Object { Stop-Named $_ }
            Push-Location $Root; docker compose stop consul 2>$null | Out-Null; Pop-Location
        } elseif ($Target -eq 'consul') {
            Push-Location $Root; docker compose stop consul | Out-Null; Pop-Location
            Write-Host 'consul arrete'
        } else {
            Stop-Named $Target
        }
    }
}
