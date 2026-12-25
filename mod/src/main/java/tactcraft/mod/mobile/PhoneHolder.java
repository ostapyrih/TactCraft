package tactcraft.mod.mobile;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Who or what holds a mobile telephone: a player, or a cradle with a socket for a computer. */
public interface PhoneHolder {
    ServerLevel phoneLevel();

    /** Of its antenna. */
    Vec3 phonePosition();

    /** Null for a cradle. */
    ServerPlayer phoneUser();

    /** The socket for a computer, or null. */
    DataPort dataPort();

    record Hand(ServerPlayer player) implements PhoneHolder {
        private static final double HEAD = 1.6;

        @Override
        public ServerLevel phoneLevel() { return player.serverLevel(); }

        @Override
        public Vec3 phonePosition() { return player.position().add(0, HEAD, 0); }

        @Override
        public ServerPlayer phoneUser() { return player; }

        @Override
        public DataPort dataPort() { return null; }
    }
}
