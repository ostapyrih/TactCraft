package tactcraft.mod.network;

import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.pocket.Pockets;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import tactcraft.mod.tv.TvRemoteItem;
import tactcraft.mod.Registry;
import tactcraft.mod.archive.Publishing;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.Desk;
import tactcraft.mod.block.TerminalBlockEntity;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.computer.Seats;
import tactcraft.mod.mobile.Mobiles;
import tactcraft.mod.radio.AnalyzerBlockEntity;
import tactcraft.mod.radio.TunableRadio;
import tactcraft.mod.walkie.WalkieItem;

public final class Network {
    private Network() { }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("18");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC,
                (payload, context) -> ClientAccess.receiveScreen(payload));
        registrar.playToClient(SoundPayload.TYPE, SoundPayload.CODEC,
                (payload, context) -> ClientAccess.receiveSound(payload));
        registrar.playToClient(CardSoundPayload.TYPE, CardSoundPayload.CODEC, (payload, context) -> ClientAccess.receiveCardSound(payload));
        registrar.playToClient(HandsetPayload.TYPE, HandsetPayload.CODEC,
                (payload, context) -> ClientAccess.receiveHandset(payload));
        registrar.playToClient(ModemSoundPayload.TYPE, ModemSoundPayload.CODEC,
                (payload, context) -> ClientAccess.receiveModemSound(payload));
        registrar.playToClient(RadioPayload.TYPE, RadioPayload.CODEC, (payload, context) -> ClientAccess.receiveRadio(payload));
        registrar.playToClient(StationPayload.TYPE, StationPayload.CODEC, (payload, context) -> ClientAccess.receiveStation(payload));
        registrar.playToClient(SpectrumPayload.TYPE, SpectrumPayload.CODEC, (payload, context) -> ClientAccess.receiveSpectrum(payload));
        registrar.playToClient(MobilePayload.TYPE, MobilePayload.CODEC, (payload, context) -> payload.remember());
        registrar.playToClient(RepoTaskPayload.TYPE, RepoTaskPayload.CODEC, (payload, context) -> ClientAccess.receiveRepoTask(payload));
        registrar.playToClient(ConsolePayloads.Start.TYPE, ConsolePayloads.Start.CODEC, (payload, context) -> ClientAccess.receiveConsole(payload));
        registrar.playToClient(ConsolePayloads.Tick.TYPE, ConsolePayloads.Tick.CODEC, (payload, context) -> ClientAccess.receiveConsole(payload));
        registrar.playToClient(ConsolePayloads.Stop.TYPE, ConsolePayloads.Stop.CODEC, (payload, context) -> ClientAccess.receiveConsole(payload));
        registrar.playToClient(ConsolePayloads.Play.TYPE, ConsolePayloads.Play.CODEC, (payload, context) -> ClientAccess.openConsole(payload.pos(), payload.gamepad()));
        registrar.playBidirectional(ConsolePayloads.RomFile.TYPE, ConsolePayloads.RomFile.CODEC, (payload, context) -> {
            if (context.flow().isClientbound()) {
                ClientAccess.receiveConsole(payload);
            } else if (console(context.player(), payload.pos()) instanceof ConsoleBlockEntity console) {
                console.sendRom((ServerPlayer) context.player(), payload.romId());
            }
        });
        registrar.playToServer(ConsolePayloads.State.TYPE, ConsolePayloads.State.CODEC, (payload, context) -> {
            if (ConsolePayloads.State.fits(payload.state()) && console(context.player(), payload.pos()) instanceof ConsoleBlockEntity console) {
                console.receiveState(context.player(), payload);
            }
        });
        registrar.playToServer(ConsolePayloads.Buttons.TYPE, ConsolePayloads.Buttons.CODEC, (payload, context) -> {
            if (console(context.player(), payload.pos()) instanceof ConsoleBlockEntity console) {
                console.press(context.player(), payload.buttons(), payload.held());
            }
        });
        registrar.playToClient(PrintedPicturePayload.TYPE, PrintedPicturePayload.CODEC, (payload, context) -> ClientAccess.receivePicture(payload));
        registrar.playToClient(PocketPayloads.Open.TYPE, PocketPayloads.Open.CODEC, (payload, context) -> ClientAccess.receivePocket(payload));
        registrar.playToClient(PocketPayloads.Change.TYPE, PocketPayloads.Change.CODEC, (payload, context) -> ClientAccess.receivePocket(payload));
        registrar.playToClient(PocketPayloads.Pair.TYPE, PocketPayloads.Pair.CODEC, (payload, context) -> ClientAccess.receivePocket(payload));
        registrar.playToClient(PocketPayloads.Tick.TYPE, PocketPayloads.Tick.CODEC, (payload, context) -> ClientAccess.receivePocket(payload));
        registrar.playToClient(PocketPayloads.Cable.TYPE, PocketPayloads.Cable.CODEC, (payload, context) -> ClientAccess.receivePocket(payload));
        registrar.playBidirectional(PocketPayloads.RomFile.TYPE, PocketPayloads.RomFile.CODEC, (payload, context) -> {
            if (context.flow().isClientbound()) {
                ClientAccess.receivePocket(payload);
            } else {
                Pockets.sendRom((ServerPlayer) context.player(), payload.romId());
            }
        });
        registrar.playToServer(PocketPayloads.Save.TYPE, PocketPayloads.Save.CODEC, (payload, context) -> Pockets.receive((ServerPlayer) context.player(), payload));
        registrar.playToServer(PocketPayloads.Buttons.TYPE, PocketPayloads.Buttons.CODEC,
                (payload, context) -> Pockets.buttons((ServerPlayer) context.player(), payload.buttons()));
        registrar.playToServer(PocketPayloads.Press.TYPE, PocketPayloads.Press.CODEC, (payload, context) -> Pockets.press((ServerPlayer) context.player(), payload));
        registrar.playToServer(RepoAnswerPayload.TYPE, RepoAnswerPayload.CODEC,
                (payload, context) -> Publishing.INSTANCE.answer((ServerPlayer) context.player(), payload));
        registrar.playToServer(MobileActionPayload.TYPE, MobileActionPayload.CODEC, (payload, context) -> Mobiles.act(context.player(), payload));
        registrar.playToServer(StationTunePayload.TYPE, StationTunePayload.CODEC, (payload, context) -> {
            if (reach(payload.pos(), context) instanceof TunableRadio radio) {
                radio.tune(payload.band(), payload.settings());
            }
        });
        registrar.playToServer(ScanPayload.TYPE, ScanPayload.CODEC, (payload, context) -> {
            if (reach(payload.pos(), context) instanceof AnalyzerBlockEntity analyzer) {
                analyzer.tune(payload.middle(), payload.span());
                if (!Double.isNaN(payload.listening())) {
                    analyzer.listen(payload.listening());
                }
            }
        });
        registrar.playToServer(TunePayload.TYPE, TunePayload.CODEC, (payload, context) -> {
            ItemStack stack = context.player().getItemInHand(payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            if (stack.getItem() instanceof WalkieItem walkie && !context.player().isSpectator()) {
                stack.set(Registry.WALKIE.get(), payload.settings().within(walkie.band()));
            }
        });
        registrar.playToServer(TvKeyPayload.TYPE, TvKeyPayload.CODEC, (payload, context) -> {
            ItemStack stack = context.player().getItemInHand(payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            if (stack.getItem() instanceof TvRemoteItem remote && !context.player().isSpectator()) {
                remote.press(context.player(), stack, payload.key());
            }
        });
        registrar.playToServer(KeyPayload.TYPE, KeyPayload.CODEC, (payload, context) ->
                withDesk(payload.pos(), context, desk -> desk.key(payload.scanCode() & 0xFF)));
        registrar.playToServer(PastePayload.TYPE, PastePayload.CODEC, (payload, context) ->
                withDesk(payload.pos(), context, desk -> desk.paste(payload.text())));
        registrar.playToServer(MousePayload.TYPE, MousePayload.CODEC, (payload, context) ->
                withComputer(payload.pos(), context, computer -> computer.mouse(Math.clamp(payload.x(), -MousePayload.LIMIT, MousePayload.LIMIT),
                        Math.clamp(payload.y(), -MousePayload.LIMIT, MousePayload.LIMIT), payload.buttons() & 3)));
        registrar.playToServer(PenPayload.TYPE, PenPayload.CODEC, (payload, context) -> withComputer(payload.pos(), context, computer -> {
            if (computer instanceof tactcraft.mod.palmtop.PalmtopBlockEntity palmtop) {
                palmtop.pen(payload.x(), payload.y(), payload.down());
            }
        }));
        registrar.playToServer(SeatPayload.TYPE, SeatPayload.CODEC, (payload, context) -> {
            if (payload.seated()) {
                withComputer(payload.pos(), context, computer -> Seats.sit((ServerPlayer) context.player(), computer));
            } else {
                Seats.leave(context.player().getUUID());
            }
        });
        registrar.playToServer(ButtonPayload.TYPE, ButtonPayload.CODEC, (payload, context) ->
                withDesk(payload.pos(), context, desk -> {
                    switch (payload.button()) {
                        case POWER -> desk.togglePower(context.player());
                        case RESET -> {
                            if (desk instanceof ComputerHost computer) {
                                computer.reset();
                            }
                        }
                        case EJECT_CARD -> {
                            if (desk instanceof ComputerHost computer) {
                                computer.ejectCard(context.player());
                            }
                        }
                        case SPEED -> {
                            if (desk instanceof TerminalBlockEntity terminal) {
                                terminal.nextSpeed();
                            }
                        }
                    }
                }));
    }

    /** The block entity that a player can reach, or null. */
    private static BlockEntity reach(BlockPos pos, IPayloadContext context) {
        Player player = context.player();
        return !player.isSpectator() && player.canInteractWithBlock(pos, 1) ? player.level().getBlockEntity(pos) : null;
    }

    private static void withComputer(BlockPos pos, IPayloadContext context, Consumer<ComputerHost> action) {
        withDesk(pos, context, desk -> {
            if (desk instanceof ComputerHost computer) {
                action.accept(computer);
            }
        });
    }

    private static void withDesk(BlockPos pos, IPayloadContext context, Consumer<Desk> action) {
        Player player = context.player();
        // The distance check comes first: it keeps clients from loading chunks.
        if (!player.isSpectator() && Cables.canReach(player, pos) && player.level().getBlockEntity(pos) instanceof Desk desk) {
            action.accept(desk);
        }
    }

    private static ConsoleBlockEntity console(Player player, BlockPos pos) {
        return player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof ConsoleBlockEntity console ? console : null;
    }
}
