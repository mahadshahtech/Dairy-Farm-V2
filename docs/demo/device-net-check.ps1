$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
Write-Host "=== reverse list ==="
& $adb reverse --list
Write-Host "=== LAN TCP probe ==="
& $adb shell "toybox nc -w 3 192.168.100.108 3010; echo LAN_EXIT:$?"
Write-Host "=== reverse HTTP /health ==="
$req = "GET /health HTTP/1.0`r`nHost: 127.0.0.1`r`n`r`n"
$tmp = Join-Path $env:TEMP "df_health_req.txt"
[System.IO.File]::WriteAllText($tmp, $req)
& $adb push $tmp /data/local/tmp/df_health_req.txt | Out-Null
& $adb shell "toybox nc -w 3 127.0.0.1 3010 < /data/local/tmp/df_health_req.txt | head -c 300"
Write-Host ""
Write-Host "=== LAN HTTP /health ==="
$req2 = "GET /health HTTP/1.0`r`nHost: 192.168.100.108`r`n`r`n"
[System.IO.File]::WriteAllText($tmp, $req2)
& $adb push $tmp /data/local/tmp/df_health_req.txt | Out-Null
& $adb shell "toybox nc -w 3 192.168.100.108 3010 < /data/local/tmp/df_health_req.txt | head -c 300"
Write-Host ""
