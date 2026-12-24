package tactcraft.mod.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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
import tactcraft.radio.Antenna;

/** An antenna for the two-metre band. A beam points where its builder looked. */
public final class AntennaBlock extends FacingBlock {
    private static final double MHZ = 145;
    private static final VoxelShape[] WHIP = shapes(5.8, 0, 5.8, 10.2, 16, 10.2), BEAM = shapes(2.1, 0, 0.7, 13.9, 9.7, 15.3);
    private static final MapCodec<AntennaBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(), Codec.BOOL.fieldOf("beam").forGetter(b -> b.beam)).apply(i, AntennaBlock::new));

    private final boolean beam;

    public AntennaBlock(Properties properties, boolean beam) {
        super(properties);
        this.beam = beam;
    }

    /** @param cableLossDb what is lost on the way to it */
    static Antenna antenna(BlockState state, double cableLossDb) {
        double azimuth = state.getValue(FACING).getOpposite().toYRot() + 180;
        return ((AntennaBlock) state.getBlock()).beam ? Antenna.beam(9 - cableLossDb, MHZ, azimuth, 60)
                : Antenna.whip(2 - cableLossDb, MHZ);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (beam ? BEAM : WHIP)[state.getValue(FACING).get2DDataValue()];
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
