package tactcraft.mod.telephone;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import tactcraft.mod.mobile.SwitchBlockEntity;

/** Where a trunk cable ends: an exchange, a rack or a tower of a mobile network. */
public interface TrunkEnd extends WirePoint {
    default boolean isTrunk(int port) { return true; }

    /**
     * Tells what is at the other end.
     *
     * @param pos the other end, or null when the way is cut
     * @param dishes the radio links on the way
     */
    void setPeer(int port, BlockPos pos, List<BlockPos> dishes);

    /** Whether a trunk between these two makes sense. In a mobile network everything goes to the switching centre. */
    default boolean talksTo(TrunkEnd other) {
        return this instanceof SwitchBlockEntity != other instanceof SwitchBlockEntity
                || this instanceof ExchangeBlockEntity && other instanceof ExchangeBlockEntity;
    }

    default Component connectedTo(TrunkEnd other) {
        return Component.translatable(this instanceof ExchangeBlockEntity && other instanceof ExchangeBlockEntity
                ? "message.tactcraft.trunk_connected" : "message.tactcraft.mobile_connected");
    }
}
