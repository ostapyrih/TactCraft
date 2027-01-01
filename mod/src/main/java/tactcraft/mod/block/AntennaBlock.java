package tactcraft.mod.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;
import tactcraft.radio.Antenna;

/** An antenna. A beam points where its builder looked. Whips and beams work on VHF and UHF, a wire on short wave and CB. */
public final class AntennaBlock extends FacingBlock {
    public enum Kind implements StringRepresentable {
        WHIP(2, new Vec3(8, 0.55, 10.4)), BEAM(9, new Vec3(8, 1, 9.6)), WIRE(2, new Vec3(8, 12.65, 8.6)),
        CELL_OMNI(9, new Vec3(8, 1, 9.5)), CELL_SECTOR(15, new Vec3(8, 1.4, 10.5));

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        private final double gain;
        private final Vec3 socket;

        Kind(double gain, Vec3 socket) {
            this.gain = gain;
            this.socket = socket;
        }

        /** Whether it is made for the towers of mobile networks. */
        public boolean isCell() { return this == CELL_OMNI || this == CELL_SECTOR; }

        /** An antenna of this kind, cut for the band that the frequency is in. */
        public Antenna antenna(Direction facing, double mhz, double cableLossDb) {
            double cut = isCell() ? 925 : this == WIRE ? 27.2 : mhz > 300 ? 435 : 145;
            double azimuth = facing.getOpposite().toYRot() + 180;
            return this == BEAM || this == CELL_SECTOR ? Antenna.beam(gain - cableLossDb, cut, azimuth, this == BEAM ? 60 : 65) : Antenna.whip(gain - cableLossDb, cut);
        }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    private static final Map<Kind, VoxelShape[]> SHAPES = Map.of(Kind.WHIP, shapes(5.8, 0, 5.8, 10.2, 16, 10.2),
            Kind.BEAM, shapes(2.1, 0, 0.7, 13.9, 9.7, 15.3), Kind.WIRE, shapes(0.6, 0, 7.3, 15.4, 13.7, 8.7),
            Kind.CELL_OMNI, shapes(6, 0, 6, 10, 16, 10), Kind.CELL_SECTOR, shapes(5, 0, 5, 11, 16, 11));
    private static final MapCodec<AntennaBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(), Kind.CODEC.fieldOf("kind").forGetter(b -> b.kind)).apply(i, AntennaBlock::new));

    /** The block below ends lower than a full one, a radio modem for example. A pole goes down to it then. */
    private static final BooleanProperty STAND = BooleanProperty.create("stand");

    private final Kind kind;

    public AntennaBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(STAND, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STAND);
    }

    /** With a pole or without, as it is needed here. */
    public static BlockState fitted(BlockState state, BlockGetter level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        double top = below.getBlock() instanceof AntennaBlock ? 1
                : below.getCollisionShape(level, pos.below()).max(Direction.Axis.Y, 0.5, 0.5);
        return state.setValue(STAND, top > 0 && top < 0.99);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return fitted(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return direction == Direction.DOWN ? fitted(state, level, pos) : state;
    }

    public Kind kind() { return kind; }

    /** Where the cable goes in, in blocks from the corner of the block. */
    public static Vec3 socket(BlockState state) { return turned(state.getValue(FACING), ((AntennaBlock) state.getBlock()).kind.socket); }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(kind)[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Registry.COAX_CABLE.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            Cables.useCoax(player, stack, pos);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
