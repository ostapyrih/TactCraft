package tactcraft.mod.telephone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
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

/** A telephone: for the desk with a dial or with push buttons, or one for the wall that takes coins. */
public final class PhoneBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty OFF_HOOK = BooleanProperty.create("off_hook");
    private static final VoxelShape[] BODY = shapes(2, 0, 2.5, 14, 4.65, 13.8), HANDSET = shapes(1.4, 5, 10.8, 14.6, 7.1, 13.5);
    private static final VoxelShape[] PAY_BODY = shapes(3, 0.5, 7.4, 13, 15.5, 14.8), PAY_HANDSET = shapes(3.8, 4, 6.3, 5.5, 13, 7.8);
    private static final VoxelShape[] WALL_BODY = shapes(4, 2, 12.7, 12, 14.5, 16), WALL_HANDSET = shapes(9.2, 2.8, 11, 11.6, 13.7, 13);

    public enum Kind implements StringRepresentable {
        ROTARY, DESK, PAY, WALL;

        /** Whether it hangs on a wall, with its keys to the front. */
        public boolean isUpright() { return this == PAY || this == WALL; }

        private static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final MapCodec<PhoneBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Kind.CODEC.fieldOf("kind").forGetter(PhoneBlock::kind)).apply(i, PhoneBlock::new));

    private final Kind kind;

    public PhoneBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(OFF_HOOK, false));
    }

    public Kind kind() { return kind; }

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
        VoxelShape[] body = kind == Kind.PAY ? PAY_BODY : kind == Kind.WALL ? WALL_BODY : BODY;
        VoxelShape[] handset = kind == Kind.PAY ? PAY_HANDSET : kind == Kind.WALL ? WALL_HANDSET : HANDSET;
        return state.getValue(OFF_HOOK) ? body[facing] : Shapes.or(body[facing], handset[facing]);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PhoneBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PhoneBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone) {
            if (phone.link().disconnect()) {
                Cables.drop(level, pos, Registry.PHONE_CABLE);
            }
            phone.dropCoins();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.PHONE_CABLE.get());
        boolean coin = kind == Kind.PAY && stack.is(PhoneBlockEntity.COIN) && PhoneKeys.at(level, hit) == PhoneKeys.NONE;
        if (!cable && !coin && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone) {
            if (coin) {
                phone.insertCoin(player, stack);
            } else if (cable) {
                Lines.useCable(player, stack, phone, -1);
            } else if (!phone.openCoinBox(player)) {
                Lines.unscrew(player, phone);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Coins belong to whoever has put up the telephone. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (kind == Kind.PAY && placer instanceof Player player && level.getBlockEntity(pos) instanceof PhoneBlockEntity phone) {
            phone.setOwner(player);
        }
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
