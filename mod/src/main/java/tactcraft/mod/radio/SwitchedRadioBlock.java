package tactcraft.mod.radio;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerLevel;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.client.ClientAccess;

/** A repeater or a jammer: a box with a lamp that shows whether it works. */
public final class SwitchedRadioBlock extends RadioDeviceBlock {
    public enum Kind implements StringRepresentable {
        REPEATER, JAMMER;

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    static final BooleanProperty ON = BlockStateProperties.LIT;
    private static final MapCodec<SwitchedRadioBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            StringRepresentable.fromEnum(Kind::values).fieldOf("kind").forGetter(b -> b.kind)).apply(i, SwitchedRadioBlock::new));

    private final Kind kind;

    public SwitchedRadioBlock(Properties properties, Kind kind) {
        super(properties, kind == Kind.REPEATER ? shapes(3, 0, 1.1, 13, 11, 14) : shapes(2, 0, 1.65, 14, 6, 13.5));
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(ON, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    public boolean isJammer() { return kind == Kind.JAMMER; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return kind == Kind.REPEATER ? new RepeaterBlockEntity(pos, state) : new JammerBlockEntity(pos, state);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        super.onRemove(state, level, pos, next, moved);
        if (kind == Kind.REPEATER && !state.is(next.getBlock()) && level instanceof ServerLevel server) {
            Repeaters.of(server).remove(pos);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockEntity entity = level.getBlockEntity(pos);
        boolean power = DeviceButton.at(level, hit) != null;
        if (level.isClientSide) {
            if (kind == Kind.JAMMER && !power) {
                ClientAccess.openRadio(pos);
            }
        } else if (entity instanceof JammerBlockEntity jammer && power) {
            jammer.toggle(player);
        } else if (entity instanceof RepeaterBlockEntity repeater) {
            repeater.click(player, power);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
