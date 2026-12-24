#!/usr/bin/env python3
"""Generates cpu-vectors.txt.gz: single 8086 instructions executed by Unicorn (QEMU).

Usage: pip install unicorn && python3 generate_vectors.py ../src/test/resources/cpu-vectors.txt.gz

Cases where later x86 differs from the 8086, or where the segment or the address space
wraps, are left out; Cpu8086Test covers those by hand.

Line: code | 13 registers and flags before | the same after | compared flags mask | addr=byte,...
Registers: AX CX DX BX SP BP SI DI ES CS SS DS IP FLAGS. Everything is hexadecimal.
"""
import gzip
import random
import sys

from unicorn import Uc, UcError, UC_ARCH_X86, UC_MODE_16, UC_HOOK_INTR, UC_HOOK_MEM_READ, UC_HOOK_MEM_WRITE
from unicorn import x86_const as x

REGS = [getattr(x, "UC_X86_REG_" + n) for n in
        "AX CX DX BX SP BP SI DI ES CS SS DS IP EFLAGS".split()]
SIZE = 1 << 20
CF, PF, AF, ZF, SF, DF, OF = 1, 4, 0x10, 0x40, 0x80, 0x400, 0x800
ALL = CF | PF | AF | ZF | SF | 0x100 | 0x200 | DF | OF
PATTERN = bytes((a * 31 + (a >> 8) * 17 + (a >> 5)) & 0xFF for a in range(SIZE))
STRINGS = [0xA4, 0xA5, 0xA6, 0xA7, 0xAA, 0xAB, 0xAC, 0xAD, 0xAE, 0xAF]
SKIP = {0x0F, 0x26, 0x2E, 0x36, 0x3E, 0x54, *range(0x60, 0x70), 0x9B, 0x9C, 0xC0, 0xC1, 0xC8, 0xC9,
        0xCC, 0xCD, 0xCE, 0xD6, *range(0xD8, 0xE0), *range(0xE4, 0xE8), *range(0xEC, 0xF5)}
MODRM = {*[o for o in range(0x40) if o & 7 < 4], *range(0x80, 0x90), 0xC4, 0xC5, 0xC6, 0xC7,
         0xD0, 0xD1, 0xD2, 0xD3, 0xF6, 0xF7, 0xFE, 0xFF}


def valid(op, modrm):
    mod, reg = modrm >> 6, modrm >> 3 & 7
    if op in (0xC4, 0xC5, 0x8D) and mod == 3: return False
    if op == 0x8C and reg > 3: return False
    if op == 0x8E and (reg > 3 or reg == 1): return False
    if op in (0x8F, 0xC6, 0xC7) and reg: return False
    if op in range(0xD0, 0xD4) and reg == 6: return False
    if op in (0xF6, 0xF7) and reg == 1: return False
    if op == 0xFE and reg > 1: return False
    if op == 0xFF and (reg == 7 or mod == 3 and (reg in (3, 5) or modrm == 0xF4)): return False
    return True


def defined_flags(op, modrm, regs):
    reg = modrm >> 3 & 7
    if op < 0x40 and op & 7 < 6 and op >> 3 in (1, 4, 6): return ALL & ~AF
    if op in (0x80, 0x81, 0x82, 0x83) and reg in (1, 4, 6): return ALL & ~AF
    if op in (0x84, 0x85, 0xA8, 0xA9): return ALL & ~AF
    if op in (0x27, 0x2F): return ALL & ~OF
    if op in (0x37, 0x3F): return ALL & ~(OF | SF | ZF | PF)
    if op in (0xD4, 0xD5): return ALL & ~(OF | AF | CF)
    if op in range(0xD0, 0xD4):
        count = 1 if op < 0xD2 else regs[1] & 0xFF
        mask = ALL if count < 2 else ALL & ~OF
        if reg >= 4 and count: mask &= ~AF
        if reg in (4, 5) and count > (16 if op & 1 else 8): mask &= ~CF
        return mask
    if op in (0xF6, 0xF7):
        if reg == 0: return ALL & ~AF
        if reg in (4, 5): return ALL & ~(SF | ZF | AF | PF)
        if reg in (6, 7): return ALL & ~(CF | OF | SF | ZF | AF | PF)
    return ALL


