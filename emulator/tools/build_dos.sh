#!/bin/sh
# Assembles our own DOS programs and puts them on the installer floppy, replacing older ones.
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
