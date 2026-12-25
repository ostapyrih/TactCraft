#!/usr/bin/env python3
"""Generates cpu-vectors-386.txt.gz: single 80386 instructions executed by Unicorn (QEMU).

Usage: pip install unicorn && python3 generate_vectors_386.py ../src/test/resources/cpu-vectors-386.txt.gz

Two modes: 16-bit code in real mode with 66 and 67 prefixes, and flat 32-bit code.

Line: mode | code | 8 registers, EIP, EFLAGS before | the same after | compared flags mask | addr=byte,...
In 16-bit mode ES CS SS DS FS GS are 1000 3000 5000 7000 9000 B000. Everything is hexadecimal.
"""
import gzip
import random
import sys

from unicorn import (Uc, UcError, UC_ARCH_X86, UC_MODE_16, UC_MODE_32, UC_HOOK_INTR, UC_HOOK_MEM_READ,
                     UC_HOOK_MEM_WRITE)
from unicorn import x86_const as x

REGS = [getattr(x, "UC_X86_REG_" + n) for n in "EAX ECX EDX EBX ESP EBP ESI EDI EIP EFLAGS".split()]
SEGMENTS = [getattr(x, "UC_X86_REG_" + n) for n in "ES CS SS DS FS GS".split()]
SIZE = 1 << 20
CF, PF, AF, ZF, SF, DF, OF = 1, 4, 0x10, 0x40, 0x80, 0x400, 0x800
ALL = CF | PF | AF | ZF | SF | DF | OF
KEEP = DF
PATTERN = bytes((a * 31 + (a >> 8) * 17 + (a >> 5)) & 0xFF for a in range(SIZE))
STRINGS = [0xA4, 0xA5, 0xA6, 0xA7, 0xAA, 0xAB, 0xAC, 0xAD, 0xAE, 0xAF]
ONE = [*[o for o in range(0x40) if o & 7 < 6], *range(0x40, 0x62), 0x68, 0x69, 0x6A, 0x6B, *range(0x70, 0x8C), 0x8D, 0x8F,
       *range(0x90, 0x9A), *range(0xA0, 0xC4), 0xC6, 0xC7, 0xC8, 0xC9, *range(0xD0, 0xD8 - 4), 0xD7, *range(0xE0, 0xE4),
       0xE8, 0xE9, 0xEB, 0xF5, 0xF6, 0xF7, 0xF8, 0xF9, 0xFC, 0xFD, 0xFE, 0xFF]
TWO = [*range(0x80, 0xA0), 0xA3, 0xA4, 0xA5, 0xAB, 0xAC, 0xAD, 0xAF, 0xB3, 0xB6, 0xB7, 0xBA, 0xBB, 0xBC, 0xBD, 0xBE, 0xBF]
MODRM = {*[o for o in range(0x40) if o & 7 < 4], 0x69, 0x6B, *range(0x80, 0x90), 0xC0, 0xC1, 0xC6, 0xC7,
         0xD0, 0xD1, 0xD2, 0xD3, 0xF6, 0xF7, 0xFE, 0xFF}


def valid(two, op, m):
    mod, reg = m >> 6, m >> 3 & 7
    if two: return not (op == 0xBA and reg < 4)
    if op == 0x8D and mod == 3: return False
    if op in (0x8F, 0xC6, 0xC7) and reg: return False
    if op in (0xC0, 0xC1, *range(0xD0, 0xD4)) and reg == 6: return False
    if op in (0xF6, 0xF7) and reg == 1: return False
    if op == 0xFE and reg > 1: return False
    if op == 0xFF and reg in (3, 5, 7): return False
    return True


def flags(two, op, m, count, bits):
    reg = m >> 3 & 7
    if two:
        if op in (0xA3, 0xAB, 0xB3, 0xBB, 0xBA): return CF | ZF | KEEP
        if op in (0xBC, 0xBD): return ZF | KEEP
        if op == 0xAF: return CF | OF | KEEP
        if op in (0xA4, 0xA5, 0xAC, 0xAD): return ALL if count == 0 else ALL & ~AF & (ALL if count == 1 else ~OF)
        return ALL
    if op < 0x40 and op >> 3 in (1, 4, 6): return ALL & ~AF
    if op in (0x80, 0x81, 0x82, 0x83) and reg in (1, 4, 6): return ALL & ~AF
    if op in (0x84, 0x85, 0xA8, 0xA9): return ALL & ~AF
    if op in (0x69, 0x6B): return CF | OF | KEEP
    if op in (0xC0, 0xC1, *range(0xD0, 0xD4)):
        mask = ALL if count < 2 else ALL & ~OF
        if reg >= 4 and count: mask &= ~AF
        if reg in (4, 5) and count > bits: mask &= ~CF
        return mask
    if op in (0xF6, 0xF7):
        if reg == 0: return ALL & ~AF
        if reg in (4, 5): return CF | OF | KEEP
        if reg in (6, 7): return KEEP
    return ALL


