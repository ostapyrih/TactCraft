package tactcraft.mod.mobile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.power.Backup;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.Wire;
import tactcraft.mod.telephone.WirePoint;
import tactcraft.mod.telephone.Wires;

/** One end of a microwave link. The trunk goes in by cable and out by air. */
public final class DishBlockEntity extends BlockEntity implements WirePoint, MainsPower.Appliance {
    public static final int CABLE = 0, AIR = 1;
    /** Cosine of the angle that the mount can still turn the dish to a side. */
    private static final double TURN = 0.4;
    private static final int WAKE_PATIENCE = 100;
    private static final double WATTS = 35;

    private final Wires wires = new Wires();
    private final MainsPower mains;
    private final Backup backup = new Backup(this, 8);
    private int ticksSinceLoad;

    public DishBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.DISH_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, () -> WATTS + backup.chargingWatts(), new MainsPower.Inlet(9.2, 0.7, 14.8, MainsPower.Plug.DC_24));
    }

    @Override
    public MainsPower mains() { return mains; }

    @Override
    public Wires wires() { return wires; }

    @Override
    public boolean isTerminal() { return false; }

    @Override
    public int choose(Wire wire, int pointed, WirePoint from) { return wire == Wire.TRUNK && wires.get(CABLE) == null ? CABLE : -1; }

    @Override
    public Core through(int port, int core) { return new Core(port ^ 1, core); }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(DishBlock.FACING);
        return new Socket(ExchangeSockets.place(facing, 6.8, 0.7, 14.8), facing.getOpposite(), true);
    }

    @Override
    public void wiresChanged() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private BlockPos other() { return wires.get(AIR) == null ? null : wires.get(AIR).pos(); }

    void serverTick() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        boolean power = backup.tick(mains.isPresent(), WATTS);
        if (power || ticksSinceLoad >= WAKE_PATIENCE) {
            Dishes.of((ServerLevel) level).set(worldPosition, other(), power);
        }
    }

    private boolean canFace(BlockPos target) {
        Vec3 way = Vec3.atLowerCornerOf(target.subtract(worldPosition)).normalize();
        return way.dot(Vec3.atLowerCornerOf(getBlockState().getValue(DishBlock.FACING).getNormal())) > TURN;
    }

    /** At the back it takes off the cable; else it turns one dish to the other, or loosens it. */
    void useScrewdriver(Player player, boolean back) {
        if (back && Lines.unscrew(player, this, CABLE)) {
            return;
        }
        if (wires.get(AIR) != null) {
            Lines.disconnect(this, AIR, true);
            Cables.say(player, "dish_loose");
            return;
        }
        BlockPos held = Cables.heldPos(player);
        if (held == null || held.equals(worldPosition) || !(level.getBlockEntity(held) instanceof DishBlockEntity first)
                || first.wires.get(AIR) != null) {
            Cables.hold(player, worldPosition, AIR);
            Cables.click(level, worldPosition, 1);
            Cables.say(player, "dish_first");
        } else if (!canFace(held) || !first.canFace(worldPosition)) {
            Cables.say(player, "dish_direction");
        } else if (!Lines.link(first, this)) {
            Cables.say(player, "wrong_port");
        } else {
            Cables.release(player);
            Cables.click(level, worldPosition, 1.2F);
            Cables.say(player, "dish_linked");
        }
    }

    Component describe() {
        if (other() == null) {
            return Component.translatable("message.tactcraft.dish_alone");
        }
        if (!backup.isPowered()) {
            return Component.translatable("message.tactcraft.radio_no_power");
        }
        Double reserve = Dishes.of((ServerLevel) level).reserve((ServerLevel) level, worldPosition);
        int distance = (int) Math.sqrt(other().distSqr(worldPosition));
        return Component.translatable("message.tactcraft." + (reserve == null || reserve <= 0 ? "dish_weak" : "dish_good"), distance,
                reserve == null ? "?" : Math.round(reserve));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mains.detach();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        wires.save(tag);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wires.load(tag);
        if (!tag.getBoolean("client")) {
            mains.load(tag);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        wires.save(tag);
        tag.putBoolean("client", true);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
