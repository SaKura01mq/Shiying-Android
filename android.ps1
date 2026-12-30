$ErrorActionPreference="Stop"
$j=Join-Path $env:JAVA_HOME "bin"
$jar="..\sdk\android-34\android.jar"
New-Item -Force -Type Directory classes | Out-Null
& "$j\javac.exe" -encoding UTF-8 --release 8 -classpath $jar -d classes Main.java
if($LASTEXITCODE){throw "javac"}
$classes=(Get-ChildItem classes\cn\shiying\save\Main*.class).FullName
& "$j\java.exe" -cp ..\android-15\lib\d8.jar com.android.tools.r8.D8 --lib $jar --min-api 29 --output . @classes
if($LASTEXITCODE){throw "dex"}
..\android-15\aapt2.exe compile --dir res -o icons.zip
if($LASTEXITCODE){throw "icons"}
..\android-15\aapt2.exe link icons.zip -I $jar --manifest AndroidManifest.xml -o base.apk
if($LASTEXITCODE){throw "manifest"}

