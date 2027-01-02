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
adb shell am force-stop $P; adb shell am start -W -n $P/.PaseoActivity --es tema night --ez voz true --ei kmh 0 >/dev/null
sleep 8; foto vozantes; sleep 7; foto vozlista; sleep 9; foto vozdestino; sleep 9; foto vozdespues; errores 12 voz
paseo barra 45 --es tema night --ez ruta false --ez barra true; sleep 16; foto barraquieta; errores 25 barra
# La caja negra: graba, y el archivo se baja por la red como lo haría el celular
paseo grabando 45 --es tema night --ei kmh 90 --ez caja true; sleep 45; foto caja
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; D=$(adb shell cat /sdcard/u.xml | grep -oE '[0-9]+(\.[0-9]+){3}:[0-9]+/[0-9]+' | head -1); echo "LOG caja direccion $D"
if [ -n "$D" ]; then A=${D%%:*}; R=${D#*:}; adb shell "printf 'GET /${R#*/} HTTP/1.1\r\n\r\n' | nc -w 8 $A ${R%%/*}" > viaje.txt; head -5 viaje.txt | sed 's/^/LOG caja /'; cut -d, -f1 viaje.txt | sort | uniq -c | sort -rn | head -14 | sed 's/^/LOG caja tipos /'; base64 -w 3000 viaje.txt | sed 's/^/VIAJE:/'; fi
errores 12 caja
adb shell am force-stop $P; adb logcat -c; adb shell am start -W -n $P/.PaseoActivity --es tema night --ez guarda true >/dev/null
for i in $(seq 36); do sleep 5; adb logcat -d -s PASEO:I | grep -q "guardados sin internet" && break; done; adb logcat -d -s PASEO:I AndroidRuntime:E | grep -E "MAPA|AndroidRuntime" | tail -30 | sed 's/^/LOG guarda /'
adb shell svc wifi disable; adb shell svc data disable; sleep 3; paseo sininternet 30 --es tema night --ez rutas true; adb logcat -d -s PASEO:I AndroidRuntime:E JOYVIAS:V | grep -E 'RUTA|AndroidRuntime|JOYVIAS' | sed 's/^/LOG ruta /'; adb shell svc wifi enable; adb shell svc data enable; sleep 6
# La voz natural: se baja de verdad, habla en su propio proceso y se saca una frase para oírla
adb shell am force-stop $P; adb logcat -c; adb shell am start -W -n $P/.PaseoActivity --es tema night --ez habla true >/dev/null
for i in $(seq 75); do sleep 5; adb logcat -d -s PASEO:I | grep -q "voz: FIN" && break; done
adb logcat -d -s PASEO:I AndroidRuntime:E DEBUG:V libc:F | grep -E "voz:|MIDE|AndroidRuntime|DEBUG|Fatal" | tail -40 | sed 's/^/LOG voz7 /'
adb shell dumpsys meminfo $P:voz | grep -E "TOTAL PSS|TOTAL:" | sed 's/^/LOG voz7 mem /'; adb shell run-as $P cat files/oir.pcm > oir.pcm; ls -la oir.pcm | sed 's/^/LOG voz7 /'; base64 -w 3000 oir.pcm | sed 's/^/OIR:/'; adb shell run-as $P cat files/grabada.pcm | base64 -w 3000 | sed 's/^/GRA:/'; adb logcat -c
paseo dia 28 --es tema day --ei salto 120
paseo plano 26 --es tema night --ez plano true --ei salto 120
paseo lejos 26 --es tema night --ei cerca 145 --es viaje bogota
paseo perla 28 --es tema night --es color pearl --ei cerca 187 --es viaje bogota --ei salto 100
paseo azul 28 --es tema night --ei cerca 187 --es viaje bogota --ei salto 100
# La app completa, tal como se publica
adb install -r app/build/outputs/apk/release/app-release.apk 2>&1 | tail -1
for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done
for t in 1 2; do adb emu geo fix -75.6768 4.5313; done; adb shell pm clear $P >/dev/null; for x in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION RECORD_AUDIO; do adb shell pm grant $P android.permission.$x; done; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity | sed 's/^/LOG arranque /'
sleep 12; foto intro; adb emu geo fix -75.6768 4.5314; sleep 12; foto completa
adb shell input tap 150 430; sleep 3; adb emu geo fix -75.6768 4.5316; sleep 15; foto completados
echo "LOG viva $(adb shell pidof $P)"; errores 40 completa
# La voz natural en la app publicada: se baja y prepara frases sola
for i in $(seq 48); do adb logcat -d -s JOYVOZ:V | grep -c "frase lista" | grep -qE "^[3-9]" && break; sleep 5; done
adb logcat -d -s JOYVOZ:V AndroidRuntime:E DEBUG:V libc:F | tail -12 | sed 's/^/LOG publicada /'; echo "LOG publicada viva $(adb shell pidof $P) voz $(adb shell pidof $P:voz)"

# Peso: la versión publicada contra la nueva, turnándose en la misma máquina
pesa(){ adb shell am force-stop $P; adb logcat -c; adb shell am start -W -n $P/.PaseoActivity --es tema night --es sin "$2" >/dev/null; sleep 46; adb logcat -d -s PASEO:I AndroidRuntime:E | grep -oE "cuadros/s=.*dibujos=[0-9]+|FATAL.*" | tail -7 | sed "s/^/LOG PESO $1 /"; }
adb uninstall $P >/dev/null
for r in 1 2; do adb install -r /tmp/vieja.apk >/dev/null; pesa vieja nada; adb install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null; pesa nueva nada; pesa sinlibre via-libre; done
