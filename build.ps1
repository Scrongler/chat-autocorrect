# Builds and tests the mod with the Java and Minecraft files Prism Launcher already has. No downloads.
# .\build.ps1            build and test, the jar ends up in build\
# .\build.ps1 -Install   also copy it into the Prism instance
param([switch]$Install, [string]$Instance = '26.3 Fabric')
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$prism = "$env:APPDATA\PrismLauncher"
$libs = "$prism\libraries"
$jdk = "$prism\java\java-runtime-epsilon\bin"
$minecraft = "$libs\com\mojang\minecraft\26.3\minecraft-26.3-client.jar"
$version = (Get-Content src\main\resources\fabric.mod.json -Raw | ConvertFrom-Json).version
$jar = "build\chat-autocorrect-$version+26.3.jar"
function Assert-Ok($step) { if ($LASTEXITCODE -ne 0) { throw "$step failed" } }

if (Test-Path build) { Remove-Item build -Recurse -Force }
New-Item -ItemType Directory build\classes, build\test, build\lang | Out-Null

# The full word list is made from the dictionaries that come with Calibre, and then kept in the project.
$words = 'src\main\resources\chatautocorrect\words.txt'
if (-not (Test-Path $words)) {
    $dictionaries = 'C:\Program Files\Calibre2\app\resources\dictionaries'
    & "$jdk\java.exe" tools\GenWords.java $words $minecraft "$dictionaries\en-US\en-US" "$dictionaries\en-GB\en-GB"
    Assert-Ok 'Word list'
}

# Only needed to compile the settings button.
$modMenu = Get-ChildItem "$prism\instances\$Instance\minecraft\mods" -Filter 'modmenu-*.jar' | Select-Object -First 1
if (-not $modMenu) { throw "Mod Menu is not in the $Instance instance" }
$slf4j = Get-ChildItem "$libs\org\slf4j\slf4j-api" -Recurse -Filter '*.jar' | Sort-Object FullName | Select-Object -Last 1
$classpath = @(
    $minecraft
    "$libs\net\fabricmc\fabric-loader\0.20.1\fabric-loader-0.20.1.jar"
    "$libs\net\fabricmc\sponge-mixin\0.17.5+mixin.0.8.7\sponge-mixin-0.17.5+mixin.0.8.7.jar"
    "$libs\com\mojang\authlib\10.0.77\authlib-10.0.77.jar"
    "$libs\com\mojang\brigadier\1.3.11\brigadier-1.3.11.jar"
    "$libs\org\jspecify\jspecify\1.0.0\jspecify-1.0.0.jar"
    $slf4j.FullName
    $modMenu.FullName
) -join ';'
$sources = Get-ChildItem src\main\java -Recurse -Filter *.java | ForEach-Object FullName
& "$jdk\javac.exe" -proc:none --release 25 -encoding UTF-8 -cp $classpath -d build\classes $sources
Assert-Ok 'Compile'
Copy-Item src\main\resources\* build\classes -Recurse -Force

# Minecraft's own translations make a good test that other languages are left alone.
$index = (Get-Content "$prism\meta\net.minecraft\26.3.json" -Raw | ConvertFrom-Json).assetIndex.id
$objects = (Get-Content "$prism\assets\indexes\$index.json" -Raw | ConvertFrom-Json).objects
foreach ($lang in 'da_dk','de_de','es_es','fr_fr','nl_nl','sv_se','it_it','pt_br','pl_pl','no_no','fi_fi','tr_tr','id_id','en_gb') {
    $hash = $objects."minecraft/lang/$lang.json".hash
    if (-not $hash) { throw "Minecraft has no $lang translation to test with" }
    Copy-Item "$prism\assets\objects\$($hash.Substring(0,2))\$hash" "build\lang\$lang.json"
}
& "$jdk\javac.exe" -encoding UTF-8 -cp build\classes -d build\test src\test\java\CorrectorTest.java
Assert-Ok 'Compile tests'
& "$jdk\java.exe" '-Dstdout.encoding=UTF-8' -cp 'build\classes;build\test' CorrectorTest build\lang
Assert-Ok 'Tests'

& "$jdk\jar.exe" --create --file $jar -C build\classes .
Assert-Ok 'Jar'
"Built $jar"
if ($Install) {
    $mods = "$prism\instances\$Instance\minecraft\mods"
    Get-ChildItem $mods -Filter 'chat-autocorrect-*.jar' | Remove-Item
    Copy-Item $jar $mods
    "Installed in $mods"
}
