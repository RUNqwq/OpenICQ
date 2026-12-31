param(
    [string]$Apk = (Join-Path $PSScriptRoot 'app/build/outputs/apk/debug/app-debug.apk'),
    [string]$BuildTools = 'C:\tool\Android-Sdk\build-tools\36.0.0'
)
$ErrorActionPreference = 'Stop'
$apkPath = (Resolve-Path -LiteralPath $Apk).Path
function Assert-Exact($actual, $expected, [string]$what) {
    if ($actual -cne $expected) { throw "$what mismatch: $actual" }
}
& (Join-Path $BuildTools 'apksigner.bat') verify $apkPath
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed' }
$badging = & (Join-Path $BuildTools 'aapt2.exe') dump badging $apkPath
if ($LASTEXITCODE -ne 0) { throw 'aapt2 could not read the APK' }
if (!($badging -match "^package: name='org\.runlove\.oicq'")) { throw 'Unexpected Android package' }
if (!($badging -match "^launchable-activity: name='org\.runlove\.oicq\.MainActivity'")) { throw 'Launcher activity missing' }
if ($badging -match "^uses-permission.*(MANAGE_EXTERNAL_STORAGE|READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE)") { throw 'Unexpected broad storage permission' }
$manifest = & (Join-Path $BuildTools 'aapt2.exe') dump xmltree $apkPath --file AndroidManifest.xml
if ($LASTEXITCODE -ne 0 -or !($manifest -match '="org\.runlove\.oicq\.OPEN_SETTINGS"')) { throw 'Module settings action missing' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($apkPath)
try {
    function Read-Entry([string]$name) {
        $entry = $zip.GetEntry($name)
        if ($null -eq $entry) { throw "APK entry missing: $name" }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { return $reader.ReadToEnd().Trim() -replace '\r\n', "`n" } finally { $reader.Dispose() }
    }
    Assert-Exact (Read-Entry 'META-INF/xposed/java_init.list') 'org.runlove.oicq.OpenIcqModule' 'Module entry'
    Assert-Exact (Read-Entry 'META-INF/xposed/scope.list') 'com.tencent.mobileqq' 'Static scope'
    Assert-Exact (Read-Entry 'META-INF/xposed/module.prop') "minApiVersion=102`ntargetApiVersion=102`nstaticScope=true" 'Module properties'
    $defined = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($entry in $zip.Entries | Where-Object FullName -match '^classes\d*\.dex$') {
        $stream = $entry.Open()
        $memory = [IO.MemoryStream]::new()
        try { $stream.CopyTo($memory); $dex = $memory.ToArray() } finally { $stream.Dispose(); $memory.Dispose() }
        $strings = [BitConverter]::ToUInt32($dex, 60)
        $types = [BitConverter]::ToUInt32($dex, 68)
        $count = [BitConverter]::ToUInt32($dex, 96)
        $defs = [BitConverter]::ToUInt32($dex, 100)
        for ($i = 0; $i -lt $count; $i++) {
            $type = [BitConverter]::ToUInt32($dex, $defs + 32 * $i)
            $str = [BitConverter]::ToUInt32($dex, $types + 4 * $type)
            $offset = [BitConverter]::ToUInt32($dex, $strings + 4 * $str)
            while ($dex[$offset] -ge 128) { $offset++ }
            $offset++
            $end = [Array]::IndexOf($dex, [byte]0, $offset)
            $null = $defined.Add([Text.Encoding]::ASCII.GetString($dex, $offset, $end - $offset))
        }
    }
    foreach ($class in 'Lorg/runlove/oicq/OpenIcqModule;', 'Lorg/runlove/oicq/QqQzoneTail;', 'Lorg/runlove/oicq/QqNightBlack;', 'Lorg/runlove/oicq/QqBlackStars;',
        'Lorg/runlove/oicq/QqSettingsEntry;', 'Lorg/runlove/oicq/QqQzonePublishModel;',
        'Lorg/runlove/oicq/QqQzoneTailDiagnostics;', 'Lio/github/libxposed/service/XposedService;') {
        if (!$defined.Contains($class)) { throw "Missing packaged class: $class" }
    }
    if ($defined | Where-Object { $_.StartsWith('Lio/github/libxposed/api/') }) { throw 'Framework API was packaged instead of compile-only' }
} finally { $zip.Dispose() }
Get-FileHash -LiteralPath $apkPath -Algorithm SHA256
'APK signature, launcher, permissions, module metadata, and DEX packaging verified. This does not test runtime injection.'
