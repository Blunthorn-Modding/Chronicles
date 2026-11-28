param(
    [string]$OutputDirectory = (Join-Path $PSScriptRoot '..\..\..\reports\last-council-acoustics-20261105\source')
)

$ErrorActionPreference = 'Stop'
$OutputDirectory = [System.IO.Path]::GetFullPath($OutputDirectory)
[System.IO.Directory]::CreateDirectory($OutputDirectory) | Out-Null

$samples = @(
    [pscustomobject]@{
        file = 'hazel.wav'
        voice = 'Microsoft Hazel Desktop - English (Great Britain)'
        text = 'The council meets at sunset. Keep the northern gate closed. Bring the sealed letter to the chancellor.'
        rate = 2
    },
    [pscustomobject]@{
        file = 'zira.wav'
        voice = 'Microsoft Zira Desktop - English (United States)'
        text = 'Our house will support the treaty. Meet me in the western chamber after the vote.'
        rate = -1
    }
)

$format = New-Object -ComObject SAPI.SpAudioFormat
# SAPI SPSTREAMFORMAT value 38 is SAFT48kHz16BitMono.
$format.Type = 38
$metadata = @()

foreach ($sample in $samples) {
    $voice = New-Object -ComObject SAPI.SpVoice
    $installedVoices = $voice.GetVoices()
    $token = $null
    for ($index = 0; $index -lt $installedVoices.Count; $index++) {
        $candidate = $installedVoices.Item($index)
        if ($candidate.GetDescription() -eq $sample.voice) {
            $token = $candidate
            break
        }
    }
    if ($null -eq $token) {
        throw "Required SAPI voice is not installed: $($sample.voice)"
    }
    $voice.Voice = $token
    $voice.Rate = $sample.rate

    $path = Join-Path $OutputDirectory $sample.file
    $stream = New-Object -ComObject SAPI.SpFileStream
    try {
        $stream.Format = $format
        $stream.Open($path, 3, $false) # SSFMCreateForWrite
        $voice.AudioOutputStream = $stream
        [void]$voice.Speak($sample.text)
    }
    finally {
        $stream.Close()
    }

    $metadata += [pscustomobject]@{
        file = $sample.file
        voice = $sample.voice
        text = $sample.text
        rate = $sample.rate
        format = 'WAVE PCM, 48000 Hz, mono, 16-bit'
        generator = 'Windows SAPI SpVoice -> SpFileStream'
    }
}

$metadata | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath (Join-Path $OutputDirectory 'metadata.json') -Encoding utf8
Write-Output "Generated $($samples.Count) SAPI speech WAV files in $OutputDirectory"
