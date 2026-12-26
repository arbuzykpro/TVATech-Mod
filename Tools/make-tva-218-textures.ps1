# Generates 16x16 textures for the Reset Charge (block) and Time Stick (item),
# 2.1.8 features. Palette-built pixel art written as raw PNGs.
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$proj = "C:\Projects\TVATech-Mod"

# ---------------------------------------------------------------- palette
$P = @{
    K  = [byte[]](37, 41, 48, 255)      # outline dark
    D  = [byte[]](86, 94, 105, 255)     # dark steel
    M  = [byte[]](140, 150, 162, 255)   # mid steel
    L  = [byte[]](196, 205, 214, 255)   # light steel
    W  = [byte[]](233, 239, 245, 255)   # glint
    O  = [byte[]](255, 138, 0, 255)     # TVA orange
    H  = [byte[]](255, 184, 77, 255)    # orange light
    A  = [byte[]](212, 104, 0, 255)     # orange dark
    B  = [byte[]](255, 199, 102, 255)   # amber screen
    S  = [byte[]](222, 148, 34, 255)    # amber screen shade
    R  = [byte[]](214, 58, 58, 255)     # red arm button
    j  = [byte[]](240, 110, 100, 255)   # red highlight
    "." = [byte[]](0, 0, 0, 0)          # transparent
}

function ConvertTo-Png {
    param([string[]]$Grid, [string]$Path)
    $bmp = New-Object System.Drawing.Bitmap(16, 16)
    for ($y = 0; $y -lt 16; $y++) {
        for ($x = 0; $x -lt 16; $x++) {
            $c = $P[[string]$Grid[$y][$x]]
            $bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($c[3], $c[0], $c[1], $c[2]))
        }
    }
    $dir = Split-Path $Path -Parent
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $bmp.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

# ================================================================ reset charge
# A TVA-issue canister block seen face on: amber screen, armed red centre dot.
$charge = New-Object "string[]" 16
for ($y = 0; $y -lt 16; $y++) { $charge[$y] = ("." * 16) }

for ($y = 0; $y -lt 16; $y++) {
    for ($x = 0; $x -lt 16; $x++) {
        $edge = ($x -eq 0 -or $x -eq 15 -or $y -eq 0 -or $y -eq 15)
        if ($edge) { $v = "K" }
        elseif ($y -eq 1 -or $x -eq 1) { $v = "O" }            # orange rim
        elseif ($y -ge 3 -and $y -le 10 -and $x -ge 3 -and $x -le 12) { $v = "B" } # amber glass
        elseif ($y -eq 2 -or $y -eq 11 -or $x -eq 2 -or $x -eq 13) { $v = "K" }
        elseif ($x -ge 13 -or $y -ge 11) { $v = "A" }          # shade
        else { $v = "S" }
        $charge[$y] = $charge[$y].Substring(0, $x) + $v + $charge[$y].Substring($x + 1)
    }
}
# Dial readout bars on the amber glass (left-aligned "16" chunk scale).
for ($y = 4; $y -le 9; $y++) {
    for ($x = 4; $x -le 11; $x++) { $charge[$y] = $charge[$y].Substring(0, $x) + "S" + $charge[$y].Substring($x + 1) }
}
for ($x = 4; $x -le 8; $x++) { $charge[5] = $charge[5].Substring(0, $x) + "K" + $charge[5].Substring($x + 1) }
for ($y = 6; $y -le 8; $y++) { $charge[$y] = $charge[$y].Substring(0, 4) + "K" + $charge[$y].Substring(5) }
# The arming button: red square bottom centre with a highlight.
for ($y = 12; $y -le 14; $y++) {
    for ($x = 6; $x -le 9; $x++) {
        if ($x -eq 6 -and $y -eq 12) { $v = "j" } else { $v = "R" }
        $charge[$y] = $charge[$y].Substring(0, $x) + $v + $charge[$y].Substring($x + 1)
    }
}
# Glints on the case.
$charge[2] = $charge[2].Substring(0, 10) + "H" + $charge[2].Substring(11)
$charge[1] = $charge[1].Substring(0, 3) + "H" + $charge[1].Substring(4)

# ================================================================ time stick
# A vertical handheld: chronovium head, amber cell, wooden handle.
$stick = New-Object "string[]" 16
for ($y = 0; $y -lt 16; $y++) { $stick[$y] = ("." * 16) }

for ($y = 0; $y -lt 16; $y++) {
    for ($x = 5; $x -le 10; $x++) {
        $v = "."
        if ($y -le 4) {        # head: amber chronovium tip
            if ($x -eq 5 -or $y -eq 0) { $v = "A" }
            elseif ($x -eq 10 -or $y -eq 4) { $v = "O" }
            else { $v = "B" }
            if ($x -eq 6 -and $y -eq 1) { $v = "H" }
        }
        elseif ($y -le 7) {    # cell: dark steel ring, orange LED centre
            if ($x -eq 5 -or ($x -eq $y + 5)) { $v = "K" }
            if ($x -eq 10) { $v = "K" }
            if ($x -eq 5 -or $x -eq 10) { $v = "D" }
            else { $v = "M" }
            if ($y -ge 6) { $v = "D" }
            if ($y -eq 6 -and $x -eq 7) { $v = "O" }
            if ($y -eq 6 -and $x -eq 8) { $v = "H" }
        }
        else {                 # handle: warm wood
            if ($x -eq 7) { $v = "O" }
            elseif ($x -eq 8 -or $x -eq 9) { $v = "K" }
            else { $v = "M" }
            if ($y -eq 15) { $v = "K" }
        }
        $stick[$y] = $stick[$y].Substring(0, $x) + $v + $stick[$y].Substring($x + 1)
    }
}

# ---------------------------------------------------------------- writes
# The main tree plus every fabric port tree carries textures; NeoForge and the
# 1.20.1 trees are synced from the main tree by the usual sync scripts.
$targets = @(
    "$proj\src\main\resources\assets\tvatech\textures",
    "$proj\ports\26.3-fabric\src\main\resources\assets\tvatech\textures",
    "$proj\ports\1.21-fabric\src\main\resources\assets\tvatech\textures",
    "$proj\ports\1.21.1-fabric\src\main\resources\assets\tvatech\textures"
)
foreach ($dir in $targets) {
    ConvertTo-Png -Grid $charge -Path "$dir\block\reset_charge.png"
    ConvertTo-Png -Grid $stick -Path "$dir\item\time_stick.png"
}
"Textures written to $($targets.Count) trees."
