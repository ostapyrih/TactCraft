package tactcraft.mod.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieSettings;

/** Keeps how the front panel is set. */
abstract class PanelRadioBlockEntity extends RadioDeviceBlockEntity implements TunableRadio {
    private Band band = Band.VHF;
    private WalkieSettings settings = WalkieSettings.usual(Band.VHF);

    PanelRadioBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, MainsPower.Inlet inlet, Vec3 socket) {
        super(type, pos, state, inlet, null, socket);
    }

    @Override
    public Band band() { return band; }

    @Override
    public WalkieSettings settings() { return settings; }

    @Override
    public void tune(Band band, WalkieSettings settings) {
        boolean other = band != this.band;
        this.band = band;
        this.settings = settings.within(band);
        if (other) {
            close();
        }
        changed();
        tuned();
    }

    /** The settings are new; the band is the same, or the radio is closed. */
    abstract void tuned();

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        tag.putString("band", band.name());
        WalkieSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).ifSuccess(t -> tag.put("settings", t));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (Band b : Band.values()) {
            if (b.name().equals(tag.getString("band"))) {
                band = b;
            }
        }
        settings = WalkieSettings.CODEC.parse(NbtOps.INSTANCE, tag.get("settings")).result().orElse(WalkieSettings.usual(band)).within(band);
    }
}
