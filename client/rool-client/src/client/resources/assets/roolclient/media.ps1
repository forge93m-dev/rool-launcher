$ErrorActionPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, $type) {
  $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op))
  $t.Wait(-1) | Out-Null
  $t.Result
}
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType = WindowsRuntime]
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$cmd = $env:ROOL_MEDIA_CMD
while ($true) {
  $s = $mgr.GetCurrentSession()
  if ($cmd -and (Test-Path $cmd)) {
    $c = (Get-Content $cmd -Raw).Trim()
    Remove-Item $cmd -Force
    if ($s) {
      if ($c -eq 'toggle') { $null = Await ($s.TryTogglePlayPauseAsync()) ([bool]) }
      elseif ($c -eq 'next') { $null = Await ($s.TrySkipNextAsync()) ([bool]) }
      elseif ($c -eq 'prev') { $null = Await ($s.TrySkipPreviousAsync()) ([bool]) }
    }
  }
  if ($s) {
    $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
    $i = $s.GetPlaybackInfo()
    $t = $s.GetTimelineProperties()
    $playing = ([int]$i.PlaybackStatus -eq 4)
    $rate = 1.0
    if ($i.PlaybackRate) { $rate = [double]$i.PlaybackRate }
    $pos = $t.Position.TotalSeconds
    if ($playing -and $t.LastUpdatedTime) { $pos += ([DateTimeOffset]::Now - $t.LastUpdatedTime).TotalSeconds * $rate }
    $dur = $t.EndTime.TotalSeconds - $t.StartTime.TotalSeconds
    if ($dur -gt 0 -and $pos -gt $dur) { $pos = $dur }
    [pscustomobject]@{ title = [string]$p.Title; artist = [string]$p.Artist; app = [string]$s.SourceAppUserModelId; playing = $playing; pos = [math]::Round($pos, 1); dur = [math]::Round($dur, 1) } | ConvertTo-Json -Compress
  } else {
    '{"none":true}'
  }
  [Console]::Out.Flush()
  Start-Sleep -Milliseconds 200
}
