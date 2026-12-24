package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.emulator.VideoCard;

/** A cathode ray tube. It understands the signal of one kind of card only. */
public final class MonitorBlock extends FacingBlock implements EntityBlock {
    /** Whether it stands on a case, which is lower than a full block. */
    public static final BooleanProperty ON_CASE = BooleanProperty.create("on_case");
    /** How far down the model moves then, in pixels. */
    public static final double DROP = 16 - PcCaseBlock.HEIGHT;

    private static final VoxelShape[] SHAPES = shapes(0.8, 0, 0.35, 15.2, 15.7, 15);
    private static final VoxelShape[] LOW_SHAPES = shapes(0.8, -DROP, 0.35, 15.2, 15.7 - DROP, 15);
    private static final MapCodec<MonitorBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(),
            com.mojang.serialization.Codec.BOOL.fieldOf("mono").forGetter(b -> b.signal == VideoCard.MDA)
    ).apply(i, (properties, mono) -> new MonitorBlock(properties, mono ? VideoCard.MDA : VideoCard.CGA)));

    private final VideoCard signal;

    public MonitorBlock(Properties properties, VideoCard signal) {
        super(properties);
        this.signal = signal;
        registerDefaultState(defaultBlockState().setValue(ON_CASE, false));
    }

    public VideoCard signal() { return signal; }

    /** What it takes from the outlet, W. The beam and its high voltage are most of the difference. */
    public double watts(boolean picture) {
        return signal == VideoCard.MDA ? picture ? 25 : 18 : picture ? 60 : 45;
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON_CASE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
        return super.getStateForPlacement(context).setValue(ON_CASE, below.getBlock() instanceof PcCaseBlock);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return direction == Direction.DOWN
                ? state.setValue(ON_CASE, neighbour.getBlock() instanceof PcCaseBlock) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(ON_CASE) ? LOW_SHAPES : SHAPES)[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MonitorBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return KeyboardBlock.openTerminal(level, pos, player);
    }
}
