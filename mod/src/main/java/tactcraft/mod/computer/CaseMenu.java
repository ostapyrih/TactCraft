package tactcraft.mod.computer;

import java.util.function.Consumer;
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
import tactcraft.mod.block.PcCaseBlockEntity;

/** The open case. Parts can be changed only while the computer is off; floppies at any time. */
public final class CaseMenu extends AbstractContainerMenu {
    public static final int POWER_BUTTON = 0;
    public static final int HEIGHT = 214;
    /** Position of each slot of {@link CaseInventory} in the window. */
    private static final int[][] POSITIONS = {
            {8, 28}, {30, 28}, {52, 28},
            {80, 28}, {98, 28}, {116, 28}, {134, 28},
            {8, 60}, {26, 60}, {44, 60}, {62, 60}, {80, 60},
            {106, 60}, {124, 60}, {152, 60}, {152, 28},
            {106, 80}, {124, 80},
            {152, 80}, {80, 80}};

    private final DataSlot on = DataSlot.standalone();
    private final DataSlot celsius = DataSlot.standalone();
    private final DataSlot watts = DataSlot.standalone();
    private final DataSlot battery = DataSlot.standalone();
    /** Null on the client. */
    private final PcCaseBlockEntity computer;
    private final Consumer<Player> togglePower;
    private final ContainerLevelAccess access;

    /** Client side. */
    public CaseMenu(int window, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(window, inventory, new CaseInventory(), null, player -> { }, ContainerLevelAccess.NULL);
    }

    public CaseMenu(int window, Inventory inventory, CaseInventory parts, PcCaseBlockEntity computer,
                    Consumer<Player> togglePower, ContainerLevelAccess access) {
        super(Registry.CASE_MENU.get(), window);
        this.computer = computer;
        this.togglePower = togglePower;
        this.access = access;
        for (int i = 0; i < CaseInventory.SIZE; i++) {
            addSlot(new PartSlot(parts, i));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, 8 + column * 18, 132 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 190));
        }
        addDataSlot(on);
        addDataSlot(celsius);
        addDataSlot(watts);
        addDataSlot(battery);
    }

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
        if (button != POWER_BUTTON) {
            return false;
        }
        togglePower.accept(player);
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
        boolean moved = index < CaseInventory.SIZE
                ? moveItemStackTo(stack, CaseInventory.SIZE, slots.size(), true)
                : moveItemStackTo(stack, 0, CaseInventory.SIZE, false);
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
        return stillValid(access, player, Registry.PC_CASE_XT.get());
    }

    /** A connector inside the case. */
    public final class PartSlot extends SlotItemHandler {
        private final CaseInventory parts;

        PartSlot(CaseInventory parts, int index) {
            super(parts, index, POSITIONS[index][0], POSITIONS[index][1]);
            this.parts = parts;
        }

        private boolean isLocked() {
            boolean running = computer == null ? isOn() : computer.isOn();
            return running && !CaseInventory.isFloppy(getSlotIndex());
        }

        public String translationKey() {
            return CaseInventory.isFloppy(getSlotIndex()) ? "connector.tactcraft.floppy"
                    : CaseInventory.connector(getSlotIndex()).translationKey();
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
