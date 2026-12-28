#!/bin/bash
# Gerçek Android 15 üzerinde: kayıt motoru testi + uygulamanın açılış ekran görüntüsü
set -ex
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator
export ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p $ANDROID_AVD_HOME
sudo chmod 666 /dev/kvm
IMG="system-images;android-35;google_apis;x86_64"
set +o pipefail
yes | sdkmanager --install emulator platform-tools "$IMG" > /dev/null
echo no | avdmanager create avd -n t -k "$IMG" -d pixel_6 --force
mkdir -p cls sonuc
SRC=app/src/main/java/com/kadir/sartname
javac -encoding UTF-8 --release 17 -d cls $SRC/{Json,DocReader,XmlOut,ZipIn,DocxDoc}.java test/com/kadir/sartname/SaveTest.java
java -cp cls com.kadir.sartname.SaveTest test/ornek.docx sonuc
D8=$(ls -d $ANDROID_HOME/build-tools/35* | tail -1)/d8
$D8 --min-api 26 --output sonuc/t.jar $(find cls -name '*.class')
emulator -avd t -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > emu.log 2>&1 &
EMU=$!
sleep 10; kill -0 $EMU || { cat emu.log; exit 1; }
timeout 120 adb wait-for-device || { tail -40 emu.log; exit 1; }
timeout 300 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
adb shell mkdir -p /data/local/tmp/o
adb push sonuc/t.jar test/ornek.docx test/wps.docx /data/local/tmp/
adb shell 'CLASSPATH=/data/local/tmp/t.jar app_process / com.kadir.sartname.SaveTest /data/local/tmp/ornek.docx /data/local/tmp/o' | tee sonuc/android.txt
adb pull /data/local/tmp/o sonuc/android
adb install app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n com.kadir.sartname/.MainActivity
sleep 12
adb exec-out screencap -p > sonuc/ekran.png
grep -q "TEST TAMAM" sonuc/android.txt
python3 - <<'P'
import zipfile, xml.dom.minidom as m
for n in ("docx","doc","wps"):
    z=zipfile.ZipFile(f"sonuc/android/{n}.docx"); assert z.testzip() is None
    for f in z.namelist():
        if f.endswith((".xml",".rels")): m.parseString(z.read(f))
    a=z.read("word/document.xml"); b=zipfile.ZipFile(f"sonuc/{n}.docx").read("word/document.xml")
    print(n, "Android = masaüstü:", a==b)
try: m.parse("sonuc/android/old.xml"); print("eski kaydedici: gecerli XML")
except Exception as e: print("eski kaydedici BOZUK:", e)
P
set +x
adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml | grep -oE '(text="(Şartname Karşılaştır|⚙ Ayarlar)"|bounds="[^"]*")' | grep -A1 text= || true
adb shell dumpsys window | grep -m3 -iE 'statusBars.*frame' || true
echo "ESKI:"; head -c 700 sonuc/android/old.xml || true; echo
pip install -q pillow 2>/dev/null || pip install -q --break-system-packages pillow
python3 -c "from PIL import Image; i=Image.open('sonuc/ekran.png').convert('RGB'); i.thumbnail((420,950)); i.save('e.jpg',quality=60)"
echo "EKRAN_BASLA"; base64 -w 200 e.jpg; echo "EKRAN_BITTI"
