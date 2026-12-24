package tactcraft.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.Registry;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.network.StationTunePayload;
import tactcraft.mod.network.TunePayload;
import tactcraft.mod.radio.TunableRadio;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;

/** What the panel of a radio needs to know about it. */
interface RadioControls {
    /** Whether the radio is still there. */
    boolean exists();

    Band band();

    WalkieSettings settings();

    void set(Band band, WalkieSettings settings);

    RadioPayload state();

    /** Charge of its battery in percent, or -1 for one on the mains. */
    int battery();

    default boolean canChangeBand() { return battery() < 0; }

    default boolean isJammer() { return false; }

    record InHand(boolean offHand) implements RadioControls {
        private ItemStack stack() {
            return Minecraft.getInstance().player.getItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        }

        private WalkieItem item() { return (WalkieItem) stack().getItem(); }

        @Override
        public boolean exists() { return stack().getItem() instanceof WalkieItem; }

        @Override
        public Band band() { return item().band(); }

        @Override
        public WalkieSettings settings() { return item().settings(stack()); }

        @Override
        public void set(Band band, WalkieSettings settings) {
            stack().set(Registry.WALKIE.get(), settings);  // shown at once; the server does the same
            PacketDistributor.sendToServer(new TunePayload(offHand, settings));
        }

        @Override
        public RadioPayload state() { return RadioPayload.latest(band()); }

        @Override
        public int battery() { return WalkieItem.percent(stack()); }
    }

    record OnBlock(BlockPos pos) implements RadioControls {
        private TunableRadio radio() {
            BlockEntity entity = Minecraft.getInstance().level.getBlockEntity(pos);
            return entity instanceof TunableRadio radio ? radio : null;
        }

        @Override
        public boolean exists() { return radio() != null && Minecraft.getInstance().player.canInteractWithBlock(pos, 1); }

        @Override
        public Band band() { return radio().band(); }

        @Override
        public WalkieSettings settings() { return radio().settings(); }

        @Override
        public void set(Band band, WalkieSettings settings) { PacketDistributor.sendToServer(new StationTunePayload(pos, band, settings)); }

        @Override
        public RadioPayload state() {
            RadioPayload state = StationPayload.latest(pos);
            return state == null ? RadioPayload.off(band()) : state;
        }

        @Override
        public int battery() { return -1; }

        @Override
        public boolean isJammer() { return radio().isJammer(); }
    }
}
