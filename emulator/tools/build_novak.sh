#!/bin/sh
# Builds SERVER.COM of Novak NetWork from src/main/novak. Needs GCC, GNU ld and NASM.
# Usage: build_novak.sh <where to put SERVER.COM>
set -e
target=$1
cd "$(dirname "$0")/../src/main/novak"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
nasm -Wall -Werror -f elf32 entry.asm -o "$work/entry.o"
for source in *.c; do
    gcc -m32 -march=i386 -Os -std=gnu11 -Wall -Wextra -Werror -ffreestanding -fno-pic -fno-stack-protector -fno-builtin \
        -fno-asynchronous-unwind-tables -fcf-protection=none -fno-strict-aliasing -c "$source" -o "$work/${source%.c}.o"
done
ld -m elf_i386 --no-warn-rwx-segments -z noexecstack -T kernel.ld -o "$work/kernel.elf" "$work"/entry.o $(ls "$work"/*.o | grep -v entry.o)
objcopy -O binary "$work/kernel.elf" "$work/KERNEL.BIN"
nasm -Wall -Werror -i "$work/" -f bin loader.asm -o "$target"
