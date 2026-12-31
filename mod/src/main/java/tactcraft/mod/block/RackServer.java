package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.power.MainsPower;

/** A server in a rack: the same computer as in a tower, but the rack gives it current, a network and a screen. */
public final class RackServer extends PcCaseBlockEntity {
    private final ServerRackBlockEntity rack;
    private final int shelf;

    RackServer(ServerRackBlockEntity rack, int shelf) {
        super(rack.getBlockPos(), Registry.SERVER_TOWER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,
                rack.getBlockState().getValue(HorizontalDirectionalBlock.FACING)));
        this.rack = rack;
        this.shelf = shelf;
    }

    /** Its cord ends inside the rack. The rack is not known yet when this is called. */
    @Override
    MainsPower createMains() {
        return new MainsPower() {
            @Override
            public boolean isPresent() { return rack.mains().isPresent(); }

            @Override
            public double watts() { return RackServer.this.mainsWatts(); }

            @Override
            public void reset() { rack.mains().reset(); }

            @Override
            public void attach() { }

            @Override
            public void detach() { }

            @Override
            public void save(CompoundTag tag) { }

            @Override
            public void load(CompoundTag tag) { }
        };
    }

    /** Shows it on the screen of the rack. */
    public void select() { rack.select(shelf); }

    @Override
    public int shelf() { return shelf; }

    @Override
    public boolean isMounted() { return true; }

    @Override
    public Coax.Node networkNode(int card) { return ServerRackBlockEntity.cardNode(worldPosition, shelf, card); }

    @Override
    ScreenSwitch screenSwitch() { return rack; }

    @Override
    void sendScreen() { }  // the rack sends that of the selected server

    @Override
    void tellClients() { rack.changed(); }

    @Override
    @SuppressWarnings("deprecation")
    void show(BlockState next) {
        setBlockState(next);
        rack.changed();
    }

    /** Air goes in at the front and out at the back; the sides are other servers. */
    @Override
    int openSides() {
        Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        BlockPos half = shelf < RackLayout.SERVERS / 2 ? worldPosition.above() : worldPosition;
        int open = 0;
        for (Direction side : new Direction[] {facing, facing.getOpposite()}) {
            BlockPos pos = half.relative(side);
            open += level.getBlockState(pos).isSolidRender(level, pos) ? 0 : 1;
        }
        return open;
    }

    @Override
    public Vec3 socket(int place, double up) {
        return RackLayout.socket(getBlockState().getValue(HorizontalDirectionalBlock.FACING), shelf, place, up);
    }

    @Override
    public boolean isLying() { return false; }
}
