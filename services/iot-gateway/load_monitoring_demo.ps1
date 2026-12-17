$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$settingsPath = Join-Path $projectRoot '.env'
if (-not (Test-Path -LiteralPath $settingsPath)) {
    throw 'Create .env with VIFARM_DEV_EMAIL and VIFARM_DEV_PASSWORD first.'
}
Get-Content -LiteralPath $settingsPath | ForEach-Object {
    if ($_ -match '^\s*VIFARM_DEV_EMAIL=(.*)$') { $env:VIFARM_DEV_EMAIL = $matches[1].Trim().Trim('"') }
    if ($_ -match '^\s*VIFARM_DEV_PASSWORD=(.*)$') { $env:VIFARM_DEV_PASSWORD = $matches[1].Trim().Trim('"') }
}
$python = Join-Path $projectRoot '.venv\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $python)) { throw 'Install gateway dependencies in .venv first.' }
$output = & $python (Join-Path $PSScriptRoot 'simulator.py') `
    (Join-Path $PSScriptRoot 'scenarios\dev_monitoring_zone_a_72h.xlsx') --shift-to-now 2>&1
if ($LASTEXITCODE -ne 0) {
    $output | Select-Object -Last 12
    exit $LASTEXITCODE
}
$output | Select-Object -First 1
$output | Select-Object -Last 1
