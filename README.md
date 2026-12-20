# Dr Remote

Control an Android TV from an Android phone or a Windows PC on the same network.

**[Download the latest release](https://github.com/sayedghdev/DrRemote/releases/latest)** · [Build from source](BUILD.md) · [GPLv3](LICENSE)

## التحميل والتشغيل

| الجهاز | الملف | الخطوة الأولى |
|---|---|---|
| موبايل أندرويد أو تلفزيون Android TV، أندرويد 8 أو أحدث | [DrRemote-2.2.0.apk](https://github.com/sayedghdev/DrRemote/releases/download/v2.2.0/DrRemote-2.2.0.apk) | ثبّت نفس الملف على الجهازين واختار «شاشة» أو «موبايل» |
| كمبيوتر ويندوز 64 بت | [DrRemote-Windows-2.2.0.zip](https://github.com/sayedghdev/DrRemote/releases/download/v2.2.0/DrRemote-Windows-2.2.0.zip) | فك الضغط بالكامل وشغّل DrRemote.exe من داخل المجلد |

1. وصّل الأجهزة بنفس الشبكة وافتح التطبيق على التلفزيون.
2. امسح الكود بالموبايل أو اختار الشاشة من البحث. من الكمبيوتر اختار التلفزيون من قائمة الأجهزة.
3. طابق رقم التأكيد ووافق على التلفزيون. اختار السماح دائمًا لأجهزتك الشخصية فقط.

**للمستخدمين اللي جرّبوا نسخة التطوير** توقيع أندرويد اتغيّر. التثبيت فوق النسخة التجريبية ممكن يفشل. احتفظ بملفاتك قبل إزالة أي نسخة، لأن الإزالة تمسح إعدادات التطبيق والأجهزة المقترنة.

## Version 2.2.0

Android and Windows share a [Rust core](native/core.rs) for swipe navigation, screen coordinates, power controls, network selection for Wake-on-LAN and transfer size checks. Windows also uses Rust for video pacing. Android system services and the desktop interface still use Java. Windows uses C# for the launcher and audio helper.

## What you can do

- Navigate with the directional pad, mouse or touch controls. Type searches and control playback.
- Send and receive files with transfer progress. Resume supported transfers after reconnecting.
- Share a phone or PC screen with the TV, or view the TV on your controller. Audio capture depends on the device and content.
- Use power and input controls where the TV supports them. Wake-on-LAN requires a compatible TV with network standby enabled.

## Permissions and trust

Use a trusted local network. Only approve devices you recognize. TV accessibility can perform gestures and interact with on-screen controls. Enable it only if you need those features. Camera access scans QR codes. Screen capture can show private notifications. Stop sharing before opening sensitive apps. Some media and discovery features use unencrypted local traffic.

The Windows build includes a Java runtime and has no Authenticode signature. Check SHA256SUMS.txt in the release before installing. In PowerShell, run `Get-FileHash .\DrRemote-Windows-2.2.0.zip -Algorithm SHA256` and compare the result with the listed digest. For Android, use the APK filename instead.

Android signing certificate SHA-256

`D08A953CAA742E95E5FCF8FF688AEA2B848BBE13233A9005C5172FEE88EFE1F1`

## License

Copyright 2026 Sayed Ghanem. Dr Remote is distributed under GNU GPL version 3 only (GPL-3.0-only), without warranty. See [LICENSE](LICENSE). Third-party components retain their own licenses as detailed in [BUILD.md](BUILD.md).
