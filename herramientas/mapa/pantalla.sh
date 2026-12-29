# Maneja la app en una pantalla Android simulada de 1024x600 y saca fotos.
P=com.yeison.joylauncher
foto(){ adb exec-out screencap -p > $1.png; python3 - $1 <<'PY'
import sys,base64,io
from PIL import Image
n=sys.argv[1];b=io.BytesIO();Image.open(n+'.png').convert('RGB').save(b,'JPEG',quality=84);s=base64.b64encode(b.getvalue()).decode()
for i in range(0,len(s),3000):print(f'SHOT:{n}:'+s[i:i+3000])
PY
}
errores(){ adb logcat -d -s Mbgl:V Mbgl-HttpRequest:V PASEO:I AndroidRuntime:E DEBUG:V libc:F | tail -${1:-25} | sed "s/^/LOG $2 /"; adb logcat -c; }
adb shell settings put system accelerometer_rotation 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
paseo(){ n=$1; s=$2; shift 2; adb shell am force-stop $P; adb shell am start -W -n $P/.PaseoActivity "$@" >/dev/null; sleep $s; foto $n; }
# Joy se abre sola al prender: que termine antes de empezar
sleep 45; adb shell am force-stop $P
paseo noche 30 --es tema night; sleep 4; foto nochedos
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky|90th" | sed 's/^/LOG fps /'; adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:" | sed 's/^/LOG mem /'
errores 25 noche
for g in 53 62 53 62; do adb shell am force-stop $P; adb shell am start -W -n $P/.PaseoActivity --es tema night --ei grados $g >/dev/null; sleep 24; adb logcat -d -s PASEO:I | grep MIDE | tail -3 | sed 's/^/LOG compara /'; adb logcat -c; done
paseo largo 22 --es tema night --es viaje bogota --ei salto 100; errores 3 largo
paseo plano 22 --es tema night --ez plano true
paseo guardando 35 --es tema day --ez guardar true; adb logcat -d -s PASEO:I | grep guardar | tail -4 | sed 's/^/LOG zona /'; errores 4 guardando
paseo via 40 --es tema night --es viaje pereira --ez lluvia true --ei salto 10700 --ei kmh 60; errores 4 via
# La app completa, tal como se publica
adb install -r app/build/outputs/apk/release/app-release.apk 2>&1 | tail -1
for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done
for t in 1 2; do adb emu geo fix -75.6768 4.5313; done; adb shell pm clear $P >/dev/null; for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity | sed 's/^/LOG arranque /'
sleep 12; foto intro; adb emu geo fix -75.6768 4.5314; sleep 12; foto completa
adb shell input tap 150 430; sleep 3; adb emu geo fix -75.6768 4.5316; sleep 15; foto completados
echo "LOG viva $(adb shell pidof $P)"; errores 40 completa
