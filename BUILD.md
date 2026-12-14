# Building Dr Remote 2.1.13

## Android

Use JDK 17, Python 3, Android SDK Platform 36 and Build Tools 34.0.0 on Windows. Set ANDROID_HOME to the SDK directory. From the repository root run

    python build_android.py

The script builds the ad-free universal app and outputs dist/DrRemote-unsigned.apk. Use apksigner with your own keystore before installing. The publisher private key is excluded. To check the public APK run

    apksigner verify --verbose --print-certs DrRemote-2.1.13.apk

The included Gradle project is also available for development. The release uses the Python build script.

## Windows x64

Use a Windows x64 JDK 17 with jlink and the .NET Framework 4.x C# compiler. In PowerShell run

    .\Windows\Build-Windows.ps1

The script prints the output directory. Keep the app and runtime folders beside the launcher. To run the desktop checks in a separate test profile, open PowerShell in Windows/ and run

    $work = New-Item -ItemType Directory -Path ("build-" + [guid]::NewGuid())
    $env:LOCALAPPDATA = $work.FullName
    javac -encoding UTF-8 -cp "gson.jar;zxing.jar" -d $work.FullName (Get-ChildItem *.java).FullName
    Copy-Item icon.png $work.FullName
    java -cp "$work;gson.jar;zxing.jar" net.darremote.mobile.CheckDesk

## Components

- [ZXing](https://github.com/zxing/zxing) and [Gson](https://github.com/google/gson) are included under [Apache 2.0](Windows/Apache-2.0.txt).
- The Gradle wrapper is part of [Gradle](https://github.com/gradle/gradle), Apache 2.0.
- The Windows release includes a trimmed Microsoft Build of OpenJDK 17.0.20.1. See runtime/legal for notices and [Microsoft OpenJDK](https://github.com/microsoft/openjdk) for source information.
