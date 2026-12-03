param(
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk"
)
$ErrorActionPreference = 'Stop'
$projectDir = $PSScriptRoot
$buildDir = Join-Path $projectDir 'build-native'
$toolsDir = Join-Path $Sdk 'build-tools\36.0.0'
$androidJar = Join-Path $Sdk 'platforms\android-35\android.jar'
if (!(Test-Path -LiteralPath $androidJar)) { throw "Android SDK platform 35 is required: $androidJar" }
function Run-Native {
    param([string]$Exe, [string[]]$Arguments)
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}
New-Item -ItemType Directory -Force -Path $buildDir, "$buildDir\classes", "$buildDir\generated", "$buildDir\dex" | Out-Null
$manifestText = Get-Content -LiteralPath "$projectDir\app\src\main\AndroidManifest.xml" -Raw
$manifestText.Replace('<manifest xmlns:', '<manifest package="local.reelguard" xmlns:') | Set-Content -LiteralPath "$buildDir\AndroidManifest.xml" -Encoding utf8
Run-Native "$toolsDir\aapt2.exe" @('compile','--dir',"$projectDir\app\src\main\res",'-o',"$buildDir\resources.zip")
Run-Native "$toolsDir\aapt2.exe" @('link','-o',"$buildDir\unsigned.apk",'--manifest',"$buildDir\AndroidManifest.xml",'-I',$androidJar,'--min-sdk-version','30','--target-sdk-version','35','--version-code','3','--version-name','1.2','--java',"$buildDir\generated","$buildDir\resources.zip")
$sources = @(Get-ChildItem "$projectDir\app\src\main\java", "$buildDir\generated" -Recurse -Filter '*.java' | ForEach-Object FullName)
Run-Native 'javac' (@('-encoding','UTF-8','--release','8','-classpath',$androidJar,'-d',"$buildDir\classes") + $sources)
$classes = @(Get-ChildItem "$buildDir\classes" -Recurse -Filter '*.class' | ForEach-Object FullName)
Run-Native "$toolsDir\d8.bat" (@('--lib',$androidJar,'--min-api','30','--output',"$buildDir\dex") + $classes)
Run-Native 'jar' @('uf',"$buildDir\unsigned.apk",'-C',"$buildDir\dex",'classes.dex')
Run-Native "$toolsDir\zipalign.exe" @('-f','-p','4',"$buildDir\unsigned.apk", "$buildDir\aligned.apk")
$keystore = Join-Path $buildDir 'local-signing.jks'
if (!(Test-Path -LiteralPath $keystore)) {
    Run-Native 'keytool' @('-genkeypair','-keystore',$keystore,'-storepass','local-reel-guard','-keypass','local-reel-guard','-alias','reelguard','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Reel Guard Local Build','-noprompt')
}
Run-Native "$toolsDir\apksigner.bat" @('sign','--ks',$keystore,'--ks-pass','pass:local-reel-guard','--key-pass','pass:local-reel-guard','--ks-key-alias','reelguard','--out',"$buildDir\ReelGuard.apk", "$buildDir\aligned.apk")
Run-Native "$toolsDir\apksigner.bat" @('verify','--verbose',"$buildDir\ReelGuard.apk")
Write-Output "Built: $buildDir\ReelGuard.apk"
