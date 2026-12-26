package tactcraft.mod.mobile;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.radio.RadioDeviceBlock;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.Wire;

/** The cabinet of a tower. A click on its door opens it. */
public final class TowerBlock extends RadioDeviceBlock {
    enum Lamp implements StringRepresentable {
        OFF, ON, ALARM;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Lamp> LAMP = EnumProperty.create("lamp", Lamp.class);
    private static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final MapCodec<TowerBlock> CODEC = simpleCodec(TowerBlock::new);

    public TowerBlock(Properties properties) {
        super(properties, shapes(2, 0, 0.8, 14, 16, 15));
        registerDefaultState(defaultBlockState().setValue(LAMP, Lamp.OFF).setValue(OPEN, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LAMP, OPEN);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TowerBlockEntity(pos, state); }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof TowerBlockEntity tower) {
            tower.dismantle();
            Towers.of(server).remove(pos);
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = Wire.of(stack) != null, module = stack.is(Registry.BTS_CARRIER_MODULE.get()), screwdriver = stack.is(Registry.SCREWDRIVER.get());
        if (!cable && !module && !screwdriver) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TowerBlockEntity tower) {
            if (cable) {
                Lines.useCable(player, stack, tower, -1);
            } else if (module) {
                tower.insertModule(player, stack);
            } else {
                tower.unscrew(player, hit.getLocation().subtract(Vec3.atLowerCornerOf(pos)));
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TowerBlockEntity tower) {
            if (hit.getDirection() == state.getValue(FACING)) {  // the door
                level.setBlock(pos, state.cycle(OPEN), Block.UPDATE_CLIENTS);
                Cables.click(level, pos, state.getValue(OPEN) ? 0.7F : 0.9F);
            }
            player.displayClientMessage(tower.describe(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
