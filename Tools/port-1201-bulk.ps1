# Bulk 1.20.1 flavor pass over the port's java tree.
$proj = "C:\Projects\TVATech-Mod"
$enc = New-Object Text.UTF8Encoding($false)
$files = Get-ChildItem "$proj\ports\1.20.1-fabric\src\main\java\com\tvatech" -Recurse -Filter "*.java"
foreach ($f in $files) {
    $c = [IO.File]::ReadAllText($f.FullName)
    $orig = $c
    # x.serverLevel() -> ((ServerLevel) x.level())
    $c = [regex]::Replace($c, '([A-Za-z0-9_.]+)\.serverLevel\(\)', '((ServerLevel) $1.level())')
    # getAllLevels -> getLevels
    $c = $c.Replace('getAllLevels()', 'getLevels()')
    # ResourceLocation.fromNamespaceAndPath(a, b) -> new ResourceLocation(a, b)
    $c = $c.Replace('ResourceLocation.fromNamespaceAndPath(', 'new ResourceLocation(')
    # onGround method -> field
    $c = $c.Replace('.onGround()', '.onGround')
    if ($c -ne $orig) {
        [IO.File]::WriteAllText($f.FullName, $c, $enc)
        $f.Name
    }
}
"BULK PASS DONE"
