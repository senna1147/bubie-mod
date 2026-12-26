@echo off
chcp 65001 >nul
cd /d "%~dp0"
where adb >nul 2>nul || (echo Falta o adb. Baixa o "platform-tools" do Android e coloca o adb.exe nesta pasta. & pause & exit /b 1)
adb get-state 2>nul | find "device" >nul || (echo Nao achei o celular. Liga o cabo, aceita a depuracao USB na tela e abre de novo. & pause & exit /b 1)
set F=/sdcard/Movies/bubie-trailer.mp4
adb shell rm -f %F%
echo.
echo No celular: abre o mundo "Bubie Trailer" e espera aparecer o botao START.
echo Apareceu? Aperta uma tecla AQUI pra comecar a gravar.
pause >nul
start "" /b adb shell screenrecord --bit-rate 20000000 --time-limit 180 %F%
timeout /t 2 /nobreak >nul
echo.
echo GRAVANDO. Agora toca em START no celular e nao encosta mais na tela (uns 2 minutos).
echo Quando aparecer "Done!" no celular, aperta uma tecla aqui.
pause >nul
adb shell pkill -INT screenrecord
timeout /t 4 /nobreak >nul
adb pull %F% bubie-trailer.mp4 && echo Pronto! Me manda o arquivo bubie-trailer.mp4 que ta nesta pasta.
pause
