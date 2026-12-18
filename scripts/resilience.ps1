<#
  Scénarios de panne (partie F). La pile du mode choisi doit tourner.

    .\scripts\resilience.ps1 -Mode eureka -Scenario voiture     # F1
    .\scripts\resilience.ps1 -Mode eureka -Scenario discovery   # F2
    .\scripts\resilience.ps1 -Mode eureka -Scenario client      # F3

  F1/F2 : charge à 100 req/s (réparties sur rest/feign/webclient) pendant
  $Duration s ; le composant est arrêté à t=$DownAt s puis relancé à t=$UpAt s.
  La chronologie seconde par seconde va dans results/resilience-<mode>-<scenario>.csv
#>
param(
    [ValidateSet('eureka', 'consul')][string]$Mode = 'eureka',
    [ValidateSet('voiture', 'discovery', 'client')][string]$Scenario = 'voiture',
    [int]$Rate = 100,
    [int]$Duration = 60,
    [int]$DownAt = 15,
    [int]$UpAt = 30
)
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root
$stack = Join-Path $PSScriptRoot 'stack.ps1'
$csv = "results/resilience-$Mode-$Scenario.csv"
$urls = 'rest', 'feign', 'webclient' | ForEach-Object { "http://localhost:8082/api/clients/1/car/$_" }

function Test-Registered([string]$App) {
    try {
        if ($Mode -eq 'eureka') {
            $r = Invoke-RestMethod -Headers @{ Accept = 'application/json' } "http://localhost:8761/eureka/apps/$App" -TimeoutSec 2
            return ($r.application.instance | Where-Object { $_.status -eq 'UP' }).Count -gt 0
        } else {
            $r = Invoke-RestMethod "http://localhost:8500/v1/health/service/$($App.ToLower())?passing=true" -TimeoutSec 2
            return @($r).Count -gt 0
        }
    } catch { return $false }
}

if ($Scenario -eq 'client') {
    # F3 : arrêt du client, relance, mesure du temps de ré-enregistrement
    & $stack stop client
    Start-Sleep 5
    $t0 = Get-Date
    & $stack start-one client $Mode
    $up = (Get-Date) - $t0
    while (-not (Test-Registered 'SERVICE-CLIENT')) { Start-Sleep -Milliseconds 250 }
    $reg = (Get-Date) - $t0
    $ok = 0
    foreach ($u in $urls) { try { Invoke-WebRequest -UseBasicParsing $u -TimeoutSec 5 | Out-Null; $ok++ } catch {} }
    $line = "F3 [$Mode] client pret en {0:N1}s, enregistre dans le discovery en {1:N1}s, endpoints OK apres relance : $ok/3" -f $up.TotalSeconds, $reg.TotalSeconds
    Write-Host $line
    Set-Content -Encoding utf8 "results/resilience-$Mode-client.txt" $line
    return
}

$target = if ($Scenario -eq 'voiture') { 'voiture' } else { $Mode }
$job = Start-Job -ScriptBlock {
    param($root, $urls, $rate, $duration, $csv)
    Set-Location $root
    java load-test/LoadTest.java rate --urls ($urls -join ',') --rate $rate --duration $duration --csv $csv 2>&1 |
        Where-Object { $_ -notmatch 'WARNING' }
} -ArgumentList $Root, $urls, $Rate, $Duration, $csv

$start = Get-Date
Start-Sleep -Seconds $DownAt
& $stack stop $target
Write-Host ("arret de {0} a t={1:N1}s" -f $target, ((Get-Date) - $start).TotalSeconds)
Start-Sleep -Seconds ([Math]::Max(0, $UpAt - ((Get-Date) - $start).TotalSeconds))
Write-Host ("relance de {0} a t={1:N1}s" -f $target, ((Get-Date) - $start).TotalSeconds)
if ($target -eq 'consul') { & $stack start-one consul } else { & $stack start-one $target $Mode }
Write-Host ("{0} de nouveau pret a t={1:N1}s" -f $target, ((Get-Date) - $start).TotalSeconds)

Receive-Job -Wait -AutoRemoveJob $job
Write-Host "Chronologie : $csv"
