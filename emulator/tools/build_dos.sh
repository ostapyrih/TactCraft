#!/bin/sh
# Assembles our own DOS programs and puts them on the installer floppy, replacing older ones.
# Needs NASM and mtools.
set -e
cd "$(dirname "$0")/.."
image=${1:-../mod/src/main/resources/tactcraft/freedos/fdsetup.img}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
nasm -Wall -Werror -f bin src/main/dos/term.asm -o "$work/TERM.COM"
mcopy -o -i "$image" "$work/TERM.COM" ::
