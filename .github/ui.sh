adb shell settings put secure immersive_mode_confirmations confirmed
sleep 5
mkdir -p shots
adb install -r phone/build/outputs/apk/debug/phone-debug.apk
adb install -r phone/build/outputs/apk/androidTest/debug/phone-debug-androidTest.apk
R=com.bedroom.remote.test/androidx.test.runner.AndroidJUnitRunner
timeout 200 adb shell am instrument -w -e class com.bedroom.remote.PadTest,com.bedroom.remote.PanelTest -e scr big $R > shots/gradle.txt 2>&1
adb shell wm size 720x1280; adb shell wm density 320; sleep 40; adb shell input keyevent HOME; sleep 5
timeout 200 adb shell am instrument -w -e class com.bedroom.remote.PadTest,com.bedroom.remote.PanelTest -e scr small $R >> shots/gradle.txt 2>&1
adb logcat -d -s PANEL:I AndroidRuntime:E TestRunner:E > shots/log.txt
for s in big small; do for f in 1idle 2panel 3confirm 4running 5shiny 6pick 7tab 8count; do adb pull /data/local/tmp/$s-$f.png shots/$s-$f.png; done; done
true
