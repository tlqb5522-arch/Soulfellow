# Doc ma nguon 26.3 cho Khu vuc ghi nho (dat Bien / Bien treo). Ket qua: D:\Mod_AI\sign2_src.txt
Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = "D:\Mod_AI\sign2_src.txt"
$roots = @("D:\Mod_AI\soulfellow\.gradle\loom-cache", "$env:USERPROFILE\.gradle\caches\fabric-loom")
$want = [ordered]@{
    "net/minecraft/world/level/block/entity/SignBlockEntity.java"        = @("public .*\(|private .*\(", 14)
    "net/minecraft/world/level/block/entity/SignText.java"               = @("public .*\(", 8)
    "net/minecraft/world/level/block/StandingSignBlock.java"             = @("*", 0)
    "net/minecraft/world/level/block/CeilingHangingSignBlock.java"       = @("*", 0)
    "net/minecraft/world/level/block/SignBlock.java"                     = @("public .*\(|protected .*\(", 6)
    "net/minecraft/world/item/SignItem.java"                             = @("*", 0)
    "net/minecraft/world/item/HangingSignItem.java"                      = @("*", 0)
    "net/minecraft/world/item/Items.java"                                = @("_SIGN = |CHAIN = |STRIPPED_OAK_LOG = |STRIPPED_SPRUCE_LOG = ", 0)
    "net/minecraft/world/level/block/Blocks.java"                        = @("public static final Block (OAK|SPRUCE)_(SIGN|HANGING_SIGN) = ", 3)
    "net/minecraft/tags/ItemTags.java"                                   = @("SIGNS|HANGING_SIGNS|PLANKS =|LOGS =|CHAIN", 0)
    "net/minecraft/data/recipes/RecipeProvider.java"                     = @("void sign\(|void hangingSign\(|signBuilder|hangingSignBuilder", 12)
}
$sb = New-Object System.Text.StringBuilder
$found = @{}
$jars = foreach ($r in $roots) { if (Test-Path $r) { Get-ChildItem $r -Recurse -Filter "*sources*.jar" -ErrorAction SilentlyContinue | Where-Object { $_.Name -like "minecraft-*" } } }
foreach ($jar in $jars) {
    try { $zip = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName) } catch { continue }
    foreach ($e in $zip.Entries) {
        if (-not $want.Contains($e.FullName) -or $found.ContainsKey($e.FullName)) { continue }
        $found[$e.FullName] = $true
        $rd = New-Object System.IO.StreamReader($e.Open()); $lines = $rd.ReadToEnd() -split "`r?`n"; $rd.Close()
        $rx = $want[$e.FullName][0]; $ctx = $want[$e.FullName][1]
        [void]$sb.AppendLine("===== $($e.FullName)")
        if ($rx -eq "*") { for ($i = 0; $i -lt $lines.Count; $i++) { [void]$sb.AppendLine("$($i+1): $($lines[$i])") } }
        else {
            $keep = New-Object 'System.Collections.Generic.SortedSet[int]'
            for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match $rx) { for ($k = $i; $k -le [Math]::Min($lines.Count - 1, $i + $ctx); $k++) { [void]$keep.Add($k) } } }
            $prev = -2
            foreach ($k in $keep) { if ($k -ne $prev + 1) { [void]$sb.AppendLine("...") }; [void]$sb.AppendLine("$($k+1): $($lines[$k])"); $prev = $k }
        }
    }
    $zip.Dispose()
}
foreach ($k in $want.Keys) { if (-not $found.ContainsKey($k)) { [void]$sb.AppendLine("KHONG THAY: $k") } }
[System.IO.File]::WriteAllText($out, $sb.ToString())
Write-Host "Xong: $out"
