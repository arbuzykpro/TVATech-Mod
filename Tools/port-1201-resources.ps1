# One-off resource fixes for the 1.20.1 fabric port.
$proj = "C:\Projects\TVATech-Mod"
$p = "$proj\ports\1.20.1-fabric\src\main\resources"
$enc = New-Object Text.UTF8Encoding($false)

# 1) Crafting recipes: result {"id": ...} -> {"item": ..., "count": n}
Get-ChildItem "$p\data\tvatech\recipe" -Filter "*.json" | ForEach-Object {
    $raw = [IO.File]::ReadAllText($_.FullName)
    $j = $raw | ConvertFrom-Json
    if ($j.type -eq "minecraft:crafting_shaped" -or $j.type -eq "minecraft:crafting_shapeless") {
        if ($j.result -and $j.result.id) {
            $count = if ($j.result.count) { $j.result.count } else { 1 }
            $new = '"result":  { "item":  "' + $j.result.id + '",  "count":  ' + $count + ' }'
            $raw = [regex]::Replace($raw, '(?s)"result"\s*:\s*\{[^}]*\}', $new.Replace('$','$$'))
            [IO.File]::WriteAllText($_.FullName, $raw, $enc)
            "crafting fixed: $($_.Name) -> $new"
        }
    }
    elseif ($j.type -in @("minecraft:smelting", "minecraft:blasting")) {
        if ($j.result -and $j.result.id) {
            $new = '"result":  "' + $j.result.id + '"'
            $raw = [regex]::Replace($raw, '(?s)"result"\s*:\s*\{[^}]*\}', $new.Replace('$','$$'))
            [IO.File]::WriteAllText($_.FullName, $raw, $enc)
            "cooking fixed: $($_.Name)"
        }
    }
}

# 2) Advancements: icon {"id": ...} -> {"item": ...}
Get-ChildItem "$p\data\tvatech\advancement" -Filter "*.json" | ForEach-Object {
    $raw = [IO.File]::ReadAllText($_.FullName)
    $raw = [regex]::Replace($raw, '"icon"\s*:\s*\{\s*"id"\s*:\s*"([a-z0-9_:.]+)"\s*\}', '"icon":  { "item":  "$1" }')
    if ($raw -match '"icon":  \{ "item"') {
        [IO.File]::WriteAllText($_.FullName, $raw, $enc)
        "adv icon fixed: $($_.Name)"
    }
}

# 3) Loot folder: 1.20.1 uses loot_tables (plural)
if (Test-Path "$p\data\tvatech\loot_table") {
    Move-Item "$p\data\tvatech\loot_table" "$p\data\tvatech\loot_tables" -Force
    "loot folder renamed -> loot_tables"
} else {
    "loot folder already: $(if (Test-Path "$p\data\tvatech\loot_tables") { 'loot_tables' } else { 'MISSING' })"
}

# 4) pack.mcmeta -> 1.20.1 pack format 15
$pack = "{`n  `"pack`": {`n    `"pack_format`": 15,`n    `"description`": `"TVA Tech resources`"`n  }`n}`n"
[IO.File]::WriteAllText("$p\pack.mcmeta", $pack, $enc)
"pack.mcmeta -> 15"

# 5) fabric.mod.json -> 1.20.1 deps
$fmj = [IO.File]::ReadAllText("$p\fabric.mod.json")
$fmj = $fmj -replace '"minecraft":\s*"~1\.21\.1"', '"minecraft": ">=1.20 <1.20.2"'
$fmj = $fmj -replace '"fabricloader":\s*">=0\.16\.9"', '"fabricloader": ">=0.15.0"'
$fmj = $fmj -replace '"java":\s*">=21"', '"java": ">=17"'
[IO.File]::WriteAllText("$p\fabric.mod.json", $fmj, $enc)
"fabric.mod.json deps updated"

# 6) Drop the 1.21.4+ items/ model-definitions folder (unused in 1.20.1)
if (Test-Path "$p\assets\tvatech\items") {
    Remove-Item "$p\assets\tvatech\items" -Recurse -Force
    "removed assets/tvatech/items (1.21.4+ model definitions)"
}
"ALL DONE"
