#!/bin/bash
# Records the phone's screen over the cable while the trailer world plays. Needs adb and USB debugging.
cd "$(dirname "$0")" || exit 1
command -v adb >/dev/null || { echo "Falta o adb. No Arch: sudo pacman -S android-tools"; exit 1; }
adb start-server >/dev/null 2>&1
[ "$(adb get-state 2>/dev/null)" = device ] || { echo "Não achei o celular. Liga o cabo, aceita a depuração USB na tela e roda de novo."; exit 1; }
F=/sdcard/Movies/bubie-trailer.mp4
adb shell rm -f $F
echo; echo "No celular: abre o mundo 'Bubie Trailer' e espera aparecer o botão START."
read -rp "Apareceu? Aperta Enter AQUI pra começar a gravar... "
adb shell screenrecord --bit-rate 20000000 --time-limit 180 $F & R=$!
sleep 2; echo; echo "GRAVANDO. Agora toca em START no celular e não encosta mais na tela (uns 2 minutos)."
echo "Quando aparecer 'Done!' no celular, aperta Enter aqui."
while kill -0 $R 2>/dev/null; do read -rt 1 && { adb shell pkill -INT screenrecord; break; }; done
wait $R 2>/dev/null; sleep 2
adb pull $F bubie-trailer.mp4 && ls -lh bubie-trailer.mp4 && echo "Pronto! Me manda o arquivo bubie-trailer.mp4 que tá nesta pasta."
