package tactcraft.mod.mobile;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.Wire;

/** The switching centre of a mobile network, or its home register. */
public final class RackBlock extends FacingBlock implements EntityBlock {
    public enum Kind implements StringRepresentable {
        SWITCH, REGISTER;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(1.45, 0, 0.28, 14.55, 16, 15.3);
    private static final MapCodec<RackBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            StringRepresentable.fromEnum(Kind::values).fieldOf("kind").forGetter(b -> b.kind)).apply(i, RackBlock::new));

    private final Kind kind;

    public RackBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(ON, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return kind == Kind.SWITCH ? new SwitchBlockEntity(pos, state) : new RegisterBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((RackBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof RackBlockEntity rack) {
            rack.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = Wire.of(stack) != null, serial = stack.is(Registry.SERIAL_CABLE.get()), screwdriver = stack.is(Registry.SCREWDRIVER.get()),
                card = kind == Kind.REGISTER && MobileItem.takesNumber(stack);
        if (!cable && !serial && !screwdriver && !card) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RackBlockEntity rack) {
            if (cable) {
                Lines.useCable(player, stack, rack, -1);
            } else if (serial) {
                Cables.useSerialCable(player, stack, rack, -1);
            } else if (screwdriver) {
                rack.unscrew(player, player.isSecondaryUseActive());
            } else {
                ((RegisterBlockEntity) rack).issue(player, stack);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RackBlockEntity rack) {
            player.displayClientMessage(rack.isOn() ? rack.describe() : Component.translatable("message.tactcraft.radio_no_power"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
