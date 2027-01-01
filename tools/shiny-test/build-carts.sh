#!/bin/sh
# Builds the test cartridges into $1 (needs arm-none-eabi-gcc).
set -e
cd "$(dirname "$0")"; out=${1:-/tmp/cart}; mkdir -p "$out"
b() { name=$1; shift
  arm-none-eabi-gcc -mthumb -mthumb-interwork -march=armv4t -O2 -fno-toplevel-reorder -ffreestanding \
    -fno-tree-loop-distribute-patterns -nostdlib "$@" -T cart.ld start.s cart.c -lgcc -o "$out/$name.elf"
  arm-none-eabi-objcopy -O binary "$out/$name.elf" "$out/$name.gba"; }
b legend  -DSCENE=0 -DSHIFT=0
b starter -DSCENE=1 -DSHIFT=3
b wild    -DSCENE=2 -DSHIFT=1
b walls   -DSCENE=2 -DSHIFT=7 -DWALLS
b endurance -DSCENE=2 -DSHIFT=5 -DODDS=1000000 -DTRAINER=50
b timed-starter -DSCENE=1 -DSHIFT=4 -DNATURAL
b timed-legend  -DSCENE=0 -DSHIFT=2 -DNATURAL -DSURE=3
b timed-gift    -DSCENE=0 -DSHIFT=3 -DNATURAL -DSIX
b timed-charm   -DSCENE=0 -DSHIFT=6 -DNATURAL -DCHARM=2
