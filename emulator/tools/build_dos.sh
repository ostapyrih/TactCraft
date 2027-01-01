#!/bin/sh
# Assembles our own DOS programs and puts them on the installer floppy, replacing older ones,
# and builds the floppies of our other software.
# Needs NASM and mtools.
set -e
cd "$(dirname "$0")/.."
image=${1:-../mod/src/main/resources/tactcraft/freedos/fdsetup.img}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for program in term xfer diskcopy ask; do
    nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/$program.asm -o "$work/$program.COM"
    mcopy -o -i "$image" "$work/$program.COM" ::
done

for name in fdconfig.sys fdauto.bat fdconfig.hd fdauto.hd fddone.hd; do
    sed 's/$/\r/' "src/main/freedos/$name" > "$work/$name"
    mcopy -o -i "$image" "$work/$name" ::
done

software=../mod/src/main/resources/tactcraft/software
mkdir -p "$software"

# floppy image, volume name, text files...; the programs are the .COM files in $work/disk
build_floppy() {
    name=$1
    volume=$2
    shift 2
    for text; do
        sed 's/$/\r/' "src/main/dos/$text" > "$work/disk/$(basename "$text" | tr a-z A-Z)"
    done
    touch -d '1990-05-14 12:00' "$work"/disk/*
    for size in $sizes; do
        target=$software/$name.img
        [ "$sizes" = "$size" ] || [ $size = 1200 ] || [ $size = 360 ] || target=$software/${name}_$size.img
        rm -f "$target"
        mformat -C -f $size -N 19900514 -v "$volume" -B "$work/program.bin" -i "$target" ::
        mcopy -m -i "$target" "$work"/disk/* ::
    done
    rm "$work"/disk/*
}

assemble() {
    nasm -Wall -Werror -i src/main/dos/ -f bin "src/main/dos/$1.asm" -o "$work/disk/$(echo "$1" | tr a-z A-Z).COM"
}

# The same program for Vikna. Its name begins with V, so that both can be in one directory.
assemble_window() {
    nasm -Wall -Werror -dWINDOW -i src/main/dos/ -f bin "src/main/dos/$1.asm" -o "$work/disk/V$(echo "$1" | tr a-z A-Z).COM"
}

mkdir "$work/disk"
nasm -Wall -Werror -f bin src/main/dos/program.asm -o "$work/program.bin"

# The installer on a 3.5" floppy, with the same boot sector
mkdir "$work/system"
mcopy -m -i "$image" '::*' "$work/system/"
dd if="$image" of="$work/boot.bin" bs=512 count=1 2>/dev/null
rm -f "${image%.img}_720.img"
mformat -C -f 720 -N 19900514 -v FDSETUP -B "$work/boot.bin" -i "${image%.img}_720.img" ::
mcopy -m -i "${image%.img}_720.img" "$work/system/KERNEL.SYS" ::
mkdir "$work/kernel"
mv "$work/system/KERNEL.SYS" "$work/kernel/"
mcopy -m -i "${image%.img}_720.img" "$work"/system/* ::

# Most software is for every computer and comes on two kinds of floppies. The second image has its size in the name.
sizes="360 720"
assemble pbx
assemble_window pbx
build_floppy pbx DZVIN_PBX pbx/install.bat pbx.asm pbxwin.inc strings.inc settings.inc console.inc cmdwin.inc pane.inc vikna.inc serial2.inc exchange.txt
assemble msc
assemble_window msc
assemble term
build_floppy operator SOTATELECOM operator/install.bat operator/readme.txt operator/hlr.bat operator/msc.txt msc.asm mscwin.inc strings.inc settings.inc console.inc cmdwin.inc pane.inc vikna.inc serial2.inc
assemble comm
assemble_window comm
assemble xfer
assemble remote
assemble repo          # to take programs from an ender archive
assemble_window repo
build_floppy comm HAYLOFTCOMM comm/install.bat remote.asm comm.asm commwin.inc pane.inc settings.inc vikna.inc xfer.asm serial.inc modem.inc modem.txt mobile.txt
assemble bbs
assemble_window bbs
assemble xfer
build_floppy bbs HAYLOFT_BBS bbs/install.bat bbs.asm bbslines.inc bbswin.inc pane.inc settings.inc vikna.inc xfer.asm serial.inc modem.inc modem.txt bbs.txt
assemble edit
assemble repo
assemble_window repo
assemble basic
cp tools/tinyasm/TINYASM.EXE "$work/disk/"
# Tinyasm wants numbers like 0x4C00
sed -E 's/\b([0-9][0-9A-F]*)h\b/0x\1/g; s/$/\r/' src/main/dos/vikna.inc > "$work/disk/VIKNA.INC"
build_floppy dev BORSHLAND dev/readme.txt dev/install.bat dev/basic/basic.txt dev/basic/hello.bas dev/basic/guess.bas \
    dev/basic/snake.bas dev/basic/picture.bas dev/basic/switch.bas dev/repo.txt dev/build.bat dev/hello.asm dev/window.asm dev/guess.asm dev/switch.asm dev/comport.inc dev/pc.txt \
    exchange.txt modem.txt ../../../tools/tinyasm/LICENSE
assemble edit
build_floppy office MIDSOFT office/readme.txt office/letter.txt office/prices.txt
sizes="360 720"
assemble drvlink
nasm -Wall -Werror -dDRIVER -i src/main/dos/ -f bin src/main/dos/drvlink.asm -o "$work/disk/DRVLINK.SYS"
nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/carddrv.asm -o "$work/disk/CARDDRV.SYS"
assemble battery
build_floppy drives HAYLOFTDRV drives/readme.txt drives/install.bat drvlink.asm drvlink.inc carddrv.asm blockdrv.inc battery.asm
sizes=360
assemble oc
build_floppy otaman OTAMAN_OC otaman/readme.txt otaman/install.bat oc.asm shell.inc
fonts=src/main/resources/tactcraft/emulator
for version in 2 3; do
    nasm -Wall -Werror -dVERSION=$version -i src/main/dos/ -i $fonts/ -f bin src/main/dos/vikna.asm -o "$work/disk/VIKNA.COM"
    assemble mouse
    if [ $version = 2 ]; then
        cp $fonts/font_8x8.bin "$work/disk/FONT_8X8.BIN"
        sizes=1200
        build_floppy vikna2 MIDSOFTVIK2 vikna2/readme.txt vikna/install.bat vikna.asm vikapi.inc vikna.icn vikna16.icn shell.inc mouse.asm
    else
        sizes=1440
        build_floppy vikna3 MIDSOFTVIK3 vikna3/readme.txt vikna/install.bat
    fi
done
# FreeDOS for the palmtop, which has no floppy drive, on a memory card of 512 KB: what a new one has on its disk
# (see PalmtopDisk), and the programs that prepare the disk.
card="$(dirname "$image")/fdcard.img"
mkdir "$work/card" "$work/card/FREEDOS"
for file in attrib.com command.com deltree.com fdapm.com mem.exe more.exe xcopy.exe term.COM xfer.COM; do
    cp "$work/system/$file" "$work/card/FREEDOS/"
done
nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/drvlink.asm -o "$work/card/FREEDOS/DRVLINK.COM"
nasm -Wall -Werror -dDRIVER -i src/main/dos/ -f bin src/main/dos/drvlink.asm -o "$work/card/FREEDOS/DRVLINK.SYS"
nasm -Wall -Werror -i src/main/dos/ -f bin src/main/dos/battery.asm -o "$work/card/FREEDOS/BATTERY.COM"
for file in command.com fdisk.exe fdisk.ini format.exe sys.com vinfo.com ask.COM fdconfig.sys; do
    cp "$work/system/$file" "$work/card/"
done
sed 's/$/\r/' src/main/freedos/card_fdauto.bat > "$work/card/FDAUTO.BAT"
sed 's/$/\r/' src/main/freedos/card_fddone.bat > "$work/card/FREEDOS/FDDONE.BAT"
{ cat src/main/freedos/fdauto.hd; echo 'echo A: memory card   C: disk   D: portable drive or other computer'; } | sed 's/$/\r/' > "$work/card/FDAUTO.HD"
{ cat src/main/freedos/fdconfig.hd; echo 'DEVICE=C:\FREEDOS\DRVLINK.SYS 1'; } | sed 's/$/\r/' > "$work/card/FDCONFIG.HD"
find "$work/card" -exec touch -d '1990-05-14 12:00' {} +
rm -f "$card"
mformat -C -t 32 -h 2 -n 16 -c 2 -N 19900514 -v FDCARD -B "$work/boot.bin" -i "$card" ::
mcopy -m -i "$card" "$work/kernel/KERNEL.SYS" ::
mcopy -s -m -i "$card" "$work"/card/* ::
# Pocket Vikna for the palmtop comes on a memory card of 512 KB.
nasm -Wall -Werror -dVERSION=1 -i src/main/dos/ -i $fonts/ -f bin src/main/dos/vikna.asm -o "$work/disk/VIKNA.COM"
nasm -Wall -Werror -dWINDOW -i src/main/dos/ -f bin src/main/dos/edit.asm -o "$work/disk/NOTEPAD.COM"
for program in datebook phones calc clock battery; do
    assemble $program
done
for text in pocket/readme.txt pocket/install.bat datebook.asm phones.asm; do
    sed 's/$/\r/' "src/main/dos/$text" > "$work/disk/$(basename "$text" | tr a-z A-Z)"
done
touch -d '1991-09-02 12:00' "$work"/disk/*
rm -f "$software/pocket.img"
mformat -C -t 32 -h 2 -n 16 -c 2 -N 19910902 -v POCKETVIKNA -i "$software/pocket.img" ::
mcopy -m -i "$software/pocket.img" "$work"/disk/* ::
rm "$work"/disk/*
sizes="360 720"
assemble play
assemble_window play
python3 tools/make_recordings.py "$work/disk"
build_floppy sound BLINCHYK sound/readme.txt sound/install.bat sound/song.txt sound/odejoy.tun sound/shchedr.tun sound/minuet.tun \
    sound/blinchyk.tun play.asm vikna.inc
games=../../../../console/src/main/games
nasm -Wall -Werror -i src/main/dos/ -i src/main/resources/tactcraft/emulator/ -f bin src/main/dos/asm65.asm -o "$work/disk/ASM65.COM"
nasm -Wall -Werror -i src/main/dos/ -i $fonts/ -f bin src/main/dos/gbasic.asm -o "$work/disk/GBASIC.COM"
nasm -Wall -Werror -i src/main/dos/ -i $fonts/ -f bin src/main/dos/tiles.asm -o "$work/disk/TILES.COM"
assemble tunes
assemble game
assemble burn
assemble label
nasm -Wall -Werror -dTRY -i src/main/dos/ -f bin src/main/dos/burn.asm -o "$work/disk/TRY.COM"
assemble edit
assemble repo
cp ../console/src/main/resources/tactcraft/cartridge/snake.nes "$work/disk/SNAKE.NES"
build_floppy gamedev PIXELON_KIT gamedev/readme.txt gamedev/games.txt gamedev/install.bat gamedev/build.bat dev/repo.txt \
    gamedev/gbasic.txt gamedev/caves.bas gamedev/caves.sng gamedev/hello.bas gamedev/share.bat $games/library.inc $games/hardware.inc $games/snake.asm $games/snake.til $games/empty.asm $games/empty.til
sizes="1200 720"
for program in clock calc cards mines paint; do
    assemble $program
done
nasm -Wall -Werror -dWINDOW -i src/main/dos/ -f bin src/main/dos/edit.asm -o "$work/disk/NOTEPAD.COM"
build_floppy fun MIDSOFT_FUN fun/readme.txt fun/install.bat vikna.inc canvas.inc clock.asm calc.asm cards.asm mines.asm paint.asm edit.asm notepad.inc
assemble workgrp
build_floppy workgroups MIDSOFT_WFW workgroups/readme.txt workgroups/install.bat workgrp.asm vikna.inc pane.inc settings.inc
sizes="360 720"
assemble gate
assemble netcom
assemble netcard
assemble netset
assemble router
assemble mozaika
assemble_window mozaika
assemble websrv
cp tools/network/crynwr/NE1000.COM tools/network/crynwr/NE2000.COM tools/network/crynwr/COPYING.DOC tools/network/mtcp/*.EXE tools/network/mtcp/COPYING.TXT "$work/disk/"
build_floppy net HAYLOFT_NET net/readme.txt net/install.bat net/net.bat net/route.bat net/tracert.bat net/share.bat net/chat.bat net/ftpall.txt net/ftpshare.txt net/index.htm
sizes=720
tools/build_novak.sh "$work/disk/SERVER.COM"
cp src/main/dos/novak/setup.bat "$work/disk/INSTALL.BAT"
cp src/main/dos/novak/server.txt "$work/disk/README.TXT"
sed -i 's/$/\r/' "$work/disk/INSTALL.BAT" "$work/disk/README.TXT"
build_floppy novak NOVAK_NW311 novak/index.htm novak/guest.htm novak/guest.frm
sizes="360 720"
assemble nvx
assemble netcard
assemble netcom
for tool in LOGIN LOGOUT SETPASS WHOAMI SLIST USERLIST CAPTURE QUEUE; do
    nasm -Wall -Werror -dTOOL_$tool -i src/main/dos/ -f bin src/main/dos/novak.asm -o "$work/disk/$tool.COM"
done
for program in mail talk; do
    assemble $program
    assemble_window $program
done
cp tools/network/crynwr/NE1000.COM tools/network/crynwr/NE2000.COM tools/network/crynwr/COPYING.DOC "$work/disk/"
cp src/main/dos/novak/client.txt "$work/disk/README.TXT"
sed -i 's/$/\r/' "$work/disk/README.TXT"
build_floppy novakdos NOVAK_DOS novak/novak.bat novak/install.bat nvx.asm nvx.inc
