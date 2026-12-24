#!/bin/sh
# Assembles the BIOS into the resources. The binary is committed so that building the mod needs no NASM.
set -e
cd "$(dirname "$0")/.."
nasm -Wall -Werror -f bin src/main/bios/bios.asm -o src/main/resources/tactcraft/emulator/bios.bin
