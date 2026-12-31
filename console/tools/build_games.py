#!/usr/bin/env python3
"""Builds the games in console/src/main/games into cartridges. Needs ca65 and ld65 (package cc65)."""
import os, re, subprocess, sys, tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOURCE = os.path.join(ROOT, 'console/src/main/games')
TARGET = os.path.join(ROOT, 'console/src/main/resources/tactcraft/cartridge')
FONT = open(os.path.join(ROOT, 'emulator/src/main/resources/tactcraft/emulator/font_8x8.bin'), 'rb').read()


def tiles(name):
    """4 KB of background tiles with letters from 32 on, then 4 KB of sprites (256 and more in the text file)."""
    out = bytearray(0x2000)
    for letter in range(32, 127):
        glyph = FONT[letter * 8:letter * 8 + 8]
        out[letter * 16:letter * 16 + 16] = glyph + glyph
    rows, number = [], None
    for line in open(os.path.join(SOURCE, name + '.til')):
        line = line.strip()
        if re.fullmatch('[.123]{8}', line) and number is not None and len(rows) < 8:
            rows.append(line.replace('.', '0'))
            if len(rows) == 8:
                for y, row in enumerate(rows):
                    out[number * 16 + y] = int(''.join(str(int(c) & 1) for c in row), 2)
                    out[number * 16 + 8 + y] = int(''.join(str(int(c) >> 1) for c in row), 2)
                rows, number = [], None
        elif re.match(r'\d+\b', line):
            assert not rows, (name, line)
            number = int(line.split()[0])
    assert not rows
    return bytes(out)


def runner():
    """What GBASIC puts into its cartridges, and what it has to know about it."""
    source, target = os.path.join(SOURCE, 'basic/runner'), os.path.join(ROOT, 'emulator/src/main/dos/gamedev')
    with tempfile.TemporaryDirectory() as folder:
        part, whole = os.path.join(folder, 'runner.o'), os.path.join(folder, 'runner.bin')
        subprocess.run(['ca65', '-W1', '-I', SOURCE, '-o', part, source + '.asm'], check=True)
        subprocess.run(['ld65', '-C', source + '.cfg', '-o', whole, part], check=True)
        data = open(whole, 'rb').read()
    program, vectors = data[:-6].rstrip(b'\0'), data[-6:]
    open(os.path.join(target, 'runner.bin'), 'wb').write(program)
    text = open(source + '.asm').read()
    lines = ['; Made by console/tools/build_games.py of console/src/main/games/basic/runner.asm']
    lines += ['OP_%s equ %d' % (name, i) for i, name in enumerate(re.findall(r'; OP (\w+)$', text, re.M))]
    lines += ['GAME_%s equ 0%sh' % pair for pair in re.findall(r'^(\w+) += \$(\w+) +; LAYOUT', text, re.M)]
    lines.append('%define GAME_VECTORS ' + ', '.join(str(b) for b in vectors))
    open(os.path.join(target, 'runner.inc'), 'w').write('\n'.join(lines) + '\n')
    print('runner', len(program))


os.makedirs(TARGET, exist_ok=True)
if len(sys.argv) == 1:
    runner()
for name in sys.argv[1:] or sorted(f[:-4] for f in os.listdir(SOURCE) if f.endswith('.asm') and f != 'empty.asm'):
    with tempfile.TemporaryDirectory() as folder:
        open(os.path.join(folder, name + '.chr'), 'wb').write(tiles(name))
        part = os.path.join(folder, name + '.o')
        # The pictures are for our own assembler: ASM65 on the floppy of the game kit
        source = os.path.join(folder, name + '.asm')
        open(source, 'w').write(open(os.path.join(SOURCE, name + '.asm')).read().replace('.tiles "%s.til"' % name, '.incbin "%s.chr"' % name))
        subprocess.run(['ca65', '-W1', '--bin-include-dir', folder, '-I', SOURCE, '-o', part, source], check=True)
        subprocess.run(['ld65', '-C', os.path.join(SOURCE, 'cartridge.cfg'), '-o', os.path.join(TARGET, name + '.nes'), part], check=True)
    print(name, os.path.getsize(os.path.join(TARGET, name + '.nes')))
