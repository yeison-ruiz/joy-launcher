# Maneja la app en una pantalla Android simulada de 1024x600 y saca fotos.
P=com.yeison.joylauncher
foto(){ adb exec-out screencap -p > $1.png; python3 - $1 <<'PY'
import sys,base64,io
from PIL import Image
n=sys.argv[1];b=io.BytesIO();Image.open(n+'.png').convert('RGB').save(b,'JPEG',quality=84);s=base64.b64encode(b.getvalue()).decode()
for i in range(0,len(s),3000):print(f'SHOT:{n}:'+s[i:i+3000])
PY
}
errores(){ adb logcat -d | grep -E "PASEO|Exception|FATAL|AndroidRuntime|Mbgl.*(E|W)/|E Mbgl|W Mbgl|SIGSEGV|joy.*rror" | grep -v SHOT | tail -${1:-25} | sed "s/^/LOG $2 /"; adb logcat -c; }
adb shell settings put system accelerometer_rotation 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
paseo(){ n=$1; s=$2; shift 2; adb shell am force-stop $P; adb shell am start -W -n $P/.PaseoActivity "$@" >/dev/null; sleep $s; foto $n; }
paseo noche 40 --es tema night; foto nochedos; sleep 2; foto nochetres
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky|90th" | sed 's/^/LOG fps /'; adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:" | sed 's/^/LOG mem /'
errores 25 noche
paseo dia 25 --es tema day --ez ruta false; errores 12 dia
paseo plano 20 --es tema night --ez plano true; errores 6 plano
paseo bogota 25 --es tema night --es viaje bogota --ei salto 500; errores 8 bogota
paseo via 25 --es tema night --es viaje pereira --ez lluvia true --ei salto 11600 --ei kmh 85; errores 8 via
# La app completa, tal como se publica
adb install -r app/build/outputs/apk/release/app-release.apk 2>&1 | tail -1
for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done
for t in 1 2; do adb emu geo fix -75.6768 4.5313; done; adb shell pm clear $P >/dev/null; for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity | sed 's/^/LOG arranque /'
sleep 12; foto intro; adb emu geo fix -75.6768 4.5314; sleep 12; foto completa
adb shell input tap 150 430; sleep 3; adb emu geo fix -75.6768 4.5316; sleep 15; foto completados
errores 40 completa
