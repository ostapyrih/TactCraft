package tactcraft.console;

/** The chips of a cartridge: which parts of its memory the console sees. This one is without any (NROM). */
class Mapper {
    /** Nametables: which of the two pages of the console each of the four places shows. */
    private static final int[] HORIZONTAL = {0, 0, 1, 1}, VERTICAL = {0, 1, 0, 1}, FIRST = {0, 0, 0, 0}, SECOND = {1, 1, 1, 1}, FOUR = {0, 1, 2, 3};

    final byte[] program, pictures;
    final boolean picturesAreRam;
    /** RAM at 6000h. */
    final byte[] ram = new byte[0x2000];
    /** Offsets of the four 8 KB windows from 8000h on, and of the eight 1 KB windows for pictures. */
    final int[] programAt = new int[4], picturesAt = new int[8];
    int[] tables;
    private final boolean fourScreens;
    boolean interrupt;

    static boolean isKnown(int number) { return number >= 0 && number <= 4 || number == 7; }

    static Mapper of(Rom rom) {
        return switch (rom.mapper()) {
            case 0 -> new Mapper(rom);
            case 1 -> new Mmc1(rom);
            case 2 -> new Mapper(rom) {
                @Override
                void write(int address, int value, long cycle) { program16(0, value); }
            };
            case 3 -> new Mapper(rom) {
                @Override
                void write(int address, int value, long cycle) { pictures8(value); }
            };
            case 4 -> new Mmc3(rom);
            case 7 -> new Mapper(rom) {
                { program32(0); mirror(2); }

                @Override
                void write(int address, int value, long cycle) {
                    program32(value & 7);
                    mirror(value >> 4 & 1 | 2);
                }
            };
            default -> throw new IllegalArgumentException("mapper");
        };
    }

    Mapper(Rom rom) {
        program = rom.program();
        picturesAreRam = rom.pictures().length == 0;
        pictures = picturesAreRam ? new byte[0x2000] : rom.pictures();
        fourScreens = rom.fourScreens();
        mirror(rom.vertical() ? 1 : 0);
        program16(0, 0);
        program16(1, -1);
        pictures8(0);
    }

    /** @param kind 0 horizontal, 1 vertical, 2 only the first page, 3 only the second */
    final void mirror(int kind) {
        tables = fourScreens ? FOUR : switch (kind) { case 0 -> HORIZONTAL; case 1 -> VERTICAL; case 2 -> FIRST; default -> SECOND; };
    }

    final void program8(int window, int bank) { programAt[window] = Math.floorMod(bank * 0x2000, program.length); }

    final void program16(int window, int bank) {
        program8(window * 2, bank * 2);
        program8(window * 2 + 1, bank * 2 + 1);
    }

    final void program32(int bank) {
        program16(0, bank * 2);
        program16(1, bank * 2 + 1);
    }

    final void pictures1(int window, int bank) { picturesAt[window] = Math.floorMod(bank * 0x400, pictures.length); }

    final void pictures4(int window, int bank) {
        for (int i = 0; i < 4; i++) {
            pictures1(window * 4 + i, bank * 4 + i);
        }
    }

    final void pictures8(int bank) {
        pictures4(0, bank * 2);
        pictures4(1, bank * 2 + 1);
    }

    /** To 8000h and above. */
    void write(int address, int value, long cycle) { }

    /** Once in each line of the picture, while there is one. */
    void line() { }

    void state(State s) {
        s.of(ram);
        if (picturesAreRam) {
            s.of(pictures);
        }
        s.of(programAt);
        s.of(picturesAt);
        int kind = s.of(tables == HORIZONTAL ? 0 : tables == VERTICAL ? 1 : tables == FIRST ? 2 : 3);
        mirror(kind);
        interrupt = s.of(interrupt);
    }

