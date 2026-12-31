package tactcraft.mod.computer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import tactcraft.mod.Registry;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.ServerRackBlock;

/** The open case. Parts can be changed only while the computer is off; floppies at any time. */
public final class CaseMenu extends AbstractContainerMenu {
    public static final int POWER_BUTTON = 0, RESET_BUTTON = 1;
    public static final int WIDTH = 264, HEIGHT = 222;
    public static final int INVENTORY_Y = 140;
    /** Position of each slot of {@link CaseInventory} in the window: the case seen from above, its back at the top. */
    private static final int[][] POSITIONS = {
            {90, 79}, {14, 79}, {52, 79},
            {14, 107}, {33, 107}, {52, 107}, {71, 107},
            {14, 32}, {33, 32}, {52, 32}, {71, 32}, {14, 50},
            {121, 64}, {140, 64}, {159, 64}, {121, 32},
            {121, 96}, {140, 96},
            {159, 32}, {140, 32},
            {33, 50}, {52, 50}, {71, 50}};

    private final DataSlot on = DataSlot.standalone();
    private final DataSlot celsius = DataSlot.standalone();
    private final DataSlot watts = DataSlot.standalone();
    private final DataSlot battery = DataSlot.standalone();
    /** Null on the client. */
    private final PcCaseBlockEntity computer;
    private final ContainerLevelAccess access;
    private final CaseInventory parts;
    /** They come first, then those of the player. */
    private final int partSlots;

    /** Client side. */
    public CaseMenu(int window, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(window, inventory, new CaseInventory(typeAt(inventory.player, data.readBlockPos())), null, ContainerLevelAccess.NULL);
    }

    private static CaseType typeAt(Player player, BlockPos pos) {
        return player.level().getBlockState(pos).getBlock() instanceof PcCaseBlock pcCase ? pcCase.type()
                : player.level().getBlockState(pos).getBlock() instanceof ServerRackBlock ? CaseType.SERVER : CaseType.XT;
    }

    public CaseMenu(int window, Inventory inventory, CaseInventory parts, PcCaseBlockEntity computer,
                    ContainerLevelAccess access) {
        super(Registry.CASE_MENU.get(), window);
        this.computer = computer;
        this.access = access;
        this.parts = parts;
        for (int i = 0; i < CaseInventory.MEMORY_CARD; i++) {
            addSlot(new PartSlot(parts, i, POSITIONS[i][0], POSITIONS[i][1]));
        }
        if (parts.type().hardDisks() > 1) {
            addSlot(new PartSlot(parts, CaseInventory.HARD_DISK_2, 159, 96));
        }
        if (parts.type().hasTapeBay()) {
            addSlot(new PartSlot(parts, CaseInventory.TAPE_DRIVE, 94, 107));
        }
        partSlots = slots.size();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, 11 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 11 + column * 18, INVENTORY_Y + 58));
        }
        addDataSlot(on);
        addDataSlot(celsius);
        addDataSlot(watts);
        addDataSlot(battery);
    }

    /** On the client a copy that the slots keep up to date. */
    public CaseInventory parts() { return parts; }

    public boolean isOn() { return on.get() != 0; }

    public int celsius() { return celsius.get(); }

    public int watts() { return watts.get(); }

    /** Charge of the UPS in percent, or -1 without one. */
    public int batteryPercent() { return battery.get(); }

    @Override
    public void broadcastChanges() {
        on.set(computer.isOn() ? 1 : 0);
        celsius.set((int) Math.round(computer.heat().celsius()));
        watts.set((int) Math.round(computer.watts()));
        battery.set(computer.batteryPercent());
        super.broadcastChanges();
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (computer == null) {
            return false;
        }
        switch (button) {
            case POWER_BUTTON -> computer.togglePower(player);
            case RESET_BUTTON -> computer.reset();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < partSlots
                ? moveItemStackTo(stack, partSlots, slots.size(), true)
                : moveItemStackTo(stack, 0, partSlots, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return access.evaluate((level, pos) -> !computer.isRemoved() && player.canInteractWithBlock(pos, 4), true);
    }

    /** A connector inside the case. */
    public final class PartSlot extends SlotItemHandler {
        private final CaseInventory parts;

        PartSlot(CaseInventory parts, int index, int x, int y) {
            super(parts, index, x, y);
            this.parts = parts;
        }

        /** Whether nothing can be changed here while the computer runs. */
        public boolean isLocked() {
            boolean running = computer == null ? isOn() : computer.isOn();
            return running && !CaseInventory.isFloppy(getSlotIndex());
        }

        public String translationKey() {
            return CaseInventory.isFloppy(getSlotIndex()) ? "connector.tactcraft.floppy"
                    : parts.connector(getSlotIndex()).translationKey();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !isLocked() && super.mayPlace(stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return !isLocked() && parts.canRemove(getSlotIndex()) && super.mayPickup(player);
        }
    }
}
