package tactcraft.mod.block;

import tactcraft.mod.console.ConsoleBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.telephone.PhoneModemBlock;
import tactcraft.mod.radio.AnalyzerBlock;
import tactcraft.mod.radio.BaseStationBlock;
import tactcraft.mod.radio.SwitchedRadioBlock;
import tactcraft.mod.sound.SpeakersBlock;
import tactcraft.mod.tv.TvBlock;

/**
 * A part at the front of a device that one clicks: mostly its power button. Sneaking is not free for this, because VoltCraft pulls
 * the cord of a device then.
 *
 * @param label key of its name
 * @param pos the device
 * @param box relative to it, in blocks
 * @param index which one, for devices with several
 */
public record DeviceButton(String label, BlockPos pos, AABB box, int index) {
    /** In pixels, for models that face north. */
    private static final AABB MONO = new AABB(12.15, 3.3, 0.55, 13.55, 4.17, 0.95), COLOUR = new AABB(12.15, 2.6, 0.4, 13.35, 3.2, 0.85),
            ANALYZER = new AABB(11.45, 2.55, 0.7, 12.35, 3.42, 1.05), JAMMER = new AABB(3.6, 2, 1.6, 5.1, 3.6, 1.85),
            REPEATER = new AABB(10, 9.05, 1.05, 10.65, 9.7, 1.3), RADIO_MODEM = new AABB(12.15, 1.45, 2.2, 13.05, 2.32, 2.55), PHONE_MODEM = new AABB(11.85, 1.4, 2.2, 12.75, 2.27, 2.55), STATION_DISPLAY = new AABB(1.3, 2.5, 1.3, 8.8, 4.4, 1.5),
            STATION_KNOB = new AABB(11.5, 1.6, 0.9, 13.9, 3.9, 1.5);
    private static final List<AABB> KVM = java.util.stream.IntStream.range(0, 4).mapToObj(i -> new AABB(12.1 - 3.25 * i, 1.4, 1.6, 13.7 - 3.25 * i, 2.6, 2)).toList();
    /** One need not hit it exactly. */
    private static final double MARGIN = 0.25;

    /** The button under the cross-hair, or null. The lower part of a monitor is in the block of its computer. */
    public static DeviceButton at(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (level.getBlockState(pos).getBlock() instanceof PcCaseBlock pcCase && pcCase.hitsMonitor(pos, hit)) {
            pos = pos.above();
        }
        BlockState state = level.getBlockState(pos);
        List<AABB> boxes = switch (state.getBlock()) {
            case AnalyzerBlock analyzer -> List.of(ANALYZER);
            case SwitchedRadioBlock radio -> List.of(radio.isJammer() ? JAMMER : REPEATER);
            case BaseStationBlock station -> List.of(STATION_DISPLAY, STATION_KNOB);
            case MonitorBlock monitor -> List.of((monitor.signal() == VideoCard.MDA ? MONO : COLOUR)
                    .move(0, state.getValue(MonitorBlock.ON_CASE) ? -MonitorBlock.DROP : 0, 0));
            case RadioModemBlock modem -> List.of(RADIO_MODEM);
            case PhoneModemBlock modem -> List.of(PHONE_MODEM);
            case KvmBlock box -> KVM;
            case SpeakersBlock speakers -> List.of(SpeakersBlock.KNOB);
            case TvBlock tv -> tv.model().buttons();
            case ConsoleBlock console -> ConsoleBlock.BUTTONS;
            default -> List.of();
        };
        if (boxes.isEmpty() || hit.getDirection() != state.getValue(HorizontalDirectionalBlock.FACING)) {
            return null;
        }
        Direction left = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()), y = 16 * at.y;
        String label = state.getBlock() instanceof KvmBlock ? "gui.tactcraft.kvm_button" : state.getBlock() instanceof BaseStationBlock ? "gui.tactcraft.settings"
                : state.getBlock() instanceof SpeakersBlock ? "gui.tactcraft.tv_volume_knob" : "gui.tactcraft.power";
        for (int i = 0; i < boxes.size(); i++) {
            AABB box = boxes.get(i), area = box.inflate(state.getBlock() instanceof TvBlock ? 0.1 : MARGIN);
            if (x >= area.minX && x <= area.maxX && y >= area.minY && y <= area.maxY) {
                return new DeviceButton(state.getBlock() instanceof TvBlock tv ? tv.model().key(i).label() : state.getBlock() instanceof ConsoleBlock && i == 1 ? "gui.tactcraft.reset" : label, pos, CaseFront.turned(box, hit.getDirection()), i);
            }
        }
        return null;
    }
}
