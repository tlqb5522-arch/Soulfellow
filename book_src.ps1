# Lấy mã nguồn 26.3 cho Sổ tay lệnh: WrittenBookContent, Filterable, DataComponents (dòng WRITTEN_BOOK_CONTENT)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = "D:\Mod_AI\book_src.txt"
$roots = @("D:\Mod_AI\soulfellow\.gradle\loom-cache", "$env:USERPROFILE\.gradle\caches\fabric-loom")
$want = @{
  "net/minecraft/world/item/component/WrittenBookContent.java" = "*";
  "net/minecraft/server/network/Filterable.java" = "*";
  "net/minecraft/core/component/DataComponents.java" = "WRITTEN_BOOK_CONTENT|CUSTOM_NAME|LORE";
}
$jars = foreach ($r in $roots) { if (Test-Path $r) { Get-ChildItem $r -Recurse -Filter "*sources*.jar" | Where-Object { $_.Name -like "minecraft-*" } } }
"" | Set-Content $out -Encoding UTF8
$done = @{}
foreach ($jar in $jars) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName)
  foreach ($e in $zip.Entries) {
    $name = $e.FullName
    $isWanted = $want.ContainsKey($name) -or ($name -like "*/Filterable.java")
    if ($isWanted -and -not $done.ContainsKey($name)) {
      $done[$name] = $true
      $reader = New-Object System.IO.StreamReader($e.Open())
      $lines = $reader.ReadToEnd() -split "`n"
      $reader.Close()
      Add-Content $out "===== $name ($($jar.Name))" -Encoding UTF8
      $pat = if ($want.ContainsKey($name)) { $want[$name] } else { "*" }
      for ($i = 0; $i -lt $lines.Length; $i++) {
        if ($pat -eq "*" -or $lines[$i] -match $pat) { Add-Content $out ("{0}: {1}" -f ($i + 1), $lines[$i].TrimEnd()) -Encoding UTF8 }
      }
    }
  }
  $zip.Dispose()
}
"Xong: $out (" + $done.Count + " file)"
