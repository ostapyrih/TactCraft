#!/bin/sh
# Assembles our own DOS programs and puts them on the installer floppy, replacing older ones,
# and builds the floppies of our other software.
# Needs NASM and mtools.
set -e
cd "$(dirname "$0")/.."
image=${1:-../mod/src/main/resources/tactcraft/freedos/fdsetup.img}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for program in term xfer diskcopy; do
    nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/$program.asm -o "$work/$program.COM"
    mcopy -o -i "$image" "$work/$program.COM" ::
done

# The floppy with software for telephone exchanges
pbx=../mod/src/main/resources/tactcraft/software/pbx.img
mkdir -p "$(dirname "$pbx")"
nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/pbx.asm -o "$work/PBX.COM"
for text in src/main/dos/pbx.asm src/main/dos/serial.inc src/main/dos/exchange.txt; do
    sed 's/$/\r/' "$text" > "$work/$(basename "$text" | tr a-z A-Z)"
done
touch -d '1990-05-14 12:00' "$work"/*
rm -f "$pbx"
mformat -C -f 360 -N 19900514 -v DZVIN_PBX -i "$pbx" ::
mcopy -m -i "$pbx" "$work/PBX.COM" "$work/PBX.ASM" "$work/SERIAL.INC" "$work/EXCHANGE.TXT" ::
