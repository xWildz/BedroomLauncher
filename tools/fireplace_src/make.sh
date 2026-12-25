#!/bin/bash
# Makes the Fireplace app's videos (4K, 30 fps) and the picture of the presents, and puts them in the app.
# Needs gcc, python3 (numpy, scipy, opencv) and ffmpeg with libx265. Takes a few hours and about 10 GB in $1.
#   ./make.sh [work folder]
set -e
src=$(cd "$(dirname "$0")" && pwd); res=$src/../../app/src/main/res; work=${1:-/tmp/fireplace}; mkdir -p "$work/visit"; cd "$work"
for p in hearth fire compose santa; do gcc -O3 -march=native -ffast-math -fopenmp "$src/$p.c" -o $p -lm; done
LOOP=900; FADE=30; VISIT=630; W=3840; H=2160      # frames: the loop, its hidden cross-fade, Santa's visit
S=$((LOOP + FADE))
[ -s hearth.bin ] || ./hearth $W $H 8 hearth.bin
[ -s fire.vol ] || ./fire $S $((S + VISIT)) fire.vol fire.spk .0075
enc() { ffmpeg -y -loglevel error -f rawvideo -pix_fmt rgb24 -s ${W}x$H -r 30 -i - -vf "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p" -c:v libx265 -preset fast -crf $2 \
  -maxrate 24M -bufsize 24M -tag:v hvc1 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -x265-params "keyint=60:min-keyint=60:log-level=error" "$1"; }
[ -s loop.mp4 ] || ./compose hearth.bin fire.vol fire.spk 0 $LOOP $FADE | enc loop.mp4 22
[ -s lights.txt ] || LIGHTONLY=1 LIGHTS=lights.txt ./compose hearth.bin fire.vol fire.spk $S $VISIT 0 visit > /dev/null
[ -s visit/0629.f ] || ./santa hearth.bin lights.txt visit 0 $VISIT 1
[ -s visit.mp4 ] || ./compose hearth.bin fire.vol fire.spk $S $VISIT 0 visit | enc visit.mp4 22
python3 "$src/santa_sound.py" santa.wav
python3 "$src/presents.py" "$work" $S $VISIT presents.png
mkdir -p "$res/raw" "$res/drawable-nodpi"
ffmpeg -y -loglevel error -i loop.mp4 -c copy -movflags +faststart "$res/raw/fireplace.mp4"
ffmpeg -y -loglevel error -i visit.mp4 -i santa.wav -c:v copy -tag:v hvc1 -c:a aac -b:a 160k -shortest -movflags +faststart "$res/raw/fireplace_santa.mp4"
ffmpeg -y -loglevel error -i presents.png -c:v libwebp -quality 92 "$res/drawable-nodpi/fireplace_presents.webp"
ls -la "$res/raw" "$res/drawable-nodpi"
