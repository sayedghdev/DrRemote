"""Offline Android build using JDK 17 and Android SDK 36. Run python build_apks.py."""
import os, sys
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parent
sdk = Path(os.environ.get("ANDROID_HOME", r"C:\Android\Sdk"))
tools = sdk / "build-tools" / "34.0.0"
jar = sdk / "platforms/android-36/android.jar"
if not jar.exists(): jar=Path(os.environ.get("DR_ANDROID_JAR",root/"android36.jar"))
qr=root/"app/libs/zxing-core-3.5.3.jar"
out = root / "dist"
out.mkdir(exist_ok=True)
subprocess.run([sys.executable,str(root/"native/build.py"),"android"],check=True)
windows = os.name == "nt"
def tool(name, batch=False):
    return tools / (name + ((".bat" if batch else ".exe") if windows else ""))
def run(*args):
    subprocess.run([str(a) for a in args], check=True)

for module in ("app",):
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        src = root / module / "src/main"
        resources = []
        if (src / "res").exists():
            run(tool("aapt2"), "compile", "--dir", src/"res", "-o", work/"resources.zip")
            resources.append(work/"resources.zip")
        apk = work/"unsigned.apk"
        run(tool("aapt2"), "link", "-I", jar, "-A", src/"assets", "--manifest", src/"AndroidManifest.xml", "-o", apk, *resources)
        classes = work/"classes"
        classes.mkdir()
        sources = list(src.rglob("*.java")) + list((root/"app/src/plain/java").rglob("*.java"))
        run("javac","-encoding","UTF-8","-source","8","-target","8","-bootclasspath",jar,
            "-classpath",str(tools/"core-lambda-stubs.jar")+os.pathsep+str(qr),"-d",classes,*sources)
        with zipfile.ZipFile(work/"classes.jar","w") as z:
            for p in classes.rglob("*.class"):
                z.write(p,p.relative_to(classes))
        run(tool("d8",True),"--lib",jar,"--min-api","26","--output",work,work/"classes.jar",qr)
        alignedSource=work/"complete.apk"
        with zipfile.ZipFile(apk) as resourcesApk, zipfile.ZipFile(alignedSource,"w") as z:
            for entry in resourcesApk.infolist():
                z.writestr(entry.filename,resourcesApk.read(entry),compress_type=entry.compress_type)
            z.write(work/"classes.dex","classes.dex")
            for abi in ("arm64-v8a","armeabi-v7a","x86","x86_64"):
                z.write(root/"native/build"/abi/"libdrremote.so",f"lib/{abi}/libdrremote.so",compress_type=zipfile.ZIP_DEFLATED)
        run(tool("zipalign"),"-f","4",alignedSource,work/"aligned.apk")
        shutil.copy2(work/"aligned.apk",out/"DrRemote-unsigned.apk")
