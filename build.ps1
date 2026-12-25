param(
  [string]$SdkPath = "",
  [string]$JavaHome = "",
  [string]$KeystorePath = "",
  [string]$BuildToolsVersion = "34.0.0",
  [string]$PlatformVersion = "android-34"
)

$ErrorActionPreference = "Stop"
$proj = Split-Path -Parent $MyInvocation.MyCommand.Path

if (-not $SdkPath) {
  if ($env:ANDROID_HOME) { $SdkPath = $env:ANDROID_HOME }
  elseif ($env:ANDROID_SDK_ROOT) { $SdkPath = $env:ANDROID_SDK_ROOT }
  else { $SdkPath = "$env:LOCALAPPDATA\Android\Sdk" }
}
if (-not (Test-Path $SdkPath)) {
  throw "Android SDK not found at '$SdkPath'. Pass -SdkPath or set ANDROID_HOME."
}

if (-not $JavaHome) {
  $jdk17 = Get-ChildItem "$env:USERPROFILE\.jdks" -Directory -ErrorAction SilentlyContinue | Where-Object { $_.Name -match "17" } | Select-Object -First 1
  if ($jdk17) { $JavaHome = $jdk17.FullName }
  elseif ($env:JAVA_HOME) { $JavaHome = $env:JAVA_HOME }
  else {
    $jdkCandidate = Get-ChildItem "$env:USERPROFILE\.jdks" -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdkCandidate) { $JavaHome = $jdkCandidate.FullName }
  }
}
if (-not $JavaHome -or -not (Test-Path "$JavaHome\bin\javac.exe")) {
  $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
  if ($javacCmd) { $JavaHome = Split-Path (Split-Path $javacCmd.Source -Parent) -Parent }
  else { throw "JDK not found. Pass -JavaHome or set JAVA_HOME." }
}

$bt = "$SdkPath\build-tools\$BuildToolsVersion"
$androidJar = "$SdkPath\platforms\$PlatformVersion\android.jar"
$jdk = "$JavaHome\bin"
$env:JAVA_HOME = $JavaHome
$env:Path = "$jdk;$env:Path"

$build = "$proj\build"
if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$build\compiled_res", "$build\gen", "$build\classes", "$build\dex" | Out-Null

Write-Output "1/6 Compiling resources (aapt2 compile)..."
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$build\compiled_res\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Output "2/6 Linking resources (aapt2 link)..."
& "$bt\aapt2.exe" link `
  -I $androidJar `
  --manifest "$proj\AndroidManifest.xml" `
  --java "$build\gen" `
  -o "$build\app-unsigned.apk" `
  "$build\compiled_res\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Output "3/6 Compiling Java (javac)..."
$srcs = Get-ChildItem "$proj\src", "$build\gen" -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
& "$jdk\javac.exe" -encoding UTF-8 --release 8 -cp $androidJar -d "$build\classes" $srcs
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Output "4/6 Dexing bytecode (d8)..."
$classes = Get-ChildItem "$build\classes" -Recurse -Filter "*.class" | Select-Object -ExpandProperty FullName
& "$bt\d8.bat" --lib $androidJar --min-api 26 --output "$build\dex" $classes
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Output "5/6 Packaging classes.dex & zipalign..."
Push-Location "$build\dex"
& "$jdk\jar.exe" uf "$build\app-unsigned.apk" "classes.dex"
Pop-Location
if ($LASTEXITCODE -ne 0) { throw "jar uf failed" }

& "$bt\zipalign.exe" -f 4 "$build\app-unsigned.apk" "$build\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Output "6/6 Signing APK (apksigner)..."
if (-not $KeystorePath) { $KeystorePath = "$proj\debug.keystore" }
if (-not (Test-Path $KeystorePath)) {
  & "$jdk\keytool.exe" -genkeypair -v -keystore $KeystorePath -storepass android -keypass android `
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 `
    -dname "CN=AerCustom,O=Community,C=IN" | Out-Null
}
$outApk = "$proj\AerCustom.apk"
& "$bt\apksigner.bat" sign --ks $KeystorePath --ks-pass pass:android --key-pass pass:android --out $outApk "$build\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Get-Item $outApk | Select-Object FullName, Length
Write-Output "BUILD SUCCESS!"
