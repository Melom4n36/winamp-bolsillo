#!/bin/bash
# Prueba en emulador: instalar, reproducir, capturas, lista, menú de skins, monkey test, registros.
set -x
PKG=mx.isma.winampbolsillo
OUT=prueba
mkdir -p $OUT
APK=app/build/outputs/apk/debug/app-debug.apk

adb install -r -g $APK > $OUT/instalacion.txt 2>&1
DIR=/sdcard/Android/data/$PKG/files
adb shell mkdir -p $DIR
adb push /tmp/prueba.wav $DIR/prueba.wav

read W H < <(adb shell wm size | tail -1 | sed 's/.*: //; s/x/ /')
DENS=$(adb shell wm density | tail -1 | sed 's/.*: //')
echo "pantalla ${W}x${H} densidad $DENS" > $OUT/resumen.txt

adb logcat -c
adb shell am start -W -n $PKG/.MainActivity -a android.intent.action.VIEW -d "file://$DIR/prueba.wav" -t audio/wav >> $OUT/resumen.txt 2>&1
sleep 25
adb exec-out screencap -p > $OUT/1_reproduciendo.png
adb shell dumpsys media_session | grep -iE "state=|description=|metadata" | head -20 > $OUT/media_session.txt

for i in 1 2 3; do adb shell top -b -n 1 -o %CPU,RES,ARGS | grep -i $PKG | head -1 >> $OUT/cpu.txt; sleep 3; done

# Coordenadas de la ventana de Winamp (275x116 escalada al ancho, con márgenes de 6dp/4dp)
read PLX PLY TBX TBY < <(python3 -c "
d=$DENS/160; x0=6*d; y0=4*d; s=($W-12*d)/275
print(int(x0+253*s), int(y0+64*s), int(x0+137*s), int(y0+7*s))")
echo "PL en $PLX,$PLY  barra de titulo en $TBX,$TBY" >> $OUT/resumen.txt

adb shell input tap $PLX $PLY; sleep 4
adb exec-out screencap -p > $OUT/2_lista.png
adb shell input tap $PLX $PLY; sleep 2

adb shell input tap $TBX $TBY; sleep 4
adb exec-out screencap -p > $OUT/3_menu_skins.png
adb shell input keyevent BACK; sleep 1

# Pantalla en horizontal
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 5
adb exec-out screencap -p > $OUT/4_horizontal.png
adb shell settings put system user_rotation 0; sleep 4

# Monkey test: toques, deslizadas y gestos al azar dentro de la app
adb shell monkey -p $PKG --pct-syskeys 0 --pct-appswitch 0 --throttle 120 -s 42 -v 2000 > $OUT/monkey.txt 2>&1
sleep 3
adb exec-out screencap -p > $OUT/5_despues_monkey.png
PID=$(adb shell pidof $PKG)
echo "proceso vivo despues del monkey: ${PID:-NO}" >> $OUT/resumen.txt
grep -E "Events injected|CRASH|NOT RESPONDING|Monkey finished" $OUT/monkey.txt >> $OUT/resumen.txt

# Segundo plano: la música debe seguir al salir de la app
adb shell am start -W -n $PKG/.MainActivity >/dev/null 2>&1; sleep 3
adb shell input keyevent HOME; sleep 10
adb shell dumpsys media_session | grep -iE "state=" | head -3 > $OUT/segundo_plano.txt
for i in 1 2; do adb shell top -b -n 1 -o %CPU,RES,ARGS | grep -i $PKG | head -1 >> $OUT/cpu_segundo_plano.txt; sleep 3; done

adb logcat -d > $OUT/logcat.txt
grep -nE "FATAL EXCEPTION|AndroidRuntime|ANR in|pmbridge|Fatal signal|ExoPlayerImplInternal.*rror|MediaSessionService" -A15 $OUT/logcat.txt | head -300 > $OUT/errores.txt
echo "lineas de error: $(grep -cE 'FATAL EXCEPTION|ANR in|Fatal signal' $OUT/logcat.txt)" >> $OUT/resumen.txt
exit 0
