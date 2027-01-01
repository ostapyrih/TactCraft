package tactcraft.mod.client;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.mod.network.MobilePayload;

public final class ClientSetup {
    private ClientSetup() { }

    public static void register(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerBlockEntityRenderer(Registry.MONITOR_ENTITY.get(), context -> new PresentOnly<>(new MonitorRenderer()));
            event.registerBlockEntityRenderer(Registry.TV_ENTITY.get(), context -> new PresentOnly<>(new TvRenderer()));
            event.registerBlockEntityRenderer(Registry.CONSOLE_ENTITY.get(), context -> new PresentOnly<>(new ConsoleRenderer()));
            event.registerBlockEntityRenderer(Registry.SPEAKERS_ENTITY.get(), context -> new PresentOnly<>(new SpeakersRenderer()));
            event.registerBlockEntityRenderer(Registry.KEYBOARD_ENTITY.get(), context -> new PresentOnly<>(new CableRenderer<>()));
            event.registerBlockEntityRenderer(Registry.MOUSE_ENTITY.get(), context -> new PresentOnly<>(new CableRenderer<>()));
            event.registerBlockEntityRenderer(Registry.KVM_ENTITY.get(), context -> new PresentOnly<>(new KvmRenderer()));
            event.registerBlockEntityRenderer(Registry.SERVER_RACK_ENTITY.get(), context -> new PresentOnly<>(new RackRenderer()));
            event.registerBlockEntityRenderer(Registry.TERMINAL_ENTITY.get(), context -> new PresentOnly<>(new TerminalRenderer()));
            event.registerBlockEntityRenderer(Registry.ENDER_ARCHIVE_ENTITY.get(), context -> new PresentOnly<>(new ArchiveRenderer()));
            event.registerBlockEntityRenderer(Registry.RADIO_MODEM_ENTITY.get(), context -> new PresentOnly<>(new RadioDeviceRenderer<>()));
            event.registerBlockEntityRenderer(Registry.BASE_STATION_ENTITY.get(), context -> new PresentOnly<>(new RadioDeviceRenderer<>()));
            event.registerBlockEntityRenderer(Registry.REPEATER_ENTITY.get(), context -> new PresentOnly<>(new RadioDeviceRenderer<>()));
            event.registerBlockEntityRenderer(Registry.JAMMER_ENTITY.get(), context -> new PresentOnly<>(new RadioDeviceRenderer<>()));
            event.registerBlockEntityRenderer(Registry.ANALYZER_ENTITY.get(), context -> new PresentOnly<>(new AnalyzerRenderer()));
            event.registerBlockEntityRenderer(Registry.PHONE_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.EXCHANGE_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.WIRE_POINT_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.TOWER_ENTITY.get(), context -> new PresentOnly<>(new TowerRenderer()));
            event.registerBlockEntityRenderer(Registry.MOBILE_SWITCH_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.HOME_REGISTER_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.DISH_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.HUB_ENTITY.get(), context -> new PresentOnly<>(new NetworkRenderer()));
            event.registerBlockEntityRenderer(Registry.PHONE_MODEM_ENTITY.get(), context -> new PresentOnly<>(new WireRenderer<>()));
            event.registerBlockEntityRenderer(Registry.CHARGER_ENTITY.get(), context -> new PresentOnly<>(new ChargerRenderer(context)));
            event.registerBlockEntityRenderer(Registry.PALMTOP_ENTITY.get(), context -> new PresentOnly<>(new PalmtopRenderer()));
            event.registerBlockEntityRenderer(Registry.PC_CASE_ENTITY.get(), context -> new PresentOnly<>(new CaseRenderer()));
        });
        bus.addListener(PartModels::register);
        bus.addListener(Crt::register);
        bus.addListener(Stickers::wrap);
        bus.addListener(Stickers::register);
        bus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            WalkieHud.registerModels();
            MobileHud.registerModels();
        }));
        bus.addListener((RegisterGuiLayersEvent event) -> {
            event.registerAbove(VanillaGuiLayers.CROSSHAIR, TactCraft.id("case_front"), CaseHighlight::name);
            event.registerAbove(VanillaGuiLayers.CROSSHAIR, TactCraft.id("telephone"), PhoneHighlight::name);
            event.registerAbove(VanillaGuiLayers.HOTBAR, TactCraft.id("walkie"), WalkieHud::draw);
            event.registerAbove(VanillaGuiLayers.HOTBAR, TactCraft.id("mobile"), MobileHud::draw);
        });
        NeoForge.EVENT_BUS.addListener(CaseHighlight::outline);
        NeoForge.EVENT_BUS.addListener(LinkCables::render);
        NeoForge.EVENT_BUS.addListener(SocketRenderer::render);
        NeoForge.EVENT_BUS.addListener(PhoneHighlight::outline);
        bus.addListener((RegisterMenuScreensEvent event) -> event.register(Registry.CASE_MENU.get(), CaseScreen::new));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                RemoteScreens.clear();
                RemoteSounds.clear();
                CardSounds.clear();
                ConsoleGames.clear();
                PocketGame.clear();
                ModemSound.clear();
                WalkieSound.clear();
                Spectra.clear();
                MobilePayload.forget();
                HandsetSound.receive(HandsetPayload.DOWN);
            }
        });
        bus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) resources -> RemoteSounds.reload()));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            RemoteSounds.tick(CardSounds.tick());
            WalkieSound.tick();
            ConsoleGames.tick();
            Stickers.tick();
        });
    }
}
