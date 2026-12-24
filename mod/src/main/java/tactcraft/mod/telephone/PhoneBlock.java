package tactcraft.mod.telephone;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;

/** A telephone for the desk, with a dial or with push buttons. */
public final class PhoneBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty OFF_HOOK = BooleanProperty.create("off_hook");
    private static final VoxelShape[] BODY = shapes(2, 0, 2.5, 14, 4.65, 13.8), HANDSET = shapes(1.4, 5, 10.8, 14.6, 7.1, 13.5);
    private static final MapCodec<PhoneBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            com.mojang.serialization.Codec.BOOL.fieldOf("rotary").forGetter(PhoneBlock::isRotary)).apply(i, PhoneBlock::new));

    private final boolean rotary;

    public PhoneBlock(Properties properties, boolean rotary) {
        super(properties);
        this.rotary = rotary;
        registerDefaultState(defaultBlockState().setValue(OFF_HOOK, false));
    }

    public boolean isRotary() { return rotary; }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OFF_HOOK);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        return state.getValue(OFF_HOOK) ? BODY[facing] : Shapes.or(BODY[facing], HANDSET[facing]);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PhoneBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PhoneBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone && phone.link().disconnect()) {
            Cables.drop(level, pos, Registry.PHONE_CABLE);
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.PHONE_CABLE.get());
        if (!cable && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone) {
            if (cable) {
                Lines.useCable(player, stack, phone, -1);
            } else {
                Lines.unscrew(player, phone);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Lifts the handset, presses a key, or puts the handset down. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer caller && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone) {
            char key = PhoneKeys.at(level, hit);
            if (phone.user() == null) {
                phone.pickUp(caller);
            } else if (!phone.isHeldBy(player)) {
                player.displayClientMessage(Component.translatable("message.tactcraft.phone_in_use"), true);
            } else if (key != PhoneKeys.NONE) {
                phone.press(key);
            } else {
                phone.hangUp();
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
