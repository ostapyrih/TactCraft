package tactcraft.mod.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The way from a device of 48 V, as telephone companies have them, to a {@link BatteryCabinetBlockEntity} next to it. */
public final class Backup {
    private static final int LOOK_INTERVAL = 20;
    private static final double CHARGING_WATTS = 60;

    private final BlockEntity owner;
    private final double watts;
    private BlockPos place;
    private boolean powered, onBattery;

    public Backup(BlockEntity owner) { this(owner, CHARGING_WATTS); }

    /** @param watts what the supply of the device can spare for the batteries */
    public Backup(BlockEntity owner, double watts) {
        this.owner = owner;
        this.watts = watts;
    }

    private BatteryCabinetBlockEntity cabinet() {
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) {
            return null;
        }
        if (place == null ? level.getGameTime() % LOOK_INTERVAL == 0 : !(level.getBlockEntity(place) instanceof BatteryCabinetBlockEntity)) {
            place = null;
            for (Direction side : Direction.values()) {
                BlockPos next = owner.getBlockPos().relative(side);
                if (level.isLoaded(next) && level.getBlockEntity(next) instanceof BatteryCabinetBlockEntity) {
                    place = next;
                }
            }
        }
        return place != null && level.getBlockEntity(place) instanceof BatteryCabinetBlockEntity found ? found : null;
    }

    /**
     * Call it every tick.
     *
     * @param needed what the device takes, W
     * @return whether it has power from anywhere
     */
    public boolean tick(boolean mains, double needed) {
        BatteryCabinetBlockEntity cabinet = cabinet();
        if (mains && cabinet != null) {
            cabinet.charge(owner.getBlockPos(), watts);
        }
        onBattery = !mains && cabinet != null && cabinet.supply(needed);
        powered = mains || onBattery;
        return powered;
    }

    /** As of the last tick. */
    public boolean isPowered() { return powered; }

    public boolean isOnBattery() { return onBattery; }

    /** What the device takes from the mains for the batteries, W. */
    public double chargingWatts() {
        BatteryCabinetBlockEntity cabinet = powered && !onBattery ? cabinet() : null;
        return cabinet == null ? 0 : cabinet.chargingWatts(owner.getBlockPos(), watts);
    }

    public int percent() {
        BatteryCabinetBlockEntity cabinet = cabinet();
        return cabinet == null ? 0 : cabinet.percent();
    }
}
