#!/bin/sh
# Builds the craftable FreeDOS installer: one 360 KB floppy that sets up an XT hard disk.
# Needs curl, unzip and mtools. Usage: build_freedos_floppy.sh OUTPUT.img
#
# The programs come unmodified from the FreeDOS 1.4 Floppy Edition. FreeDOS is free software, mostly
# under the GNU GPL; whoever distributes the image must also offer the sources (https://www.freedos.org).
set -e
URL=https://www.ibiblio.org/pub/micro/pc-stuff/freedos/files/distributions/1.4/FD14-FloppyEdition.zip
SHA256=45b1fa7c52dd996c3bfa5e352ffcd410781b952a6ad629f15a4c9ec4bbaefc5a

[ $# -eq 1 ] || { echo "usage: $0 OUTPUT.img" >&2; exit 2; }
scripts=$(cd "$(dirname "$0")/../src/main/freedos" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

curl -fsSL -o "$work/fd.zip" "$URL"
echo "$SHA256  $work/fd.zip" | sha256sum -c --quiet
unzip -qj "$work/fd.zip" 720k/x86BOOT.img -d "$work"
source="$work/x86BOOT.img"
mkdir "$work/files"
mcopy -i "$source" ::KERNEL.SYS "$work/files/"
for name in command.com fdisk.exe fdisk.ini format.exe sys.com vinfo.com mem.exe more.com more.exe fdapm.com \
        xcopy.exe deltree.com attrib.com; do
    mcopy -i "$source" "::freedos/bin/$name" "$work/files/" 2>/dev/null || [ "$name" = more.com ]
done
for name in fdconfig.sys fdauto.bat fdconfig.hd fdauto.hd fddone.hd; do
    sed 's/$/\r/' "$scripts/$name" > "$work/files/$name"
done

# Reuse the FreeDOS boot sector; mformat fills in the parameters of a 360 KB floppy.
dd if="$source" of="$work/boot.bin" bs=512 count=1 2>/dev/null
rm -f "$1"
mformat -C -f 360 -v FDSETUP -B "$work/boot.bin" -i "$1" ::
mcopy -i "$1" "$work/files/KERNEL.SYS" ::
for file in "$work"/files/*; do
    [ "$(basename "$file")" = KERNEL.SYS ] || mcopy -i "$1" "$file" ::
done
"$(dirname "$0")/build_dos.sh" "$(realpath "$1")"
mdir -i "$1" ::