class Mode:
    def __init__(self, bits):
        self.bits = bits
        self.uc = uc = Uc(UC_ARCH_X86, UC_MODE_16 if bits == 16 else UC_MODE_32)
        uc.mem_map(0, SIZE)
        uc.mem_write(0, PATTERN)
        self.accesses, self.writes, self.faults = [], set(), []
        uc.hook_add(UC_HOOK_MEM_READ | UC_HOOK_MEM_WRITE, lambda u, k, a, s, v, _: self.accesses.append((a, s)))
        uc.hook_add(UC_HOOK_MEM_WRITE, lambda u, k, a, s, v, _: self.writes.update(range(a, a + s)))
        uc.hook_add(UC_HOOK_INTR, lambda u, n, _: (self.faults.append(n), u.emu_stop()))
        if bits == 16:
            for i, s in enumerate(SEGMENTS): uc.reg_write(s, 0x1000 + 0x2000 * i)
        self.base = 0x30000 if bits == 16 else 0

    def attempt(self, rnd, two, op, m, repeat):
        uc, small = self.uc, self.bits == 16
        o32, a32 = rnd.random() < .5, rnd.random() < .5
        bits = 32 if o32 else 16
        top = 0xF000 if small else 0xE0000

        def value():
            return rnd.choice([rnd.getrandbits(32), rnd.getrandbits(32), rnd.getrandbits(16), rnd.randrange(0x1000, top),
                               rnd.randrange(0x1000, top), 0, 1, 0x80, 0xFF, 0x7FFF, 0x8000, 0xFFFF, 0x7FFFFFFF, 0x80000000,
                               0xFFFFFFFF])
        regs = [value() for _ in range(8)]
        regs[4] = rnd.randrange(0x1000, top) & ~3
        if rnd.random() < .7:
            for r in rnd.sample(range(8), 4):
                if r != 4: regs[r] = rnd.randrange(0x1000, 0x8000 if small else 0x40000)
        if op in (0xC8, 0xC9): regs[5] = rnd.randrange(0x1000, top)
        start = rnd.randrange(0x1000, 0xF000 if small else 0xF0000)
        regs += [start, rnd.getrandbits(16) & (CF | PF | AF | ZF | SF | DF | OF) | 2]
        tail = bytearray(rnd.getrandbits(8) for _ in range(10))
        if op in STRINGS and not two:
            regs[6] = rnd.randrange(0x1000, 0xE000); regs[7] = rnd.randrange(0x1000, 0xE000)
        if repeat: regs[1] = rnd.randrange(0, 12)
        count = 1
        if not two and op in (0xD2, 0xD3) or two and op in (0xA5, 0xAD):
            regs[1] = regs[1] & ~0xFF | rnd.randrange(0, 32); count = regs[1] & 0xFF
        # Displacements: mostly near, and an immediate count that is defined.
        has = two and op not in range(0x80, 0x90) or not two and op in MODRM
        displacement = 0
        if has:
            mod, rm = m >> 6, m & 7
            sib = 0
            if a32 and mod != 3 and rm == 4:
                sib = 1
                if tail[0] & 7 == 5 and mod == 0: displacement = 4
            if a32 and mod == 0 and rm == 5: displacement = 4
            if not a32 and mod == 0 and rm == 6: displacement = 2
            if mod == 1: displacement = 1
            if mod == 2: displacement = 4 if a32 else 2
            if displacement == 4:
                tail[sib:sib + 4] = rnd.randrange(0, 0x4000).to_bytes(4, "little")
            at = sib + displacement
            if not two and op in (0xC0, 0xC1) or two and op in (0xA4, 0xAC):
                tail[at] = rnd.randrange(0, 32); count = tail[at]
        elif op in range(0xA0, 0xA4) and a32:
            tail[0:4] = rnd.randrange(0, top).to_bytes(4, "little")
        elif op == 0xC8:
            tail[1] &= 7; tail[2] = rnd.randrange(0, 6)
        elif (op in (0xE8, 0xE9) and not two or two and op in range(0x80, 0x90)) and o32:
            tail[0:4] = (rnd.randrange(0x100, 0xF000) - start & 0xFFFFFFFF).to_bytes(4, "little")
        elif op == 0xC2:
            tail[1] &= 0x7F  # QEMU takes it for a signed number
        if two and op in (0xA4, 0xA5, 0xAC, 0xAD) and count > bits: return None
        if small and has and a32 and mod != 3 and not (mod == 0 and rm == 5):
            # Unicorn does not check limits, and the access could land in another segment.
            b, i = (tail[0] & 7, tail[0] >> 3 & 7) if rm == 4 else (rm, 4)
            offset = (0 if b == 5 and mod == 0 else regs[b]) + (0 if i == 4 else regs[i] << (tail[0] >> 6))
            offset += {0: 0, 1: 128, 4: 0x4000}[displacement]
            if offset & 0xFFFFFFFF > 0xF000 or offset >> 32: return None
        if op == 0xC8 and not two and not small and not o32: return None  # sources differ about the upper half of EBP
        size = 8 if not op & 1 and not two else bits
        prefixes = [p for p, on in ((0x66, o32 == small), (0x67, a32 == small)) if on]
        if small and rnd.random() < .2: prefixes.append(rnd.choice([0x26, 0x2E, 0x36, 0x3E, 0x64, 0x65]))
        if repeat: prefixes.append(repeat)
        rnd.shuffle(prefixes)
        code = bytes(prefixes + ([0x0F] if two else []) + [op] + ([m] if has else [])) + bytes(tail)
        address = self.base + start
        uc.mem_write(address, code)
        uc.ctl_flush_tb()  # other code may have been here before
        self.accesses.clear(); self.writes.clear(); self.faults.clear()
        for r, v in zip(REGS, regs): uc.reg_write(r, v)
        if small: uc.reg_write(x.UC_X86_REG_CS, 0x3000)
        result = None
        try:
            length = len(code) - len(tail)
            if repeat: uc.emu_start(address, address + length)
            else: uc.emu_start(address, SIZE + 1, count=1)
            after = [uc.reg_read(r) & 0xFFFFFFFF for r in REGS]
            divide = not two and op in (0xF6, 0xF7) and m >> 3 & 7 >= 6
            minus = divide and m >> 3 & 7 == 7 and after[0] & (1 << size) - 1 in (0x80, 0x8000, 0x80000000)
            if divide and after[8] == regs[8]: self.faults.append(0)
            bases = [0x10000 + 0x20000 * i for i in range(6)] if small else [0]
            outside = small and any(not any(b <= a and a + n <= b + 0x10000 for b in bases) for a, n in self.accesses) \
                or any(-8 < a % 0x10000 - 0x10000 < 0 or a % 0x10000 < 8 for a, _ in self.accesses)
            own = any(a < address + 16 and a + n > address - 4 for a, n in self.accesses)
            if small and after[8] > 0xFFFF: outside = True
            if not self.faults and not outside and not own and not minus:
                dump = ",".join("%x=%02x" % (a, uc.mem_read(a, 1)[0]) for a in sorted(self.writes))
                result = "|".join([str(self.bits), code.hex(), " ".join("%x" % v for v in regs),
                                   " ".join("%x" % v for v in after), "%x" % flags(two, op, m, count, size), dump])
        except UcError:
            pass
        for a in self.writes:
            if a < SIZE: uc.mem_write(a, PATTERN[a:a + 1])
        uc.mem_write(address, PATTERN[address:address + len(code)])
        return result


