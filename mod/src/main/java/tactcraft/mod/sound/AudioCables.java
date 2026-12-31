package tactcraft.mod.sound;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;

/** The cables from a sound card to speakers and televisions. Everything here runs on the server. */
public final class AudioCables {
    public static final int REACH = 4;

    private AudioCables() { }

    public static boolean isCable(ItemStack stack) { return stack.is(Registry.AUDIO_CABLE.get()) || stack.is(Registry.AUDIO_RCA_CABLE.get()); }

    private static DeferredItem<Item> cable(SoundOutput output) { return output instanceof TvBlockEntity ? Registry.AUDIO_RCA_CABLE : Registry.AUDIO_CABLE; }

    /** A click with a cable on a computer. @param port the place at its back that was clicked, or -1 */
    public static void use(Player player, ItemStack cable, AudioSource source, int port) {
        if (Cables.isWrongPort((BlockEntity) source, port, CaseBack.Card.SOUND)) {
            Cables.say(player, "wrong_port");
        } else if (!source.hasAudioSocket()) {
            Cables.say(player, "no_sound_port");
        } else if (source.soundOutput() != null) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, (BlockEntity) source);
        }
    }

    public static void use(Player player, ItemStack cable, SoundOutput output) {
        if (output instanceof TvBlockEntity tv && !tv.model().has(TvInput.RCA)) {
            Cables.say(player, "tv_no_rca");
        } else if (!cable.is(cable(output))) {
            Cables.say(player, output instanceof TvBlockEntity ? "sound_needs_rca" : "sound_needs_jack");
        } else if (output.soundSource() != null || output instanceof TvBlockEntity set && set.hasConsoleSound()) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, (BlockEntity) output);
        }
    }

    /** The first click remembers one end, the second connects both. */
    private static void join(Player player, ItemStack cable, BlockEntity clicked) {
        BlockEntity first = Cables.held(player);
        SoundOutput output = clicked instanceof SoundOutput o ? o : first instanceof SoundOutput o ? o : null;
        AudioSource source = clicked instanceof AudioSource s ? s : first instanceof AudioSource s ? s : null;
        if (output == null || source == null || output.soundSource() != null || !cable.is(cable(output)) || !source.hasAudioSocket() || source.soundOutput() != null) {
            Cables.hold(player, clicked.getBlockPos(), -1);
            Cables.click(player.level(), clicked.getBlockPos(), 1);
            Cables.say(player, clicked == output ? "cable_to_computer" : cable.is(Registry.AUDIO_CABLE) ? "cable_to_speakers" : "cable_to_tv");
        } else if (!output.getBlockPos().closerThan(source.getBlockPos(), REACH + 0.5)) {
            Cables.say(player, "cable_short");
        } else {
            output.connectSound(source.getBlockPos());
            Cables.release(player);
            cable.consume(1, player);
            Cables.click(player.level(), clicked.getBlockPos(), 1.2F);
            Cables.say(player, "connected");
        }
    }

    /** Takes a cable off and gives it back. */
    public static boolean pull(Player player, SoundOutput output) {
        if (output.soundSource() == null) {
            return false;
        }
        output.connectSound(null);
        Cables.click(player.level(), output.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(cable(output).toStack());
        return true;
    }

    /** Tells the computer whose socket this is. Returns false when the cable cannot stay. */
    private static boolean take(Level level, SoundOutput output) {
        return level.getBlockEntity(output.soundSource()) instanceof AudioSource source && source.hasAudioSocket() && source.attachSound(output.getBlockPos());
    }

    /** To be called now and then: when the computer or its card is gone, the cable falls off. */
    public static void check(Level level, SoundOutput output) {
        if (output.soundSource() != null && level.isLoaded(output.soundSource()) && !take(level, output)) {
            output.connectSound(null);
            Cables.drop(level, output.getBlockPos(), cable(output));
        }
    }

    public static void drop(Level level, SoundOutput output) {
        if (output.soundSource() != null) {
            Cables.drop(level, output.getBlockPos(), cable(output));
        }
    }
}
