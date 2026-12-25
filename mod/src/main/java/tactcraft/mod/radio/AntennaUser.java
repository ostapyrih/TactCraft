package tactcraft.mod.radio;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import tactcraft.mod.block.AntennaBlock;

/** Something with sockets for antenna cables. */
public interface AntennaUser {
    /** All that are loaded on the server, to know which antennas are in use. */
    Set<AntennaUser> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());

    Level getLevel();

    boolean usesAntenna(BlockPos antenna);

    /** Whether an antenna of this kind makes sense here. */
    boolean takes(AntennaBlock.Kind kind);

    /** @param pos an antenna that is free, or null */
    void connectAntenna(int socket, BlockPos pos);

    /** What to tell somebody who has just connected an antenna. */
    String connectedMessage(int socket);

    static boolean isTaken(Level level, BlockPos antenna) {
        return LOADED.stream().anyMatch(user -> user.getLevel() == level && user.usesAntenna(antenna));
    }
}