def main():
    rnd = random.Random(8086)
    uc = Uc(UC_ARCH_X86, UC_MODE_16)
    uc.mem_map(0, SIZE)
    uc.mem_write(0, PATTERN)
    accesses, writes, faults = [], set(), []

    def on_memory(_, kind, address, size, value, __):
        accesses.append((address, size))

    def on_write(_, kind, address, size, value, __):
        writes.update(range(address, address + size))

    uc.hook_add(UC_HOOK_MEM_READ | UC_HOOK_MEM_WRITE, on_memory)
    uc.hook_add(UC_HOOK_MEM_WRITE, on_write)
    uc.hook_add(UC_HOOK_INTR, lambda u, n, _: (faults.append(n), u.emu_stop()))

    def attempt(op, modrm, repeat):
        regs = [rnd.choice([rnd.getrandbits(16), rnd.getrandbits(16), rnd.getrandbits(8),
                            0, 1, 0x7F, 0x80, 0xFF, 0x7FFF, 0x8000, 0xFFFF]) for _ in range(8)]
        regs += [rnd.randrange(0x1000, 0xE000) for _ in range(4)]
        regs += [rnd.randrange(0x100, 0xFE00), rnd.getrandbits(16) & (CF | PF | AF | ZF | SF | DF | OF) | 2]
        al = regs[0] & 0xFF
        if op == 0x37 and al > 0xF9 or op == 0x3F and al < 6: return None
        if op in (0xD2, 0xD3): regs[1] = regs[1] & 0xFF00 | rnd.randrange(0, 32)
        if repeat: regs[1] = rnd.randrange(0, 12)
        if op == 0xF7 and modrm >> 4 & 3 == 3 and rnd.random() < .8: regs[2] = rnd.choice([0, 0, 1, 0xFFFF])
        code = bytes(([rnd.choice([0x26, 0x2E, 0x36, 0x3E])] if rnd.random() < .2 else [])
                     + ([repeat] if repeat else []) + [op]
                     + ([modrm] if op in MODRM else []))
        tail = bytes(rnd.getrandbits(8) for _ in range(5))
        start = (regs[9] << 4) + regs[12]
        if start + 16 > SIZE: return None
        uc.mem_write(start, code + tail)
        accesses.clear(); writes.clear(); faults.clear()
        for r, v in zip(REGS, regs): uc.reg_write(r, v)
        result = None
        try:
            if repeat:
                uc.emu_start(start, start + len(code))
            else:
                uc.emu_start(start, SIZE + 1, count=1)
            after = [uc.reg_read(r) & 0xFFFF for r in REGS]
            if op in (0xF6, 0xF7) and after[12] == regs[12]:
                faults.append(0)  # divide error: Unicorn stops without always calling the hook
            if op in (0xCA, 0xCB) and not faults:
                # Unicorn reports a stale IP after far returns, so take it from the stack instead.
                assert after[12] == regs[12]
                top = (regs[10] << 4) + regs[4]
                after[12] = PATTERN[top] | PATTERN[(top + 1) % SIZE] << 8
            bases = {s << 4 for s in regs[8:12]}
            wraps = any(-4 < a - b - 0x10000 < 4 for a, _ in accesses for b in bases)
            touches_code = any(a < start + 16 and a + n > start for a, n in accesses)
            minus_128 = op == 0xF6 and modrm >> 3 & 7 == 7 and after[0] & 0xFF == 0x80 \
                or op == 0xF7 and modrm >> 3 & 7 == 7 and after[0] == 0x8000
            if not faults and not wraps and not touches_code and not minus_128:
                dump = ",".join("%x=%02x" % (a, uc.mem_read(a, 1)[0]) for a in sorted(writes))
                result = "|".join([(code + tail).hex(), " ".join("%x" % v for v in regs),
                                   " ".join("%x" % v for v in after),
                                   "%x" % defined_flags(op, modrm, regs), dump])
        except UcError:
            pass
        for a in writes:
            if a < SIZE: uc.mem_write(a, PATTERN[a:a + 1])
        uc.mem_write(start, PATTERN[start:start + 16])
        return result

    lines = []
    forms = [(op, 0) for op in range(256) if op not in SKIP] + [(op, r) for op in STRINGS for r in (0xF2, 0xF3)]
    for op, repeat in forms:
        groups = op in (0x80, 0x81, 0x82, 0x83, 0xD0, 0xD1, 0xD2, 0xD3, 0xF6, 0xF7, 0xFE, 0xFF)
        wanted, tries = (400 if groups else 60), 0
        found = 0
        while found < wanted and tries < wanted * 20:
            tries += 1
            modrm = rnd.getrandbits(8)
            if op in MODRM and not valid(op, modrm): continue
            line = attempt(op, modrm, repeat)
            if line:
                lines.append(line)
                found += 1
        if found < wanted: print("opcode %02x rep %02x: only %d vectors" % (op, repeat, found))
    with open(sys.argv[1], "wb") as raw, gzip.GzipFile("", "wb", 9, raw, mtime=0) as out:
        out.write(("\n".join(lines) + "\n").encode())
    print(len(lines), "vectors")


main()
