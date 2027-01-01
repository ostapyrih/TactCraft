package tactcraft.api;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;
import tactcraft.mod.telephone.LineDevice;

/** Names of telephone lines and subscribers that stay the same, as {@link CallEvent} and {@link SmsEvent} use them. */
public final class TactCraftApi {
    /** Within one major version, code that was compiled against it keeps working. */
    public static final String VERSION = "1.1.0";

    private TactCraftApi() { }

    /** The line of a telephone or a telephone modem, or null when there is none or its chunk is not loaded. It ends with the block. */
    public static UUID line(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LineDevice device ? device.link().id() : null;
    }

    /** The subscriber of a SIM card, a pager, or a mobile telephone. Null when a network has not given it one yet. */
    public static UUID subscriber(ItemStack stack) {
        var subscription = stack.get(Registry.SUBSCRIPTION.get());
        return subscription == null ? null : subscription.id();
    }
}