def main():
    rnd = random.Random(80386)
    lines = []
    forms = [(False, op, 0) for op in ONE] + [(True, op, 0) for op in TWO] + [(False, op, r) for op in STRINGS for r in (0xF2, 0xF3)]
    for bits in (16, 32):
        mode = Mode(bits)
        for two, op, repeat in forms:
            group = not two and op in (0x80, 0x81, 0x83, 0xC0, 0xC1, 0xD0, 0xD1, 0xD2, 0xD3, 0xF6, 0xF7, 0xFE, 0xFF) or two and op == 0xBA
            wanted, found, tries = 160 if group else 30, 0, 0
            while found < wanted and tries < wanted * 40:
                tries += 1
                m = rnd.getrandbits(8)
                if (two or op in MODRM) and not valid(two, op, m): continue
                line = mode.attempt(rnd, two, op, m, repeat)
                if line:
                    lines.append(line)
                    found += 1
            if found < wanted: print("%d-bit %sopcode %02x rep %02x: only %d vectors" % (bits, "0F " if two else "", op, repeat, found))
    with open(sys.argv[1], "wb") as raw, gzip.GzipFile("", "wb", 9, raw, mtime=0) as out:
        out.write(("\n".join(lines) + "\n").encode())
    print(len(lines), "vectors")


main()
