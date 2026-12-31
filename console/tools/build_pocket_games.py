#!/usr/bin/env python3
"""Builds the games in console/src/main/games/pocket into small cartridges. Needs sdcc."""
import os, re, subprocess, sys, tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOURCE = os.path.join(ROOT, 'console/src/main/games/pocket')
TARGET = os.path.join(ROOT, 'console/src/main/resources/tactcraft/cartridge')
FONT = open(os.path.join(ROOT, 'emulator/src/main/resources/tactcraft/emulator/font_8x8.bin'), 'rb').read()
FIRST = 128
KEEPS_RECORDS = {'snake', 'mines'}


def array(name, data):
    return 'static const u8 %s[] = {%s};\n' % (name, ','.join(map(str, data)))


def tiles(name):
    """Palettes for the console with colours, as BACK or FRONT, a number and four colours from light to dark. Then names of
    pictures, each with its palette, if not 0, and eight rows below it."""
    out, data, paints, count, colours = '', bytearray(), [], 0, bytearray(128)
    for line in open(os.path.join(SOURCE, name + '.til')).read().split('\n'):
        if not line:
            continue
        if re.match('(BACK|FRONT) ', line):
            kind, number, *shades = line.split()
            for i, shade in enumerate(shades):
                red, green, blue = (int(shade[k:k + 2], 16) >> 3 for k in (0, 2, 4))
                at = (64 if kind == 'FRONT' else 0) + int(number) * 8 + i * 2
                colours[at:at + 2] = (red | green << 5 | blue << 10).to_bytes(2, 'little')
        elif re.fullmatch('[.123]{8}', line):
            row = line.replace('.', '0')
            data += bytes([int(''.join(str(int(c) & 1) for c in row), 2), int(''.join(str(int(c) >> 1) for c in row), 2)])
        else:
            assert len(data) == count * 16, (name, line)
            line, _, paint = line.partition(' ')
            paints.append(int(paint or 0))
            out += '#define T_%s %d\n' % (line, FIRST + count)
            count += 1
    assert len(data) == count * 16, name
    return out + array('tiles', data) + (array('paints', paints) + array('colours', colours)).replace('static ', '')


def cartridge(name, ihx):
    rom = bytearray(0x8000)
    for line in open(ihx):
        size, at, kind = int(line[1:3], 16), int(line[3:7], 16), int(line[7:9], 16)
        if kind == 0:
            rom[at:at + size] = bytes.fromhex(line[9:9 + size * 2])
    title = ('KHLOP ' + name.upper()).encode()
    rom[0x134:0x134 + len(title)] = title
    rom[0x143] = 0x80  # for both consoles
    rom[0x147], rom[0x149] = (9, 2) if name in KEEPS_RECORDS else (0, 0)
    rom[0x14D] = -sum(rom[0x134:0x14D]) - 25 & 0xFF
    total = sum(rom) & 0xFFFF
    rom[0x14E:0x150] = total.to_bytes(2, 'big')
    return rom


for name in sys.argv[1:] or sorted(f[:-4] for f in os.listdir(SOURCE) if f.endswith('.til')):
    with tempfile.TemporaryDirectory() as folder:
        open(os.path.join(folder, 'font.h'), 'w').write(array('font', FONT[32 * 8:127 * 8]))
        open(os.path.join(folder, name + '.h'), 'w').write(tiles(name))
        subprocess.run(['sdasgb', '-o', 'start.rel', os.path.join(SOURCE, 'start.s')], check=True, cwd=folder)
        for part in ('kit', name):
            subprocess.run(['sdcc', '-msm83', '--std-c11', '--opt-code-speed', '-I', folder, '-I', SOURCE, '-c', '-o', part + '.rel', os.path.join(SOURCE, part + '.c')],
                           check=True, cwd=folder)
        subprocess.run(['sdcc', '-msm83', '--no-std-crt0', '--code-loc', '0x200', '--data-loc', '0xC0A0', '-o', 'game.ihx', 'start.rel', 'kit.rel', name + '.rel'],
                       check=True, cwd=folder)
        rom = cartridge(name, os.path.join(folder, 'game.ihx'))
    open(os.path.join(TARGET, 'pocket_' + name + '.gb'), 'wb').write(rom)
    print(name, sum(1 for b in rom if b), 'bytes that are not empty')
