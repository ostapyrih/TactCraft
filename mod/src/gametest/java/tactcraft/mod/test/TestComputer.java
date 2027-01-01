package tactcraft.mod.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.ScreenFrame;
import tactcraft.mod.Registry;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;

/** Builds computers for the tests and reads their screens. */
final class TestComputer {
    private TestComputer() { }

    /** An assembled XT with a monitor on top, a keyboard in front and an outlet behind, all facing the given way. */
    static PcCaseBlockEntity build(Level level, BlockPos pos, Direction facing, boolean colour) {
        place(level, pos, Registry.PC_CASE_XT, facing);
        DeferredBlock<MonitorBlock> monitor = colour ? Registry.MONITOR_COLOR : Registry.MONITOR_MONO;
        level.setBlockAndUpdate(pos.above(), monitor.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing).setValue(MonitorBlock.ON_CASE, true));
        place(level, pos.relative(facing), Registry.KEYBOARD_XT, facing);

        PcCaseBlockEntity computer = (PcCaseBlockEntity) level.getBlockEntity(pos);
        put(computer, 0, Registry.MOTHERBOARD_XT);
        put(computer, 1, Registry.CPU_8086);
        put(computer, 2, Registry.BIOS_CHIP);
        put(computer, 3, Registry.RAM_256K);
        put(computer, 4, Registry.RAM_256K);
        put(computer, 5, Registry.RAM_64K);
        put(computer, 6, Registry.RAM_64K);
        put(computer, 7, colour ? Registry.CARD_CGA : Registry.CARD_MDA);
        put(computer, 8, Registry.CARD_FLOPPY_XT);
        put(computer, 9, Registry.CARD_MFM_XT);
        put(computer, CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_360K);
        put(computer, 14, Registry.HARD_DRIVE_20MB);
        put(computer, 15, Registry.PSU_XT_130W);
        TestPower.connect(level, pos, facing);
        return computer;
    }

    /** A 286 with EGA and 4 MB, or a 386 or a server with VGA and 16 MB, with everything they can have. */
    static PcCaseBlockEntity build(Level level, BlockPos pos, Direction facing, CaseType type) {
        if (type == CaseType.XT) {
            return build(level, pos, facing, true);
        }
        boolean tower = type.isTower(), server = type == CaseType.SERVER;
        place(level, pos, server ? Registry.SERVER_TOWER : tower ? Registry.PC_CASE_TOWER : Registry.PC_CASE_AT, facing);
        level.setBlockAndUpdate(pos.above(), (tower ? Registry.MONITOR_VGA : Registry.MONITOR_EGA).get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing).setValue(MonitorBlock.ON_CASE, !tower));
        place(level, pos.relative(facing), tower ? Registry.KEYBOARD_PS2 : Registry.KEYBOARD_AT, facing);
        PcCaseBlockEntity computer = (PcCaseBlockEntity) level.getBlockEntity(pos);
        put(computer, CaseInventory.BOARD, tower ? Registry.MOTHERBOARD_386 : Registry.MOTHERBOARD_286);
        put(computer, CaseInventory.CPU, tower ? Registry.CPU_386 : Registry.CPU_286);
        put(computer, CaseInventory.BIOS, Registry.BIOS_CHIP);
        for (int i = 3; i < 7; i++) {
            put(computer, i, tower ? Registry.RAM_SIMM_4MB : Registry.RAM_SIPP_1MB);
        }
        put(computer, 7, tower ? Registry.CARD_VGA : Registry.CARD_EGA);
        put(computer, 8, server ? Registry.CARD_SCSI : tower ? Registry.CARD_IDE : Registry.CARD_DISK_AT);
        put(computer, 9, Registry.CARD_SERIAL_AT);
        put(computer, 21, Registry.CARD_PARALLEL);
        put(computer, CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1200K);
        put(computer, CaseInventory.FIRST_DRIVE + 1, tower ? Registry.FLOPPY_DRIVE_1440K : Registry.FLOPPY_DRIVE_720K);
        put(computer, CaseInventory.HARD_DISK, server ? Registry.HARD_DRIVE_300MB : tower ? Registry.HARD_DRIVE_100MB : Registry.HARD_DRIVE_40MB);
        put(computer, CaseInventory.SUPPLY, server ? Registry.PSU_SERVER : tower ? Registry.PSU_AT_250W : Registry.PSU_AT_200W);
        TestPower.connect(level, pos, facing);
        return computer;
    }

    private static void place(Level level, BlockPos pos, DeferredBlock<? extends Block> block, Direction facing) {
        level.setBlockAndUpdate(pos, block.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
    }

    static void put(PcCaseBlockEntity computer, int slot, DeferredItem<? extends Item> item) {
        if (!computer.parts().isItemValid(slot, item.toStack())) {
            throw new IllegalStateException(item.getId() + " does not fit slot " + slot);
        }
        computer.parts().setStackInSlot(slot, item.toStack());
    }

    static boolean isGraphics(ComputerHost computer) {
        ScreenFrame frame = computer.frame();
        return frame != null && frame.isGraphics() && frame.isValid() && !frame.isBlank();
    }

    static String text(ComputerHost computer) {
        ScreenFrame frame = computer.frame();
        if (frame == null || frame.isBlank() || frame.isGraphics()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int i = frame.text(), end = i + frame.columns() * frame.rows() * 2; i < end; i += 2) {
            text.append((char) (frame.data()[i] & 0xFF));
        }
        return text.toString();
    }
}
