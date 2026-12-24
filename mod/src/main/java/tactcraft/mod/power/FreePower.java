package tactcraft.mod.power;

import net.minecraft.nbt.CompoundTag;

/** An outlet that never fails. */
final class FreePower implements MainsPower {
    @Override
    public boolean isPresent() { return true; }

    @Override
    public double watts() { return 0; }

    @Override
    public void reset() { }

    @Override
    public void attach() { }

    @Override
    public void detach() { }

    @Override
    public void save(CompoundTag tag) { }

    @Override
    public void load(CompoundTag tag) { }
}
