$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$python=if($env:DR_PYTHON){$env:DR_PYTHON}else{'python'}
& $python ../native/build.py windows
if($LASTEXITCODE){throw 'Rust build failed'}
if (!(Test-Path runtime)) {
 jlink --add-modules java.desktop,java.prefs,jdk.crypto.ec,jdk.localedata,java.naming,java.logging,java.management,jdk.unsupported --include-locales=en,ar --strip-debug --no-header-files --no-man-pages --compress=2 --output runtime
 if($LASTEXITCODE){throw 'jlink'}
}
$work=New-Item -ItemType Directory -Path ("build-"+[guid]::NewGuid())
New-Item -ItemType Directory -Path "$work/classes","$work/lib" | Out-Null
javac ../app/src/main/java/net/darremote/RustCore.java -encoding UTF-8 -cp 'gson.jar;zxing.jar' -d "$work/classes" (Get-ChildItem *.java |Where-Object Name -ne 'CheckDesk.java').FullName
if($LASTEXITCODE){throw 'compile'}
Copy-Item ../native/build/windows/drremote.dll,gson.jar,zxing.jar "$work/lib"
jar --create --file "$work/lib/DrRemote.jar" --main-class net.darremote.mobile.Desk -C "$work/classes" . icon.png
if($LASTEXITCODE){throw 'jar'}
$target="$work/out/DrRemote"
New-Item -ItemType Directory -Path $target | Out-Null
Copy-Item -LiteralPath "$work/lib" -Destination "$target/app" -Recurse
Copy-Item -LiteralPath runtime -Destination "$target/runtime" -Recurse
& "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /platform:x64 /win32icon:DrRemote.ico "/out:$target/DrRemote.exe" Launcher.cs
if($LASTEXITCODE){throw 'package'}
& "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:exe /platform:x64 "/out:$target/app/Playback.exe" Playback.cs
if($LASTEXITCODE){throw 'playback'}
Copy-Item ..\LICENSE,Apache-2.0.txt "$work/out/DrRemote"
'Gson and ZXing (Apache License 2.0). Microsoft Build of OpenJDK 17 (see runtime/legal). https://github.com/microsoft/openjdk' | Set-Content "$work/out/DrRemote/NOTICE.txt"
Write-Output "$work/out/DrRemote"

