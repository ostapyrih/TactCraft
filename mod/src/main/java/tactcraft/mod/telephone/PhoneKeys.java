package tactcraft.mod.telephone;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The holes of a dial or the push buttons of a telephone. In pixels, for a model that faces north. */
public final class PhoneKeys {
    public static final char NONE = 0;
    private static final double DIAL_X = 8, DIAL_Z = 8.1, RADIUS = 2.35;

    private record Key(char name, AABB box) { }

    private static final List<Key> HOLES = new ArrayList<>(), BUTTONS = new ArrayList<>();

    static {
        // Model x grows to the left of whoever dials and z away from them.
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(60 + 30 * i), x = DIAL_X - RADIUS * Math.cos(angle), z = DIAL_Z + RADIUS * Math.sin(angle);
            HOLES.add(new Key("1234567890".charAt(i), new AABB(x - 0.55, 4.6, z - 0.55, x + 0.55, 4.9, z + 0.55)));
        }
        for (int i = 0; i < 12; i++) {
            double x = 9.1 - 1.75 * (i % 3), z = 9.75 - 1.3 * (i / 3);
            BUTTONS.add(new Key("123456789*0#".charAt(i), new AABB(x - 0.75, 4.3, z - 0.6, x + 0.75, 4.9, z + 0.6)));
        }
    }

    private PhoneKeys() { }

    private static Key find(BlockGetter level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PhoneBlock phone) || !state.getValue(PhoneBlock.OFF_HOOK) || hit.getDirection() != Direction.UP) {
            return null;
        }
        Direction right = state.getValue(HorizontalDirectionalBlock.FACING).getClockWise(), back = right.getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(pos));
        double x = 8 + 16 * (at.x * right.getStepX() + at.z * right.getStepZ());
        double z = 8 + 16 * (at.x * back.getStepX() + at.z * back.getStepZ());
        for (Key key : phone.isRotary() ? HOLES : BUTTONS) {
            if (x >= key.box.minX && x <= key.box.maxX && z >= key.box.minZ && z <= key.box.maxZ) {
                return key;
            }
        }
        return null;
    }

    /** The key under the cross-hair of a telephone whose handset is lifted, or {@link #NONE}. */
    public static char at(BlockGetter level, BlockHitResult hit) {
        Key key = find(level, hit);
        return key == null ? NONE : key.name;
    }

    /** Its box, or null. */
    public static AABB box(BlockGetter level, BlockHitResult hit) {
        Key key = find(level, hit);
        return key == null ? null : key.box;
    }

    /** Where to point for a key, in blocks from the corner of the telephone. */
    public static Vec3 middle(boolean rotary, Direction facing, char name) {
        for (Key key : rotary ? HOLES : BUTTONS) {
            if (key.name == name) {
                Vec3 at = key.box.getCenter().subtract(8, 0, 8).scale(1 / 16.0);
                Direction right = facing.getClockWise(), back = facing.getOpposite();
                return new Vec3(0.5 + right.getStepX() * at.x + back.getStepX() * at.z, at.y,
                        0.5 + right.getStepZ() * at.x + back.getStepZ() * at.z);
            }
        }
        throw new IllegalArgumentException("no key " + name);
    }
}
