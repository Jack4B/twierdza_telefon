$ErrorActionPreference = 'Continue'; $ProgressPreference = 'SilentlyContinue'
function Sek($t) { Write-Output "`n===== $t" }
function Prof { Get-NetConnectionProfile | Format-List Name, InterfaceAlias, NetworkCategory, IPv4Connectivity, IPv6Connectivity | Out-String }
Sek 'system'; (Get-CimInstance Win32_OperatingSystem).Caption
Prof
$ix = @(Get-DnsClientServerAddress | ForEach-Object InterfaceIndex); $ad = @(Get-NetAdapter | Where-Object { $_.Status -eq 'Up' -and $ix -contains $_.ifIndex }); $ad | Format-Table Name, InterfaceDescription, ifIndex
$up = (Get-DnsClientServerAddress -AddressFamily IPv4 | Where-Object { $_.ServerAddresses } | Select-Object -First 1).ServerAddresses[0]; "upstream $up"

Sek 'LocalSend'
choco install localsend -y --no-progress 2>&1 | Select-Object -Last 4
$exe = (Get-ChildItem "$env:ProgramFiles\LocalSend", "${env:ProgramFiles(x86)}\LocalSend", "$env:LOCALAPPDATA\Programs\LocalSend", "$env:ChocolateyInstall\lib\localsend", "$env:ChocolateyInstall\bin" -Recurse -Filter 'localsend*.exe' -ErrorAction SilentlyContinue | Select-Object -First 1).FullName
if (-not $exe) { Get-ItemProperty HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | Where-Object DisplayName -like '*LocalSend*' | Format-List DisplayName, InstallLocation, DisplayIcon; }
"exe $exe"
$ip = (Get-NetIPAddress -AddressFamily IPv4 -InterfaceAlias 'Ethernet*' | Select-Object -First 1).IPAddress; "ip $ip"
$inet = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings'
function Proba($label) {
  Sek "LocalSend: $label"
  Get-Process localsend* -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep 1
  $null = Start-Process $exe -PassThru; Start-Sleep 6
  Get-NetTCPConnection -LocalPort 53317 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { "  slucha $($_.LocalAddress) proces $((Get-Process -Id $_.OwningProcess).Path)" }
  python desktop/probe/peer.py $ip
}
if ($exe) { Proba 'DNS bez zmian' }

Sek 'DNS na 127.0.0.1'
Get-NetConnectionProfile | Set-NetConnectionProfile -NetworkCategory Private -ErrorAction Continue
Prof
$srv = Start-Process python -ArgumentList "desktop/probe/dns.py $up" -PassThru -WindowStyle Hidden; Start-Sleep 2
try {
  $ad | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex $_.ifIndex -ServerAddresses ('127.0.0.1', '::1') }; Clear-DnsClientCache
  Start-Sleep 3; Prof
  (Resolve-DnsName example.com -Type A -DnsOnly -QuickTimeout -ErrorAction SilentlyContinue).IPAddress -join ','
  if ($exe) { Proba 'DNS na 127.0.0.1' }
  if ($exe) {
    Set-ItemProperty $inet AutoConfigURL 'http://127.0.0.1:8899/proxy.pac?v=1'; Proba 'DNS + skrypt proxy (PAC) Tarczy'; Remove-ItemProperty $inet AutoConfigURL
    Set-ItemProperty $inet ProxyEnable 1; Set-ItemProperty $inet ProxyServer '127.0.0.1:9'; Proba 'serwer proxy w Windows (inny program)'; Set-ItemProperty $inet ProxyEnable 0; Remove-ItemProperty $inet ProxyServer
    Stop-Process $srv -Force; Clear-DnsClientCache; Proba 'DNS na 127.0.0.1, serwer nie dziala'
  }
} finally { $ad | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex $_.ifIndex -ResetServerAddresses }; Clear-DnsClientCache }

Sek 'zapora: odczyt'
$sw = [Diagnostics.Stopwatch]::StartNew()
$fw = New-Object -ComObject HNetCfg.FwPolicy2
$r = @($fw.Rules | Where-Object { $_.ApplicationName -and $_.ApplicationName -like '*localsend*' }); "COM: $($sw.ElapsedMilliseconds) ms, regul LocalSend $($r.Count)"
$r | ForEach-Object { "$($_.Name) | dir $($_.Direction) | action $($_.Action) | prof $($_.Profiles) | proto $($_.Protocol) | on $($_.Enabled) | $($_.ApplicationName)" }
"domyslnie przychodzace (1=Domain 2=Private 4=Public):"; 1, 2, 4 | ForEach-Object { "$_ on $($fw.FirewallEnabled($_)) in $($fw.DefaultInboundAction($_)) blockAll $($fw.BlockAllInboundTraffic($_))" }
exit 0
