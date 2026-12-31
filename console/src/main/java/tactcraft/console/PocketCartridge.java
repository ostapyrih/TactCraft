package tactcraft.console;

/** The chips on a small cartridge that switch banks of memory. */
final class PocketCartridge {
    private static final int SECOND = 1 << 22;
    private final byte[] program;
    private final int chip, banks;
    final byte[] ram;
    private final boolean hasClock;
    private int low = 1, high, clocks;
    private boolean open, mode;
    /** Seconds, minutes, hours, days, more days and flags; and the copy that games read. */
    private final int[] clock = new int[5], latched = new int[5];

    PocketCartridge(PocketRom rom) {
        program = rom.program();
        chip = rom.bankChip();
        banks = program.length >> 14;
        ram = new byte[rom.ram()];
        hasClock = rom.clock();
    }

    int read(int address) {
        int bank;
        if (address < 0x4000) {
            bank = chip == 1 && mode ? high << 5 : 0;
        } else {
            bank = switch (chip) {
                case 0 -> 1;
                case 1 -> high << 5 | low;
                case 5 -> high << 8 | low;
                default -> low;
            };
        }
        return program[(bank & banks - 1) << 14 | address & 0x3FFF] & 0xFF;
    }

    void write(int address, int value) {
        switch (chip) {
            case 1 -> {
                switch (address >> 13) {
                    case 0 -> open = (value & 0xF) == 0xA;
                    case 1 -> low = Math.max(1, value & 0x1F);
                    case 2 -> high = value & 3;
                    default -> mode = (value & 1) != 0;
                }
            }
            case 2 -> {
                if (address < 0x4000) {
                    if ((address & 0x100) == 0) {
                        open = (value & 0xF) == 0xA;
                    } else {
                        low = Math.max(1, value & 0xF);
                    }
                }
            }
            case 3 -> {
                switch (address >> 13) {
                    case 0 -> open = (value & 0xF) == 0xA;
                    case 1 -> low = Math.max(1, value & 0x7F);
                    case 2 -> high = value & 0xF;
                    default -> {
                        if (value == 1 && !mode) {
                            System.arraycopy(clock, 0, latched, 0, clock.length);
                        }
                        mode = value == 1;
                    }
                }
            }
            case 5 -> {
                switch (address >> 12) {
                    case 0, 1 -> open = value == 0xA;
                    case 2 -> low = value;
                    case 3 -> high = value & 1;
                    case 4, 5 -> ramBank = value & 0xF;
                    default -> { }
                }
            }
            default -> { }
        }
    }

    private int ramBank;

    private int ramAt(int address) {
        int bank = switch (chip) {
            case 1 -> mode ? high : 0;
            case 3 -> high & 3;
            case 5 -> ramBank;
            default -> 0;
        };
        return (bank << 13 | address & 0x1FFF) & ram.length - 1;
    }

    int readRam(int address) {
        if (chip == 3 && open && high >= 8) {
            return hasClock && high < 13 ? latched[high - 8] : 0xFF;
        }
        if (ram.length == 0 || !open && chip != 0) {
            return 0xFF;
        }
        int value = ram[ramAt(address)] & 0xFF;
        return chip == 2 ? value | 0xF0 : value;
    }

    void writeRam(int address, int value) {
        if (chip == 3 && open && high >= 8) {
            if (hasClock && high < 13) {
                clock[high - 8] = value & (high < 10 ? 0x3F : high == 10 ? 0x1F : high == 11 ? 0xFF : 0xC1);
                clocks = high == 8 ? 0 : clocks;
            }
        } else if (ram.length > 0 && (open || chip == 0)) {
            ram[ramAt(address)] = (byte) (chip == 2 ? value & 0xF : value);
        }
    }

    /** The clock of some cartridges. It goes only while the console is on, so that all who compute a game agree. */
    void pass(int count) {
        if (hasClock && (clock[4] & 0x40) == 0 && (clocks += count) >= SECOND) {
            clocks -= SECOND;
            int[] ends = {60, 60, 24, 256};
            for (int i = 0; i < 4; i++) {
                clock[i]++;
                if (clock[i] != ends[i]) {
                    return;
                }
                clock[i] = 0;
            }
            clock[4] = (clock[4] & 1) != 0 ? clock[4] & 0xC0 | 0x80 : clock[4] | 1;
        }
    }

    void state(State s) {
        s.of(ram);
        low = s.of(low);
        high = s.of(high);
        clocks = s.of(clocks);
        ramBank = s.of(ramBank);
        open = s.of(open);
        mode = s.of(mode);
        s.of(clock);
        s.of(latched);
    }

    boolean isSane() {
        for (int i = 0; i < clock.length; i++) {
            if ((clock[i] | latched[i]) >>> 8 != 0) {
                return false;
            }
        }
        return low >= 0 && low <= 0xFF && high >= 0 && high <= 0xF && (chip != 1 || high < 4) && clocks >= 0 && clocks < 2 * SECOND && ramBank >= 0 && ramBank < 16;
    }
}
