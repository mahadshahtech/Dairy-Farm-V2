$ErrorActionPreference = "Continue"
$base = "http://192.168.100.108:3010"
$body = '{"identifier":"demo.owner.1793300153732@dairyfarm.demo","password":"DemoFarm2026!"}'
$login = Invoke-RestMethod -Uri "$base/v1/auth/login" -Method POST -ContentType "application/json" -Body $body
$token = $login.accessToken
$headers = @{ Authorization = "Bearer $token" }
Write-Host "LOGIN_OK farm=$($login.farm.name) id=$($login.farm.id)"

$customers = Invoke-RestMethod -Uri "$base/v1/customers" -Headers $headers
$customerId = $customers.customers[0].id
Write-Host "CUSTOMER0=$customerId name=$($customers.customers[0].name)"

$paths = @(
  "/health",
  "/v1/me",
  "/v1/cattle",
  "/v1/customers",
  "/v1/milk-sales",
  "/v1/payments?customerId=$customerId",
  "/v1/expenses",
  "/v1/expense-categories",
  "/v1/health-events",
  "/v1/breeding-events",
  "/v1/feed-types",
  "/v1/alerts",
  "/v1/finance/pnl",
  "/v1/reports/types",
  "/v1/team/members"
)

foreach ($p in $paths) {
  try {
    $r = Invoke-WebRequest -Uri "$base$p" -Headers $headers -UseBasicParsing -TimeoutSec 15
    Write-Host "OK $($r.StatusCode) $p"
  } catch {
    $code = $_.Exception.Response.StatusCode.value__
    Write-Host "FAIL $code $p"
  }
}

$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb reverse tcp:3010 tcp:3010 | Out-Null
$tmp = Join-Path $env:TEMP "df_req.bin"
[IO.File]::WriteAllBytes($tmp, [Text.Encoding]::ASCII.GetBytes("GET /health HTTP/1.0`r`nHost: 127.0.0.1`r`n`r`n"))
& $adb push $tmp /data/local/tmp/df_req.bin | Out-Null
Write-Host "=== DEVICE via adb reverse ==="
& $adb shell "cat /data/local/tmp/df_req.bin | toybox nc -w 3 127.0.0.1 3010" | Select-Object -First 6
Write-Host "=== DEVICE via LAN IP ==="
[IO.File]::WriteAllBytes($tmp, [Text.Encoding]::ASCII.GetBytes("GET /health HTTP/1.0`r`nHost: 192.168.100.108`r`n`r`n"))
& $adb push $tmp /data/local/tmp/df_req.bin | Out-Null
& $adb shell "cat /data/local/tmp/df_req.bin | toybox nc -w 3 192.168.100.108 3010" | Select-Object -First 6
