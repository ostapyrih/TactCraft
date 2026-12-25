#!/bin/sh
# Assembles the test programs. Needs nasm.
cd "$(dirname "$0")" || exit 1
nasm -f bin -DCPU=386 protected.asm -o ../resources/protected-386.bin
nasm -f bin -DCPU=286 protected.asm -o ../resources/protected-286.bin
nasm -f bin sieve32.asm -o ../resources/sieve32.bin
nasm -f bin video.asm -o ../resources/video.bin
