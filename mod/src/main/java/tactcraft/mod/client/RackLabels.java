package tactcraft.mod.client;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.RackLayout;
import tactcraft.mod.block.RackServer;
import tactcraft.mod.block.ServerRackBlockEntity;

/** What is under the cross-hair at a server rack. */
final class RackLabels {
    private RackLabels() { }

    /** From the corner of the lower block, or null for nothing special. */
    static AABB outline(ServerRackBlockEntity rack, BlockHitResult hit) {
        RackLayout.Spot spot = RackLayout.at(rack.getBlockState(), rack.getBlockPos(), hit);
        Direction facing = rack.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        AABB box = null;
        if (spot == null || !spot.isFront() && !spot.isBack()) {
            return null;
        }
        if (isEmpty(rack, spot)) {
            box = spot.isFront() ? RackLayout.place(spot.kind(), spot.shelf()) : null;
        } else if (spot.kind() == RackLayout.Kind.SERVER) {
            RackServer server = rack.server(spot.shelf());
            CaseFront part = RackLayout.frontAt(spot, server);
            int place = RackLayout.placeAt(spot, server);
            if (part != null) {
                return part.outline(server);
            }
            box = place >= 0 && CaseHighlight.port(server, place) != null
                    ? RackLayout.outline(spot.shelf(), place, server.serial().hasSeveral(place)).inflate(0, 0, 0.1) : null;
        } else if (spot.kind() == RackLayout.Kind.HUB && spot.isBack()) {
            int socket = rack.hubSocketAt(spot);
            box = RackLayout.hubOutline(socket == rack.bnc() ? -1 : socket - RackLayout.SERVERS);
        } else if (spot.kind() == RackLayout.Kind.SCREEN && spot.isFront()) {
            box = RackLayout.select(RackLayout.selectAt(spot));
        }
        return box == null ? null : CaseFront.turned(box, facing);
    }

    private static boolean isEmpty(ServerRackBlockEntity rack, RackLayout.Spot spot) {
        return switch (spot.kind()) {
            case SERVER -> rack.server(spot.shelf()) == null;
            case HUB -> rack.hub().isEmpty();
            case SCREEN -> rack.kvm().isEmpty();
        };
    }

    static Component label(ServerRackBlockEntity rack, BlockHitResult hit) {
        RackLayout.Spot spot = RackLayout.at(rack.getBlockState(), rack.getBlockPos(), hit);
        if (spot == null) {
            return null;
        }
        if (isEmpty(rack, spot)) {
            return Component.translatable("gui.tactcraft.rack_" + spot.kind().name().toLowerCase(java.util.Locale.ROOT), spot.shelf() + 1);
        }
        return switch (spot.kind()) {
            case SERVER -> {
                RackServer server = rack.server(spot.shelf());
                CaseFront part = RackLayout.frontAt(spot, server);
                int place = RackLayout.placeAt(spot, server);
                Component name = part != null ? Component.translatable(CaseHighlight.key(part, server)) : place >= 0 ? CaseHighlight.port(server, place) : null;
                Component number = Component.translatable("gui.tactcraft.rack_number", spot.shelf() + 1);
                yield name == null ? number : Component.empty().append(number).append(": ").append(name);
            }
            case HUB -> {
                int socket = rack.hubSocketAt(spot);
                yield socket < 0 ? rack.hub().getHoverName() : socket == rack.bnc() ? Component.literal("BNC")
                        : Component.translatable("gui.tactcraft.rack_socket", socket + 1);
            }
            case SCREEN -> spot.isFront() ? Component.translatable("gui.tactcraft.rack_select", RackLayout.selectAt(spot) + 1) : rack.kvm().getHoverName();
        };
    }
}
