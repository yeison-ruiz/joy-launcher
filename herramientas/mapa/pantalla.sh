P=com.yeison.joylauncher
adb shell settings put secure immersive_mode_confirmations confirmed; nproc; sleep 40
V=via-sombra,via-canto,via-sardinel,via-piso,via-orilla,via-asfalto,via-rayas,via-centro,via-carril,via-flechas,via-libre
N=app/build/outputs/apk/debug/app-debug.apk
mide(){ adb shell am force-stop $P; adb logcat -c; adb shell am start -W -n $P/.PaseoActivity --es tema night --es sin "$3" >/dev/null; sleep 48; adb logcat -d -s PASEO:I AndroidRuntime:E | grep -oE "cuadros/s=.*dibujos=[0-9]+|FATAL.*" | tail -7 | sed "s/^/LOG PESO $1 /"; }
for r in 1 2; do
adb install -r /tmp/vieja.apk >/dev/null; mide vieja x nada
adb install -r $N >/dev/null; mide nueva x nada; mide nueva-sin-libre x via-libre; mide nueva-sin-sombra x via-sombra; mide nueva-sin-ruta x $V
done
