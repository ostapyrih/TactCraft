package tactcraft.mod.client;

import tactcraft.mod.block.ServerRackBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.api.EthernetHost;
import tactcraft.api.SocketPlace;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseBack.Card;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.client.PartModels.Plug;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.HubBlock;
import tactcraft.mod.ethernet.HubBlockEntity;
import tactcraft.mod.ethernet.TwistedPairs;

/** Draws T-pieces and network cables. As a renderer it draws those of a hub, also the ends in the computers. */
final class NetworkRenderer implements BlockEntityRenderer<HubBlockEntity> {
    /** Where a cable or terminator goes onto a T-piece, from the middle of the socket behind it, in pixels. */
    private static final double BRANCH = 1.3, BRANCH_OUT = 0.84, PLUG = 1.15;
    private static final int COAX_COLOR = 0xFF2B2B2B, PAIR_COLOR = 0xFF2E5FA8;

    /**
     * A socket for a network cable.
     *
     * @param at relative to the corner of its block
     * @param out where the cable leaves
     */
    private record Socket(Vec3 at, Direction out, boolean lying) {
        /** Null when nothing with sockets is there. */
        static Socket of(Level level, Node node, boolean pair) {
            BlockState state = level.getBlockState(node.pos());
            if (state.getBlock() instanceof HubBlock) {
                return new Socket(HubBlock.socket(state, node.port()), HubBlock.out(state, node.port()), false);
            }
            if (level.getBlockEntity(node.pos()) instanceof EthernetHost host) {
                List<SocketPlace> places = host.ethernetSockets().places();
                return node.port() >= places.size() ? null : new Socket(places.get(node.port()).at(state), places.get(node.port()).out(state), false);
            }
            if (level.getBlockEntity(node.pos()) instanceof ServerRackBlockEntity rack) {
                Vec3 at = rack.hubSocket(node.port());
                return at == null ? null : new Socket(at, state.getValue(HorizontalDirectionalBlock.FACING).getOpposite(), false);
            }
            if (!(state.getBlock() instanceof PcCaseBlock pcCase)) {
                return null;
            }
            boolean both = level.getBlockEntity(node.pos()) instanceof PcCaseBlockEntity computer && computer.card(node.port()) == Card.NE2000;
            return new Socket(CaseBack.socket(state, node.port(), pair ? CaseBack.RJ45_UP : both ? CaseBack.BNC_UP : 0),
                    state.getValue(HorizontalDirectionalBlock.FACING).getOpposite(), CaseBack.isLying(pcCase.type()));
        }

        /** Where the upper end of a T-piece points: to the side when the cards lie. */
        private Vec3 up() { return lying ? CableRenderer.step(out.getClockWise(), 1) : new Vec3(0, 1, 0); }

        Vec3 branch(int side) {
            return at.add(CableRenderer.step(out, BRANCH_OUT / 16)).add(up().scale((side == 0 ? BRANCH : -BRANCH) / 16));
        }

        Vec3 cable(int side) {
            return branch(side).add(lying ? up().scale((side == 0 ? PLUG : -PLUG) / 16) : new Vec3(0, (side == 0 ? PLUG : -PLUG + 0.9) / 16, 0));
        }
    }

    /** Whether the other end of a cable comes first and draws it. */
    private static boolean isDrawnBy(Node other, Node here) {
        int order = other.pos().compareTo(here.pos());
        return order < 0 || order == 0 && other.port() < here.port();
    }

    static void tee(Level level, Node node, Coax.Tee tee, PoseStack pose, MultiBufferSource buffers) {
        BlockPos pos = node.pos();
        Socket here = Socket.of(level, node, false);
        if (here == null) {
            return;  // just broken
        }
        PartModels.tee(level, pos, pose, buffers, here.at, here.out, here.lying);
        for (int side = 0; side < Coax.SIDES; side++) {
            Coax.Side on = tee.side(side);
            if (!on.isFree()) {
                PartModels.onTee(on.terminated(), side == 0, level, pos, pose, buffers, here.branch(side), here.out, here.lying);
            }
            Coax.End end = on.cable().orElse(null);
            Socket there = end == null ? null : Socket.of(level, end.node(), false);
            if (end == null || there != null && isDrawnBy(end.node(), node)) {
                continue;
            }
            Vec3 from = here.cable(side), to = Vec3.atLowerCornerOf(end.node().pos().subtract(pos));
            to = there != null ? to.add(there.cable(end.side())) : to.add(0.5, 0.1, 0.5);
            CableRenderer.draw(level, pos, pose, buffers, from, to,
                    CableRenderer.step(here.out, 0.2).add(CableRenderer.step(there != null ? there.out : here.out, 0.2)),
                    Math.min(0.25, 0.08 * from.distanceTo(to)), 0.018, COAX_COLOR);
        }
    }

    @Override
    public void render(HubBlockEntity hub, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = hub.getLevel();
        BlockPos pos = hub.getBlockPos();
        if (hub.tee() != null) {
            tee(level, hub.node(hub.bnc()), hub.tee(), pose, buffers);
        }
        for (int i = 0; i < hub.sockets(); i++) {
            pair(level, hub.node(i), hub.other(i), pose, buffers);
            Socket here = hub.other(i) == null || !HubBlock.isOn(hub.getBlockState()) ? null : Socket.of(level, hub.node(i), true);
            if (here != null) {
                PartModels.lamp(pose, buffers, HubBlock.lamp(hub.getBlockState(), i), here.out);
            }
        }
    }

    /** The cable in a socket of a hub. @param other where it goes, or null */
    static void pair(Level level, Node node, Node other, PoseStack pose, MultiBufferSource buffers) {
        Socket here = other == null ? null : Socket.of(level, node, true);
        if (here == null) {
            return;
        }
        BlockPos pos = node.pos();
        Socket there = Socket.of(level, other, true);
        PartModels.plug(Plug.RJ45, level, pos, pose, buffers, here.at, here.out, false);
        boolean toHub = level.getBlockState(other.pos()).getBlock() instanceof HubBlock || level.getBlockEntity(other.pos()) instanceof ServerRackBlockEntity;
        if (there != null && toHub && isDrawnBy(other, node)) {
            return;
        }
        Vec3 to = Vec3.atLowerCornerOf(other.pos().subtract(pos));
        to = there == null ? to.add(0.5, 0.1, 0.5) : to.add(there.at);
        if (there != null) {
            PartModels.plug(Plug.RJ45, level, pos, pose, buffers, to, there.out, there.lying);
        }
        CableRenderer.hang(level, pos, pose, buffers, here.at, here.out, to, there == null ? here.out : there.out, 0.014, PAIR_COLOR);
    }

    @Override
    public AABB getRenderBoundingBox(HubBlockEntity hub) { return new AABB(hub.getBlockPos()).inflate(TwistedPairs.LONGEST_CABLE + 1); }

    @Override
    public int getViewDistance() { return TwistedPairs.LONGEST_CABLE; }
}
