# Trích mã nguồn 26.3 cần cho việc đưa bạn đồng hành qua cổng.
# Chạy: powershell -ExecutionPolicy Bypass -File .\portal_api.ps1
# Kết quả: D:\Mod_AI\portal_api.txt
Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = "D:\Mod_AI\portal_api.txt"
Set-Content -Path $out -Value "" -Encoding UTF8

# Tên file -> @(regex, số dòng kèm theo); "*" = cả file
$targets = [ordered]@{
    "TeleportTransition.java"           = @("*", 0)
    "Entity.java"                       = @("public .*teleport|canUsePortal|handlePortal|removeAfterChangingDimensions|public .* changeDimension", 4)
    "EndPortalBlock.java"               = @("getPortalDestination", 30)
    "ServerEntityWorldChangeEvents.java" = @("*", 0)
}

$roots = @(
    (Join-Path (Get-Location) ".gradle\loom-cache"),
    "D:\Mod_AI\soulfellow\.gradle\loom-cache",
    (Join-Path $env:USERPROFILE ".gradle\caches\fabric-loom"),
    (Join-Path $env:USERPROFILE ".gradle\caches\modules-2\files-2.1\net.fabricmc.fabric-api")
)
$jars = @()
foreach ($r in $roots) {
    if (Test-Path $r) {
        $jars += Get-ChildItem -Path $r -Recurse -Filter "*sources*.jar" -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like "minecraft-*" -or $_.Name -like "fabric-entity-events-v1*" }
    }
}
$jars = $jars | Sort-Object FullName -Unique
Add-Content -Path $out -Value ("Jar tim thay: " + ($jars | ForEach-Object { $_.Name }) -join ", ") -Encoding UTF8

$found = @{}
foreach ($jar in $jars) {
    $zip = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName)
    try {
        foreach ($entry in $zip.Entries) {
            $name = $entry.Name
            if (-not $targets.Contains($name) -or $found.ContainsKey($entry.FullName)) { continue }
            $found[$entry.FullName] = $true
            $reader = New-Object System.IO.StreamReader($entry.Open())
            $lines = $reader.ReadToEnd() -split "`n"
            $reader.Close()
            Add-Content -Path $out -Value "`n===== $($entry.FullName)  [$($jar.Name)] =====" -Encoding UTF8
            $pattern = $targets[$name][0]; $ctx = $targets[$name][1]
            if ($pattern -eq "*") {
                Add-Content -Path $out -Value ($lines -join "`n") -Encoding UTF8
            } else {
                $keep = @{}
                for ($i = 0; $i -lt $lines.Length; $i++) {
                    if ($lines[$i] -match $pattern) {
                        for ($j = [Math]::Max(0, $i - 1); $j -le [Math]::Min($lines.Length - 1, $i + $ctx); $j++) { $keep[$j] = $true }
                    }
                }
                $prev = -2
                foreach ($k in ($keep.Keys | Sort-Object)) {
                    if ($k -ne $prev + 1) { Add-Content -Path $out -Value "-----" -Encoding UTF8 }
                    Add-Content -Path $out -Value ("{0,5}: {1}" -f ($k + 1), $lines[$k].TrimEnd()) -Encoding UTF8
                    $prev = $k
                }
            }
        }
    } finally { $zip.Dispose() }
}
Write-Host "Xong: $out"
