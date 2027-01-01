package tactcraft.mod.software;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import tactcraft.mod.Registry;

/**
 * Something that programmers sell: a floppy, a cartridge, a manual. To sell something new, add it to the list.
 * Programmers who already have the level will offer it too.
 *
 * Software for every computer comes on 5.25" floppies of 360 KB and on 3.5" ones of 720 KB, which newer drives read, too.
 * That for one kind of computer comes on what this computer has.
 *
 * @param firm whose programmers sell it, or null for all
 * @param level of the programmer, 1 to 5
 */
public record Product(Supplier<? extends Item> item, Firm firm, int level, int emeralds) {
    public static final List<Product> ALL = List.of(
            new Product(Registry.FLOPPY_FREEDOS, null, 1, 5),
            new Product(Registry.FLOPPY_FREEDOS_720K, null, 1, 5),
            new Product(Registry.MEMORY_CARD_FREEDOS, null, 1, 5),
            new Product(Registry.FLOPPY_OFFICE, Firm.MIDSOFT, 2, 7),
            new Product(Registry.FLOPPY_OFFICE_720K, Firm.MIDSOFT, 2, 7),
            new Product(Registry.FLOPPY_VIKNA2, Firm.MIDSOFT, 3, 11),
            new Product(Registry.MEMORY_CARD_POCKET, Firm.MIDSOFT, 2, 8),
            new Product(Registry.FLOPPY_VIKNA3, Firm.MIDSOFT, 4, 16),
            new Product(Registry.FLOPPY_FUN, Firm.MIDSOFT, 3, 8),
            new Product(Registry.FLOPPY_FUN_720K, Firm.MIDSOFT, 3, 8),
            new Product(Registry.FLOPPY_WORKGROUPS, Firm.MIDSOFT, 4, 13),
            new Product(Registry.FLOPPY_WORKGROUPS_720K, Firm.MIDSOFT, 4, 13),
            new Product(Registry.FLOPPY_OTAMAN, Firm.OTAMAN, 2, 8),
            new Product(Registry.FLOPPY_DEV, Firm.BORSHLAND, 2, 9),
            new Product(Registry.FLOPPY_DEV_720K, Firm.BORSHLAND, 2, 9),
            new Product(Registry.FLOPPY_PBX, Firm.DZVIN, 2, 12),
            new Product(Registry.FLOPPY_PBX_720K, Firm.DZVIN, 2, 12),
            new Product(Registry.FLOPPY_COMM, Firm.HAYLOFT, 2, 7),
            new Product(Registry.FLOPPY_COMM_720K, Firm.HAYLOFT, 2, 7),
            new Product(Registry.FLOPPY_DRIVES, Firm.HAYLOFT, 2, 6),
            new Product(Registry.FLOPPY_DRIVES_720K, Firm.HAYLOFT, 2, 6),
            new Product(Registry.FLOPPY_NET, Firm.HAYLOFT, 3, 10),
            new Product(Registry.FLOPPY_NET_720K, Firm.HAYLOFT, 3, 10),
            new Product(Registry.FLOPPY_BBS, Firm.HAYLOFT, 3, 14),
            new Product(Registry.FLOPPY_BBS_720K, Firm.HAYLOFT, 3, 14),
            new Product(Registry.FLOPPY_SOUND, Firm.BLINCHYK, 2, 6),
            new Product(Registry.FLOPPY_SOUND_720K, Firm.BLINCHYK, 2, 6),
            new Product(Registry.CARTRIDGE_SNAKE, Firm.PIXELON, 2, 6),
            new Product(Registry.CARTRIDGE_TENNIS, Firm.PIXELON, 2, 6),
            new Product(Registry.CARTRIDGE_BRICKS, Firm.PIXELON, 2, 8),
            new Product(Registry.POCKET_CARTRIDGE_SNAKE, Firm.PIXELON, 2, 5),
            new Product(Registry.POCKET_CARTRIDGE_TENNIS, Firm.PIXELON, 2, 5),
            new Product(Registry.POCKET_CARTRIDGE_MINES, Firm.PIXELON, 3, 6),
            new Product(Registry.FLOPPY_GAMEDEV, Firm.PIXELON, 4, 14),
            new Product(Registry.FLOPPY_GAMEDEV_720K, Firm.PIXELON, 4, 14),
            new Product(Registry.FLOPPY_NOVAKDOS, Firm.NOVAK, 2, 6),
            new Product(Registry.FLOPPY_NOVAKDOS_720K, Firm.NOVAK, 2, 6),
            new Product(Registry.FLOPPY_NOVAK, Firm.NOVAK, 3, 24),
            new Product(Registry.FLOPPY_OPERATOR, Firm.SOTA, 2, 18),
            new Product(Registry.FLOPPY_OPERATOR_720K, Firm.SOTA, 2, 18));

    /** Firms that have something of their own to sell. Others would only disappoint. */
    static List<Firm> firms() {
        List<Firm> firms = ALL.stream().map(Product::firm).filter(java.util.Objects::nonNull).distinct().toList();
        return firms.isEmpty() ? List.of(Firm.MIDSOFT) : firms;
    }
}
