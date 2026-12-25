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

software=../mod/src/main/resources/tactcraft/software
mkdir -p "$software"

# floppy image, volume name, text files...; the programs are the .COM files in $work/disk
build_floppy() {
    target=$software/$1.img
    volume=$2
    shift 2
    for text; do
        sed 's/$/\r/' "src/main/dos/$text" > "$work/disk/$(basename "$text" | tr a-z A-Z)"
    done
    touch -d '1990-05-14 12:00' "$work"/disk/*
    rm -f "$target"
    mformat -C -f 360 -N 19900514 -v "$volume" -i "$target" ::
    mcopy -m -i "$target" "$work"/disk/* ::
    rm "$work"/disk/*
}

assemble() {
    nasm -Wall -Werror -i src/main/dos/ -f bin "src/main/dos/$1.asm" -o "$work/disk/$(echo "$1" | tr a-z A-Z).COM"
}

mkdir "$work/disk"
assemble pbx
build_floppy pbx DZVIN_PBX pbx.asm strings.inc console.inc serial2.inc exchange.txt
assemble msc
assemble term
build_floppy operator SOTATELECOM operator/readme.txt operator/hlr.bat operator/msc.txt msc.asm strings.inc console.inc serial2.inc
assemble comm
assemble xfer
build_floppy comm HAYLOFTCOMM comm.asm xfer.asm serial.inc modem.inc modem.txt mobile.txt
assemble bbs
assemble xfer
build_floppy bbs HAYLOFT_BBS bbs.asm xfer.asm serial.inc modem.inc modem.txt bbs.txt
assemble edit
cp tools/tinyasm/TINYASM.EXE "$work/disk/"
build_floppy dev BORSHLAND dev/readme.txt dev/build.bat dev/hello.asm dev/guess.asm dev/switch.asm dev/comport.inc dev/pc.txt \
    exchange.txt modem.txt ../../../tools/tinyasm/LICENSE
assemble edit
build_floppy office MIDSOFT office/readme.txt office/letter.txt office/prices.txt
assemble oc
build_floppy otaman OTAMAN_OC otaman/readme.txt otaman/install.bat oc.asm shell.inc
fonts=src/main/resources/tactcraft/emulator
for version in 2 3; do
    nasm -Wall -Werror -dVERSION=$version -i src/main/dos/ -i $fonts/ -f bin src/main/dos/vikna.asm -o "$work/disk/VIKNA.COM"
    assemble mouse
    if [ $version = 2 ]; then
        cp $fonts/font_8x8.bin "$work/disk/FONT_8X8.BIN"
        build_floppy vikna MIDSOFTVIK2 vikna2/readme.txt vikna/install.bat vikna.asm vikna.icn vikna16.icn shell.inc mouse.asm
    else
        build_floppy vikna3 MIDSOFTVIK3 vikna3/readme.txt vikna/install.bat
    fi
done
assemble gate
assemble netcard
cp tools/network/crynwr/NE1000.COM tools/network/crynwr/NE2000.COM tools/network/crynwr/COPYING.DOC tools/network/mtcp/*.EXE tools/network/mtcp/COPYING.TXT "$work/disk/"
build_floppy net HAYLOFT_NET net/readme.txt net/install.bat net/net.bat net/share.bat net/chat.bat net/ftpall.txt net/ftpshare.txt
