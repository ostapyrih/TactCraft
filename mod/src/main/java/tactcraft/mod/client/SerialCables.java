package tactcraft.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tactcraft.api.SerialHost;
import tactcraft.api.SocketPlace;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.block.SerialMouseBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.block.SerialPorts;
import tactcraft.mod.block.ServerRackBlockEntity;
import tactcraft.mod.client.PartModels.Plug;
import tactcraft.mod.palmtop.PalmtopBlockEntity;
import tactcraft.mod.palmtop.PortableDriveBlockEntity;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.PhoneModemBlockEntity;
import tactcraft.mod.walkie.ChargerBlockEntity;

/** Draws the cables in the COM ports of a computer. */
final class SerialCables {
    /** Length of an adapter in blocks. */
    private static final double ADAPTER = 0.07;
    private static final int COLOR = 0xFF9A9482;

    private SerialCables() { }

    /**
     * @param at from the corner of its block
     * @param out where the cable leaves
     */
    private record Socket(Vec3 at, Direction out, Plug plug, boolean lying) {
        static Socket of(BlockEntity entity, int port) {
            if (entity instanceof SerialHost host) {
                SocketPlace place = host.serialSocket().place();
                return new Socket(place.at(entity.getBlockState()), place.out(entity.getBlockState()), Plug.DB25, true);
            }
            Direction facing = entity == null || !entity.getBlockState().hasProperty(HorizontalDirectionalBlock.FACING) ? null
                    : entity.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
            return facing == null ? null : switch (entity) {
                case PalmtopBlockEntity palmtop -> new Socket(FacingBlock.turned(facing, new Vec3(15.1, 0.65, 9.27)), facing.getClockWise(), Plug.DE9, true);
                case SerialMouseBlockEntity mouse -> new Socket(FacingBlock.turned(facing, new Vec3(8, 0.8, 11)), facing.getOpposite(), null, false);
                case ServerRackBlockEntity rack -> rack.server(CaseBack.shelfOf(port)) == null ? null
                        : of(rack.server(CaseBack.shelfOf(port)), CaseBack.onShelf(port));
                case PcCaseBlockEntity computer when computer.serial().hasSeveral(port) ->
                        new Socket(CaseBack.serialSocket(computer, port), facing.getOpposite(), Plug.RJ45, computer.isLying());
                case PcCaseBlockEntity computer -> {
                    Vec3 at = computer.socket(port);
                    Direction back = facing.getOpposite();
                    yield new Socket(computer.serial().hasAdapter(port) ? at.add(CableRenderer.step(back, ADAPTER)) : at, back,
                            computer.serial().isSmall(port) ? Plug.DE9 : Plug.DB25, computer.isLying());
                }
                case PhoneModemBlockEntity modem -> new Socket(FacingBlock.turned(facing, new Vec3(8, 1.65, 13.3)), facing.getOpposite(), Plug.DB25, true);
                case ExchangeBlockEntity exchange -> new Socket(ExchangeSockets.serial(facing), facing.getOpposite(), Plug.DB25, true);
                case SerialDeviceBlockEntity device when device.serialSocket() != null ->
                        new Socket(FacingBlock.turned(facing, device.serialSocket()), facing.getOpposite(),
                                device instanceof ChargerBlockEntity || device instanceof PortableDriveBlockEntity ? Plug.DE9 : Plug.DB25, true);
                default -> null;
            };
        }
    }

    /** The cable of a device whose other end is not at a computer, which would draw it. */
    static void drawBetweenDevices(SerialDeviceBlockEntity device, PoseStack pose, MultiBufferSource buffers) {
        Level level = device.getLevel();
        BlockPos pos = device.getBlockPos();
        SerialPeer.End end = device.cable(0);
        BlockEntity other = end == null ? null : level.getBlockEntity(end.pos());
        Socket from = Socket.of(device, 0), to = other == null || other instanceof ComputerHost ? null : Socket.of(other, end.port());
        if (to == null || other.getClass() == device.getClass() && end.pos().compareTo(pos) < 0) {
            return;
        }
        Vec3 at = Vec3.atLowerCornerOf(end.pos().subtract(pos)).add(to.at);
        CableRenderer.hang(level, pos, pose, buffers, from.at, from.out, at, to.out, 0.026, COLOR);
        PartModels.plug(from.plug, level, pos, pose, buffers, from.at, from.out, from.lying);
        PartModels.plug(to.plug, level, pos, pose, buffers, at, to.out, to.lying);
    }

    /** The cable of a modem to a block of another mod, which may have no renderer. */
    static void drawToForeign(SerialDeviceBlockEntity device, PoseStack pose, MultiBufferSource buffers) {
        if (device.cable(0) != null && device.getLevel().getBlockEntity(device.cable(0).pos()) instanceof SerialHost) {
            drawBetweenDevices(device, pose, buffers);
        }
    }

    /** The bounding box of a renderer that draws such a cable. */
    static AABB box(SerialDeviceBlockEntity device, AABB box) {
        return device.cable(0) == null ? box : box.minmax(new AABB(device.cable(0).pos()).expandTowards(0, -1, 0));
    }

    /** Whether the other end of a cable comes before this one. Both can be in one rack. */
    private static boolean isFirst(SerialPeer.End end, BlockPos pos, int port) {
        int order = end.pos().compareTo(pos);
        return order < 0 || order == 0 && end.port() < port;
    }

    /** Each cable is drawn once. Between two computers the one that comes first does it, and each draws its own plug. */
    static <T extends BlockEntity & ComputerHost> void draw(T computer, PoseStack pose, MultiBufferSource buffers) {
        Level level = computer.getLevel();
        BlockPos pos = computer.getBlockPos();
        for (int i = 0; i < SerialPorts.MAX; i++) {
            if (computer.serial().hasAdapter(i) && !computer.serial().hasSeveral(i) && computer instanceof PcCaseBlockEntity pcCase) {
                Vec3 at = pcCase.socket(i);
                Direction back = computer.getBlockState().getValue(HorizontalDirectionalBlock.FACING).getOpposite();
                CableRenderer.straight(level, pos, pose, buffers, at.subtract(CableRenderer.step(back, 0.01)), at.add(CableRenderer.step(back, ADAPTER)), 0.03, COLOR);
            }
            SerialPeer.End end = computer.serial().cable(i);
            Socket from = end == null ? null : Socket.of(computer, i);
            if (from == null) {
                continue;
            }
            PartModels.plug(from.plug, level, pos, pose, buffers, from.at, from.out, from.lying);
            BlockEntity other = level.getBlockEntity(end.pos());
            Socket to = Socket.of(other, end.port());
            if (to == null || other instanceof ComputerHost && isFirst(end, pos, computer.firstPort() + i)) {
                continue;
            }
            Vec3 at = Vec3.atLowerCornerOf(end.pos().subtract(pos)).add(to.at);
            CableRenderer.hang(level, pos, pose, buffers, from.at, from.out, at, to.out, 0.026, COLOR);
            if (!(other instanceof ComputerHost) && to.plug != null) {
                PartModels.plug(to.plug, level, pos, pose, buffers, at, to.out, to.lying);
            }
        }
    }
}
