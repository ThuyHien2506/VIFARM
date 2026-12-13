param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$Email = $env:VIFARM_DEV_EMAIL,
    [string]$Password = $env:VIFARM_DEV_PASSWORD
)
$ErrorActionPreference = 'Stop'
if (-not $Email -or -not $Password) { throw 'Set VIFARM_DEV_EMAIL and VIFARM_DEV_PASSWORD first.' }
$token = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Email + ':' + $Password))
$headers = @{ Authorization = 'Basic ' + $token }
function PostJson([string]$path, [object]$body) {
    Invoke-RestMethod -Uri ($BaseUrl + $path) -Method Post -Headers $headers -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 5)
}
$health = Invoke-RestMethod -Uri ($BaseUrl + '/api/health')
if ($health.status -ne 'ok') { throw 'Health endpoint failed.' }
$docs = Invoke-RestMethod -Uri ($BaseUrl + '/v3/api-docs')
if (-not $docs.openapi) { throw 'OpenAPI endpoint failed.' }
$suffix = [guid]::NewGuid().ToString('N').Substring(0, 8)
$farm = PostJson '/api/farms' @{ name = "Smoke Farm $suffix"; timezone = 'Asia/Ho_Chi_Minh' }
$zone = PostJson ("/api/farms/" + $farm.id + "/zones") @{ name = 'Zone A'; area = 100 }
$cycle = PostJson ("/api/zones/" + $zone.id + "/cycles") @{
    cultivar = 'Tomato'; plantingDate = (Get-Date).ToString('yyyy-MM-dd')
}
$cycles = Invoke-RestMethod -Uri ($BaseUrl + '/api/zones/' + $zone.id + '/cycles') -Headers $headers
if ($cycles.Count -ne 1 -or $cycles[0].id -ne $cycle.id) { throw 'Crop cycle was not persisted.' }
Write-Output "PASS farm=$($farm.id) zone=$($zone.id) cycle=$($cycle.id)"
