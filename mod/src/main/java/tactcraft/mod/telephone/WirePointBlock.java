package tactcraft.mod.telephone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.FacingBlock;

/** The top of a telephone pole, or a box on a wall. Lines pass here on their way. */
public final class WirePointBlock extends FacingBlock implements EntityBlock {
    public enum Kind implements StringRepresentable {
        POLE, JUNCTION, DISTRIBUTION;

        private static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    private static final VoxelShape[] ARM = shapes(1, 11, 7.25, 15, 14, 8.75), JUNCTION = shapes(5.5, 5, 13.5, 10.5, 11, 16),
            DISTRIBUTION = shapes(3, 2, 12, 13, 14, 16);
    private static final MapCodec<WirePointBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Kind.CODEC.fieldOf("kind").forGetter(WirePointBlock::kind)).apply(i, WirePointBlock::new));

    private final Kind kind;

    public WirePointBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        return switch (kind) {
            case POLE -> Shapes.or(PoleBlock.SHAPE, ARM[facing]);
            case JUNCTION -> JUNCTION[facing];
            case DISTRIBUTION -> DISTRIBUTION[facing];
        };
    }

    /** Boxes turn their back to the wall that was clicked. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        return kind != Kind.POLE && side.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, side) : super.getStateForPlacement(context);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new WirePointBlockEntity(pos, state); }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof WirePointBlockEntity point) {
            Lines.dismantle(point);
        }
        super.onRemove(state, level, pos, next, moved);
    }

    /** The small socket of a distribution box that is nearest to the cross-hair, from 1, or -1. */
    private int socket(BlockState state, BlockPos pos, BlockHitResult hit) {
        Vec3 at = hit.getLocation().subtract(Vec3.atLowerCornerOf(pos));
        if (kind != Kind.DISTRIBUTION || at.y > 6 / 16.0) {
            return -1;
        }
        Direction right = state.getValue(FACING).getClockWise();
        double x = 8 + 16 * ((at.x - 0.5) * right.getStepX() + (at.z - 0.5) * right.getStepZ());
        return Math.clamp(Math.round((x - 3.6) / 0.8), 0, Wire.MULTI.cores - 1) + 1;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (kind == Kind.POLE && PoleBlock.isPole(stack)) {
            return PoleBlock.extend(stack, level, pos, player, hand, hit);
        }
        boolean cable = Wire.of(stack) != null;
        if (!cable && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WirePointBlockEntity point) {
            if (cable) {
                Lines.useCable(player, stack, point, socket(state, pos, hit));
            } else {
                point.unscrew(player, socket(state, pos, hit));
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WirePointBlockEntity point) {
            player.displayClientMessage(Component.translatable("message.tactcraft.lines_here", point.lines()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
