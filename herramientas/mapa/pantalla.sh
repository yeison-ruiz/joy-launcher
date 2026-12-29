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
m(){ n=$1; shift; adb shell am force-stop $P; adb shell am start -W -n $P/.PaseoActivity --es tema night "$@" >/dev/null; sleep 28; foto $n; adb logcat -d -s PASEO:I | grep MIDE | tail -4 | cut -c50- | sed "s/^/LOG $n /"; adb logcat -c; }
m base; m sinluz --es sin ruta-luz,tramos-luz; m loda --es lod 1,1,0.5; m lodb --es lod 1,2,0.5; m lodc --es lod 1,3,0.5; m lodd --es lod 0.5,4,0.3; m sinnombres --es sin nombres
