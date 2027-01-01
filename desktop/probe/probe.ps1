$ErrorActionPreference = 'Continue'; $ProgressPreference = 'SilentlyContinue'
function Sek($t) { Write-Output "`n===== $t" }
function Prof { Get-NetConnectionProfile | Format-List Name, InterfaceAlias, NetworkCategory, IPv4Connectivity, IPv6Connectivity | Out-String }
Sek 'system'; (Get-CimInstance Win32_OperatingSystem).Caption
Prof
$ix = @(Get-DnsClientServerAddress | ForEach-Object InterfaceIndex); $ad = @(Get-NetAdapter | Where-Object { $_.Status -eq 'Up' -and $ix -contains $_.ifIndex }); $ad | Format-Table Name, InterfaceDescription, ifIndex
$up = (Get-DnsClientServerAddress -AddressFamily IPv4 | Where-Object { $_.ServerAddresses } | Select-Object -First 1).ServerAddresses[0]; "upstream $up"

Sek 'dziennik DNS-Client'
wevtutil gl Microsoft-Windows-DNS-Client/Operational
wevtutil sl Microsoft-Windows-DNS-Client/Operational /e:true
$t0 = Get-Date
foreach ($i in 1..3) {
  $h = "probe$i-$(Get-Random).example.com"; $sw = [Diagnostics.Stopwatch]::StartNew()
  $p = Start-Process curl.exe -ArgumentList "-s -m 5 http://$h" -PassThru -NoNewWindow; $null = $p.Handle
  $hit = $null
  while (-not $hit -and $sw.ElapsedMilliseconds -lt 8000) {
    $hit = Get-WinEvent -FilterHashtable @{ LogName = 'Microsoft-Windows-DNS-Client/Operational'; StartTime = $t0 } -MaxEvents 60 -ErrorAction SilentlyContinue | Where-Object { $_.Message -like "*$h*" }
    Start-Sleep -Milliseconds 50 }
  "curl PID $($p.Id) host $h po $($sw.ElapsedMilliseconds) ms"
  $hit | ForEach-Object { "  id $($_.Id) pid $($_.ProcessId) utw $($_.TimeCreated.ToString('HH:mm:ss.fff')) $($_.Message.Substring(0, [Math]::Min(110, $_.Message.Length)))" }
}

Sek 'opoznienie dziennika (XPath, tylko 3006)'
foreach ($i in 1..4) {
  $h = "lat$i-$(Get-Random).example.com"; $sw = [Diagnostics.Stopwatch]::StartNew()
  $p = Start-Process curl.exe -ArgumentList "-s -m 5 http://$h" -PassThru -NoNewWindow; $null = $p.Handle; $hit = $null; $n = 0
  while (-not $hit -and $sw.ElapsedMilliseconds -lt 8000) { $n++
    $hit = Get-WinEvent -LogName 'Microsoft-Windows-DNS-Client/Operational' -FilterXPath "*[System[(EventID=3006) and Execution[@ProcessID=$($p.Id)]]]" -MaxEvents 4 -ErrorAction SilentlyContinue }
  "$h widoczne po $($sw.ElapsedMilliseconds) ms ($n odczytow): $($hit.Count)" }
($hit | Select-Object -First 1).ToXml()
"liczba zdarzen w dzienniku: $((Get-WinEvent -ListLog 'Microsoft-Windows-DNS-Client/Operational').RecordCount)"
Sek 'LocalSend'
choco install localsend -y --no-progress 2>&1 | Select-Object -Last 4
cmd /c "dir /s /b ""C:\ProgramData\chocolatey\lib\localsend"""
$exe = (Get-ChildItem "$env:ProgramFiles\LocalSend", "${env:ProgramFiles(x86)}\LocalSend", "$env:LOCALAPPDATA\Programs\LocalSend", "$env:ChocolateyInstall\lib\localsend", "$env:ChocolateyInstall\bin" -Recurse -Filter 'localsend*.exe' -ErrorAction SilentlyContinue | Select-Object -First 1).FullName
if (-not $exe) { Get-ItemProperty HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | Where-Object DisplayName -like '*LocalSend*' | Format-List DisplayName, InstallLocation, DisplayIcon; }
"exe $exe"
function LS($label) {
  Sek "LocalSend: $label"
  Get-Process localsend* -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep 1
  $py = Start-Process python -ArgumentList 'desktop/probe/mcast.py 14' -PassThru -NoNewWindow
  Start-Sleep 2; $null = Start-Process $exe -PassThru; $py.WaitForExit()
  Get-NetTCPConnection -LocalPort 53317 -State Listen -ErrorAction SilentlyContinue | Format-Table LocalAddress, LocalPort, OwningProcess
  $ip = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.*' } | Select-Object -First 1).IPAddress
  curl.exe -sk -m 5 "https://${ip}:53317/api/localsend/v2/info"; ''
  Prof
}
if ($exe) { LS 'DNS bez zmian' }

Sek 'DNS na 127.0.0.1'
Get-NetConnectionProfile | Set-NetConnectionProfile -NetworkCategory Private -ErrorAction Continue
Prof
$srv = Start-Process python -ArgumentList "desktop/probe/dns.py $up" -PassThru -WindowStyle Hidden; Start-Sleep 2
try {
  $ad | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex $_.ifIndex -ServerAddresses ('127.0.0.1', '::1') }; Clear-DnsClientCache
  foreach ($s in 3, 12, 15) { Start-Sleep $s; "po kolejnych $s s"; Prof }
  (Resolve-DnsName example.com -Type A -DnsOnly -QuickTimeout -ErrorAction SilentlyContinue).IPAddress -join ','
  if ($exe) { LS 'DNS na 127.0.0.1' }
  Sek 'bez dzialajacego serwera DNS'; Stop-Process $srv -Force; Clear-DnsClientCache
  foreach ($s in 5, 15) { Start-Sleep $s; "po kolejnych $s s"; Prof }
} finally { $ad | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex $_.ifIndex -ResetServerAddresses }; Clear-DnsClientCache }

Sek 'zapora: odczyt'
$sw = [Diagnostics.Stopwatch]::StartNew()
$fw = New-Object -ComObject HNetCfg.FwPolicy2
$r = @($fw.Rules | Where-Object { $_.ApplicationName -and $_.ApplicationName -like '*localsend*' }); "COM: $($sw.ElapsedMilliseconds) ms, regul LocalSend $($r.Count)"
$r | ForEach-Object { "$($_.Name) | dir $($_.Direction) | action $($_.Action) | prof $($_.Profiles) | proto $($_.Protocol) | on $($_.Enabled) | $($_.ApplicationName)" }
"domyslnie przychodzace (1=Domain 2=Private 4=Public):"; 1, 2, 4 | ForEach-Object { "$_ on $($fw.FirewallEnabled($_)) in $($fw.DefaultInboundAction($_)) blockAll $($fw.BlockAllInboundTraffic($_))" }
exit 0
