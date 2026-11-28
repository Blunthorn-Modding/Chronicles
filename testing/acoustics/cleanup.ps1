$ErrorActionPreference='Stop'
$workspace=[System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..\..'))
$expected=Join-Path $workspace 'test-runs\acoustics-20261105'
$report=Join-Path $workspace 'reports\last-council-acoustics-20261105'
if(-not (Test-Path -LiteralPath (Join-Path $report '.acoustics-fixture') -PathType Leaf)){throw 'Acoustic test marker missing'}
$tcp=[System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,25575)
$udp=[System.Net.Sockets.UdpClient]::new()
try {$tcp.Start(); $udp.Client.Bind([System.Net.IPEndPoint]::new([System.Net.IPAddress]::Loopback,24455))}
finally {$tcp.Stop();$udp.Dispose()}
if(Test-Path -LiteralPath $expected){
 $actual=(Resolve-Path -LiteralPath $expected).Path
 if($actual -ne $expected -or -not $actual.StartsWith((Join-Path $workspace 'test-runs\'),[StringComparison]::OrdinalIgnoreCase)){throw 'Unexpected cleanup path'}
 if((Get-Item -LiteralPath $actual).Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'Fixture root is a reparse point'}
 $links=Get-ChildItem -LiteralPath $actual -Recurse -Force -Attributes ReparsePoint
 if($links){throw 'Fixture contains a reparse point; refusing traversal'}
 $files=@(Get-ChildItem -LiteralPath $actual -Recurse -Force -File)
 $bytes=($files|Measure-Object Length -Sum).Sum
 Remove-Item -LiteralPath $actual -Recurse -Force
 [pscustomobject]@{result='PASS';removed=$actual;files=$files.Count;logical_bytes=$bytes;ports_closed=@(25575,24455);retained='WAVs, source speech, configs, compact reports and test logs'}|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'cleanup.json')
 Write-Output "Removed only disposable acoustic runtime: $actual"
}
