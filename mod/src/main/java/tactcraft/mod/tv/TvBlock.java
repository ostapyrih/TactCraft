package tactcraft.mod.tv;

import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.block.PcCaseBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.sound.AudioCables;

/** A television. {@link TvBlockEntity} does the work. */
public final class TvBlock extends FacingBlock implements EntityBlock {
    /** Whether the tube glows. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public enum Model {
        /** Of the seventies: an aerial socket, a button for each of eight channels, no remote control. */
        WOODEN(8, 150, 0),
        /** Of the late eighties. In standby it waits for the remote control. */
        COLOUR(9, 70, 8);

        public final int channels;
        final double watts, standbyWatts;
        /** What can be clicked at the front, in pixels of a model that faces north. */
        private final List<AABB> buttons = new java.util.ArrayList<>();
        private final List<TvKey> keys = new java.util.ArrayList<>();

        Model(int channels, double watts, double standbyWatts) {
            this.channels = channels;
            this.watts = watts;
            this.standbyWatts = standbyWatts;
            if (standbyWatts == 0) {
                for (int i = 0; i < channels; i++) {
                    button(TvKey.channel(i + 1), i % 2 == 0 ? 3.3 : 1.9, 11 - 1.2 * (i / 2), 1, 0.8);
                }
                button(TvKey.VOLUME_KNOB, 2.6, 5.8, 1.4, 1.4);
                button(TvKey.POWER, 2.6, 4, 1.4, 0.8);
            } else {
                button(TvKey.POWER, 13, 2.2, 1, 0.8);
                button(TvKey.CHANNEL_DOWN, 6.6, 2.2, 1, 0.8);
                button(TvKey.CHANNEL_UP, 5.3, 2.2, 1, 0.8);
                button(TvKey.INPUT, 4, 2.2, 1, 0.8);
            }
        }

        private void button(TvKey key, double x, double y, double wide, double high) {
            keys.add(key);
            buttons.add(new AABB(x - wide / 2, y - high / 2, 0.6, x + wide / 2, y + high / 2, 1));
        }

        public List<AABB> buttons() { return buttons; }

        public TvKey key(int button) { return keys.get(button); }

        /** In pixels of a model that faces north. */
        public Vec3 antennaSocket() { return this == COLOUR ? new Vec3(5.5, 3, 15.3) : new Vec3(8, 5, 15.35); }

        public boolean hasRemote() { return this == COLOUR; }

        public boolean has(TvInput input) { return this == COLOUR || input == TvInput.ANTENNA; }
    }

    private static final VoxelShape[] WOODEN_SHAPES = shapes(0.5, 0, 1, 15.5, 14, 15), COLOUR_SHAPES = shapes(0.6, 0, 1, 15.4, 14.5, 15);
    private static final MapCodec<TvBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(), Codec.STRING.xmap(Model::valueOf, Model::name).fieldOf("model").forGetter(TvBlock::model)
    ).apply(i, TvBlock::new));

    private final Model model;

    public TvBlock(Properties properties, Model model) {
        super(properties);
        this.model = model;
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    public Model model() { return model; }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (model == Model.WOODEN ? WOODEN_SHAPES : COLOUR_SHAPES)[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TvBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((TvBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof TvBlockEntity tv) {
            tv.dropCables();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = AvCables.kind(stack) != null;
        boolean sound = AudioCables.isCable(stack);
        if (!cable && !sound && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TvBlockEntity tv) {
            if (cable) {
                AvCables.use(player, stack, tv);
            } else if (sound) {
                AudioCables.use(player, stack, tv);
            } else if (!AvCables.pull(player, tv, tv.input()) && !AvCables.pull(player, tv, TvInput.RCA) && !AvCables.pull(player, tv, TvInput.ANTENNA)) {
                AudioCables.pull(player, tv);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TvBlockEntity tv)) {
            return InteractionResult.PASS;
        }
        DeviceButton button = DeviceButton.at(level, hit);
        if (button != null) {
            if (!level.isClientSide) {
                tv.press(model.key(button.index()), player);
            }
        } else if (tv.isLit() && tv.shownSource() != null && level.getBlockEntity(tv.shownSource()) instanceof ConsoleBlockEntity console && console.problem() == null) {
            if (player instanceof ServerPlayer server) {
                console.play(server);
            }
        } else if (level.isClientSide) {
            BlockPos source = tv.shownSource();
            if (tv.isLit() && source != null && level.getBlockEntity(source) instanceof PcCaseBlockEntity) {
                ClientAccess.openTerminal(source);  // as at a monitor
            } else {
                player.displayClientMessage(tv.advice(), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
