import os
import shutil
import subprocess
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
WORK = os.path.dirname(ROOT)
SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or os.path.join(WORK, ".android-sdk")
BT = os.path.join(SDK, "build-tools", "34.0.0")
PLATFORM = os.path.join(SDK, "platforms", "android-34", "android.jar")
JAVA_HOME = os.environ.get("JAVA_HOME") or r"C:\Program Files\Java\jdk-24"
JDK_BIN = os.path.join(JAVA_HOME, "bin")
JAVA = os.path.join(JDK_BIN, "java.exe")
JAVAC = os.path.join(JDK_BIN, "javac.exe")
JAR = os.path.join(JDK_BIN, "jar.exe")
KEYTOOL = os.path.join(JDK_BIN, "keytool.exe")
AAPT2 = os.path.join(BT, "aapt2.exe")
AAPT = os.path.join(BT, "aapt.exe")
ZIPALIGN = os.path.join(BT, "zipalign.exe")
D8_JAR = os.path.join(BT, "lib", "d8.jar")
APKSIGNER_JAR = os.path.join(BT, "lib", "apksigner.jar")

BUILD = os.path.join(ROOT, "build")
DIST = os.path.join(ROOT, "dist")
GEN = os.path.join(BUILD, "gen")
CLASSES = os.path.join(BUILD, "classes")
DEX = os.path.join(BUILD, "dex")
RES_ZIP = os.path.join(BUILD, "res.zip")
UNSIGNED = os.path.join(BUILD, "unsigned.apk")
CLASSES_JAR = os.path.join(BUILD, "classes.jar")
UNALIGNED = os.path.join(BUILD, "unaligned.apk")
ALIGNED = os.path.join(BUILD, "aligned.apk")
KEYSTORE = os.path.join(BUILD, "debug.keystore")
SIGNED = os.path.join(BUILD, "app-signed.apk")


def run(cmd):
    print(">>", " ".join(cmd))
    r = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    out = (r.stdout or "").strip()
    err = (r.stderr or "").strip()
    if out:
        print(out[-2500:])
    if err:
        print("[stderr]", err[-2500:])
    if r.returncode != 0:
        raise SystemExit(f"FAILED ({r.returncode}): {cmd[0]}")


for d in (GEN, CLASSES, DEX, DIST):
    if os.path.isdir(d):
        shutil.rmtree(d)
    os.makedirs(d, exist_ok=True)

# 1. 编译资源
run([AAPT2, "compile", "--dir", os.path.join(ROOT, "res"), "-o", RES_ZIP])
# 2. 链接资源 + manifest，生成 R.java 与未签名 APK
run([
    AAPT2, "link",
    "-o", UNSIGNED,
    "-I", PLATFORM,
    "--manifest", os.path.join(ROOT, "AndroidManifest.xml"),
    "-R", RES_ZIP,
    "--java", GEN,
    "--auto-add-overlay",
])
# 3. 编译 Java
java_files = sorted(
    os.path.join(ROOT, "src", "com", "huajian", "notepad", name)
    for name in os.listdir(os.path.join(ROOT, "src", "com", "huajian", "notepad"))
    if name.endswith(".java")
) + [os.path.join(GEN, "com", "huajian", "notepad", "R.java")]
run([JAVAC, "--release", "11", "-encoding", "UTF-8", "-classpath", PLATFORM, "-d", CLASSES] + java_files)
# 4. 打成 jar，交给 d8 转 dex
run([JAR, "cf", CLASSES_JAR, "-C", CLASSES, "."])
run([
    JAVA, "-cp", D8_JAR, "com.android.tools.r8.D8",
    "--release", "--min-api", "23",
    "--lib", PLATFORM,
    "--output", DEX, CLASSES_JAR,
])
# 5. 把 classes.dex 合进 APK
with zipfile.ZipFile(UNSIGNED) as zin, zipfile.ZipFile(UNALIGNED, "w") as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zout.writestr(zi, data)
    with open(os.path.join(DEX, "classes.dex"), "rb") as f:
        dex_data = f.read()
    zi = zipfile.ZipInfo("classes.dex", date_time=(2026, 1, 1, 0, 0, 0))
    zi.compress_type = zipfile.ZIP_DEFLATED
    zout.writestr(zi, dex_data)
# 6. 对齐
run([ZIPALIGN, "-f", "4", UNALIGNED, ALIGNED])
# 7. 生成调试签名证书（没有就建一个）
if not os.path.exists(KEYSTORE):
    run([
        KEYTOOL, "-genkeypair", "-keystore", KEYSTORE,
        "-alias", "huajian", "-storepass", "huajian123", "-keypass", "huajian123",
        "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
        "-dname", "CN=Huajian Notepad, OU=Personal, O=Huajian, C=CN",
    ])
# 8. 签名
run([
    JAVA, "-jar", APKSIGNER_JAR, "sign",
    "--ks", KEYSTORE,
    "--ks-pass", "pass:huajian123",
    "--key-pass", "pass:huajian123",
    "--out", SIGNED,
    ALIGNED,
])
# 9. 校验
run([JAVA, "-jar", APKSIGNER_JAR, "verify", "--verbose", SIGNED])
run([AAPT, "dump", "badging", SIGNED])

FINAL = os.path.join(DIST, "huajian-notepad-v2.7.apk")
shutil.copyfile(SIGNED, FINAL)
print("APK:", FINAL, os.path.getsize(FINAL), "bytes")