    /** Whether a state from elsewhere can be used without leaving any array. */
    final boolean isSane() {
        for (int at : programAt) {
            if (at < 0 || at > program.length - 0x2000 || (at & 0x1FFF) != 0) {
                return false;
            }
        }
        for (int at : picturesAt) {
            if (at < 0 || at > pictures.length - 0x400 || (at & 0x3FF) != 0) {
                return false;
            }
        }
        return true;
    }

    private static final class Mmc1 extends Mapper {
        private int shift = 0x10, control = 0x0C, low, high, bank;
        private long last = -2;

        Mmc1(Rom rom) { super(rom); }

        @Override
        void write(int address, int value, long cycle) {
            boolean twice = cycle - last < 2;  // instructions that write the old value first
            last = cycle;
            if ((value & 0x80) != 0) {
                shift = 0x10;
                control |= 0x0C;
                map();
            } else if (!twice) {
                boolean full = (shift & 1) != 0;
                shift = shift >> 1 | (value & 1) << 4;
                if (full) {
                    switch (address >> 13 & 3) {
                        case 0 -> control = shift;
                        case 1 -> low = shift;
                        case 2 -> high = shift;
                        default -> bank = shift;
                    }
                    shift = 0x10;
                    map();
                }
            }
        }

        private void map() {
            mirror(switch (control & 3) { case 0 -> 2; case 1 -> 3; case 2 -> 1; default -> 0; });
            int half = program.length > 0x40000 ? low & 0x10 : 0, all = half | bank & 0x0F;
            switch (control >> 2 & 3) {
                case 2 -> { program16(0, half); program16(1, all); }
                case 3 -> { program16(0, all); program16(1, half | 0x0F); }
                default -> program32(all >> 1);
            }
            if ((control & 0x10) != 0) {
                pictures4(0, low);
                pictures4(1, high);
            } else {
                pictures8(low >> 1);
            }
        }

        @Override
        void state(State s) {
            super.state(s);
            shift = s.of(shift);
            control = s.of(control);
            low = s.of(low);
            high = s.of(high);
            bank = s.of(bank);
            last = s.of(last);
        }
    }

    private static final class Mmc3 extends Mapper {
        private final int[] banks = {0, 2, 4, 5, 6, 7, 0, 1};
        private int select, reload, counter;
        private boolean start, enabled;

        Mmc3(Rom rom) {
            super(rom);
            map();
        }

        @Override
        void write(int address, int value, long cycle) {
            switch (address & 0xE001) {
                case 0x8000 -> { select = value; map(); }
                case 0x8001 -> { banks[select & 7] = value; map(); }
                case 0xA000 -> mirror(~value & 1);
                case 0xC000 -> reload = value;
                case 0xC001 -> start = true;
                case 0xE000 -> { enabled = false; interrupt = false; }
                case 0xE001 -> enabled = true;
                default -> { }
            }
        }

        private void map() {
            boolean swapped = (select & 0x40) != 0;
            program8(swapped ? 2 : 0, banks[6] & 0x3F);
            program8(1, banks[7] & 0x3F);
            program8(swapped ? 0 : 2, -2);
            program8(3, -1);
            int turn = (select & 0x80) != 0 ? 4 : 0;
            for (int i = 0; i < 2; i++) {
                pictures1(i * 2 ^ turn, banks[i] & 0xFE);
                pictures1(i * 2 + 1 ^ turn, banks[i] | 1);
            }
            for (int i = 0; i < 4; i++) {
                pictures1(4 + i ^ turn, banks[2 + i]);
            }
        }

        @Override
        void line() {
            if (counter == 0 || start) {
                counter = reload;
                start = false;
            } else {
                counter--;
            }
            if (counter == 0 && enabled) {
                interrupt = true;
            }
        }

        @Override
        void state(State s) {
            super.state(s);
            s.of(banks);
            select = s.of(select);
            reload = s.of(reload);
            counter = s.of(counter);
            start = s.of(start);
            enabled = s.of(enabled);
        }
    }
}
