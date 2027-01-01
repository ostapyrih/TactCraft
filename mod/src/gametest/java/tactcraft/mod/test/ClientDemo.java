package tactcraft.mod.test;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.Wire;
import tactcraft.mod.telephone.WirePoint;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.client.ClientAccess;

/** Plays through the first minutes with a computer and takes screenshots. Start with gradle :mod:runDemo. */
@EventBusSubscriber(modid = TactCraft.ID, value = Dist.CLIENT)
public final class ClientDemo {
    /** What to show: "all", or only "phones". */
    private static final String SHOW = System.getProperty("tactcraft.demo", "");
    private static final boolean ENABLED = !SHOW.isEmpty();
    private static final BlockPos MONO = new BlockPos(0, -60, 0), COLOUR = new BlockPos(3, -60, 0);
    /** The second launch only checks that the computers continue where they were. */
    private static boolean resumed;
    private static int step;
    private static int wait;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || wait-- > 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        switch (step) {
            case 0 -> when(mc.screen instanceof TitleScreen, 20, () -> {
                resumed = mc.getLevelSource().levelExists("demo");
                if (resumed) {
                    mc.createWorldOpenFlows().openWorld("demo", () -> { });
                } else {
                    createWorld(mc);
                }
            });
            case 1 -> when(mc.player != null && mc.screen == null, 40, () -> {
                if (resumed) {
                    ClientAccess.openTerminal(COLOUR);
                    step = 7;  // continue with step 8
                } else if (SHOW.startsWith("break_")) {
                    server(level -> {
                        switch (SHOW.substring(6)) {
                            case "phones" -> buildPhones(level);
                            case "printer" -> {
                                buildPhones(level);
                                buildPrinter(level);
                            }
                            case "network" -> buildNetwork(level);
                            case "mobile" -> buildMobile(level);
                            case "stations" -> buildStations(level);
                            case "eras" -> buildEras(level);
                            case "palmtop" -> buildPalmtop(level);
                            case "drives" -> buildDrives(level);
                            case "servers" -> buildServers(level);
                            default -> build(level);
                        }
                    });
                    step = 1099;
                } else if (SHOW.equals("phones")) {
                    server(ClientDemo::buildPhones);
                    step = 99;
                } else if (SHOW.equals("walkies")) {
                    server(ClientDemo::buildWalkies);
                    step = 199;
                } else if (SHOW.equals("icons")) {
                    step = 399;
                } else if (SHOW.equals("logo")) {
                    mc.options.hideGui = true;
                    mc.options.fov().set(30);
                    server(ClientDemo::buildLogo);
                    step = 499;
                } else if (SHOW.equals("network")) {
                    server(ClientDemo::buildNetwork);
                    step = 599;
                } else if (SHOW.equals("mobile")) {
                    server(ClientDemo::buildMobile);
                    step = 699;
                } else if (SHOW.equals("sockets")) {
                    server(level -> TestComputer.build(level, SERVERS.above(), Direction.NORTH, tactcraft.mod.computer.CaseType.TOWER));
                    step = 1499;
                } else if (SHOW.startsWith("steps")) {
                    step = 1599;
                } else if (SHOW.equals("archive")) {
                    server(ClientDemo::buildArchive);
                    step = 1399;
                } else if (SHOW.equals("foreign")) {
                    server(ClientDemo::buildForeign);
                    step = 1699;
                } else if (SHOW.equals("rack")) {
                    server(ClientDemo::buildRack);
                    step = 1299;
                } else if (SHOW.equals("servers")) {
                    server(ClientDemo::buildServers);
                    step = 1199;
                } else if (SHOW.equals("drives")) {
                    server(ClientDemo::buildDrives);
                    step = 909;
                } else if (SHOW.equals("palmtop")) {
                    server(ClientDemo::buildPalmtop);
                    step = 899;
                } else if (SHOW.equals("eras")) {
                    server(ClientDemo::buildEras);
                    step = 999;
                } else if (SHOW.equals("stations")) {
                    server(ClientDemo::buildStations);
                    step = 299;
                } else {
                    server(ClientDemo::build);
                }
            });
            case 1700 -> when(true, 60, () -> {
                mc.options.hideGui = true;
                mc.options.fov().set(60);
                server(level -> at(level, SERVERS.getX() - 1.5, -60.3, SERVERS.getZ() + 4, 180, 15));
            });
            case 1701 -> when(true, 60, () -> {
                shoot("foreign");
                mc.stop();
            });
            case 1600 -> wait = StepsDemo.next(SHOW);
            // The cross-hair on each socket and card at the back
            case 1500, 1501, 1502, 1503, 1504, 1505, 1506, 1507, 1508, 1509, 1510 -> when(true, 30, () -> {
                int place = step - 1500;
                if (place > 0) {
                    shoot("socket_" + (place - 1));
                }
                server(level -> {
                    var at = tactcraft.mod.block.CaseBack.socket(level.getBlockState(SERVERS.above()), place)
                            .add(SERVERS.getX(), SERVERS.getY() + 1, SERVERS.getZ());
                    // 0.4 pixels behind the wall is its middle
                    at(level, at.x, SERVERS.getY(), at.z + 3, 180, (float) Math.toDegrees(Math.atan2(SERVERS.getY() + 1.62 - at.y, 3 + 0.4 / 16)));
                });
            });
            case 1511 -> when(true, 30, () -> {
                shoot("socket_10");
                mc.stop();
            });
            case 1400 -> when(true, 60, () -> {
                mc.options.hideGui = true;
                mc.options.fov().set(60);
                server(level -> ((tactcraft.mod.block.TerminalBlockEntity) level.getBlockEntity(SERVERS.west(2))).paste("\n"));
            });
            case 1401 -> when(true, 80, () -> server(level -> ((tactcraft.mod.block.TerminalBlockEntity) level.getBlockEntity(SERVERS.west(2))).paste("info snake\n")));
            case 1402 -> when(true, 80, () -> {
                shoot("archive");
                server(level -> at(level, SERVERS.getX() - 0.5, -60.6, SERVERS.getZ() + 3.2, 180, 15));
            });
            case 1403 -> when(true, 20, () -> {
                shoot("archive_back");
                mc.options.hideGui = false;
                ClientAccess.openTerminal(SERVERS.west(2));
            });
            case 1404 -> when(true, 30, () -> {
                shoot("archive_screen");
                fakeGitHub();
                java.util.Map<String, byte[]> files = new java.util.TreeMap<>();
                for (int i = 0; i < 9; i++) {
                    files.put(i == 0 ? "SNAKE.COM" : "LEVEL" + i + ".DAT", new byte[i == 0 ? 300_000 : 900]);
                }
                askRepo(new tactcraft.archive.Publisher.Commit("Ivan/snake", "0".repeat(40), "Faster snakes", files, java.util.List.of("OLD.TXT")));
            });
            case 1405 -> when(true, 20, () -> {
                shoot("repo_commit");
                clickFirst(mc);  // there is no key yet, so the server gets a no
            });
            case 1406 -> when(true, 20, () -> {
                if (!repoAnswer.equals("Log in first: REPO LOGIN") || mc.screen == null || mc.screen.getClass().getSimpleName().equals("RepoScreen")) {
                    throw new IllegalStateException(repoAnswer + " " + mc.screen);
                }
                askRepo(new tactcraft.archive.Publisher.Login());
            });
            case 1407 -> when(true, 20, () -> {
                shoot("repo_login");
                clickFirst(mc);
            });
            case 1408 -> when(true, 20, () -> {
                shoot("repo_code");
                // The command at the computer ends
                server(level -> repoTask.cancel(true));
            });
            case 1409 -> when(true, 20, () -> {
                shoot("repo_over");
                if (!mc.screen.getClass().getSimpleName().equals("TerminalScreen")) {
                    throw new IllegalStateException("still there: " + mc.screen);
                }
                mc.stop();
            });
            case 1300 -> when(true, 60, () -> {
                mc.options.hideGui = true;
                mc.options.fov().set(60);
                server(level -> {
                    ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
                    for (int i = 0; i < 3; i++) {
                        ((tactcraft.mod.block.ServerRackBlockEntity) level.getBlockEntity(SERVERS)).server(i).togglePower(player);
                    }
                    level.getBlockEntity(SERVERS.west(2), Registry.MONITOR_ENTITY.get());
                });
            });
            case 1301 -> when(true, 200, () -> {
                shoot("rack");
                server(level -> at(level, 0.5, -60.4, 0.6, 0, 8));
            });
            case 1302 -> when(true, 20, () -> {
                shoot("rack_front");
                server(level -> at(level, 0.3, -59.6, 5.6, 180, 20));
            });
            case 1303 -> when(true, 20, () -> {
                shoot("rack_back");
                mc.options.hideGui = false;
                server(level -> at(level, 0.5, -60.6, 4.2, 180, 5));
            });
            case 1304 -> when(true, 20, () -> {
                shoot("rack_ports");
                ClientAccess.openTerminal(SERVERS);
            });
            case 1305 -> when(true, 30, () -> {
                shoot("rack_screen");
                mc.stop();
            });
            case 1200 -> when(true, 40, () -> {
                mc.options.hideGui = true;
                mc.options.fov().set(60);
                server(level -> {
                    for (int x : new int[] {-3, 0, 4}) {
                        computer(level, SERVERS.east(x)).togglePower(level.getServer().getPlayerList().getPlayers().getFirst());
                    }
                });
            });
            case 1201 -> when(true, 300, () -> server(level -> {
                ComputerTests.type(computer(level, SERVERS.east(4)), 0x01, 0x81);
            }));
            case 1202 -> when(true, 200, () -> server(level -> ComputerTests.type(computer(level, SERVERS.east(4)), "\r\rb:remote\r")));
            case 1203 -> when(true, 80, () -> {
                shoot("servers");
                server(level -> at(level, 0.6, -60.2, 0.2, 0, 25));
            });
            case 1204 -> when(true, 20, () -> {
                shoot("server_front");
                server(level -> at(level, -1.5, -59.8, 0.1, 0, 35));
            });
            case 1205 -> when(true, 20, () -> {
                shoot("switch_box");
                server(level -> at(level, 0.5, -59.2, 5.6, 170, 35));
            });
            case 1206 -> when(true, 20, () -> {
                shoot("servers_back");
                mc.options.fov().set(30);
                server(level -> at(level, 4.5, -59.9, 5.6, 180, 27));
            });
            case 1207 -> when(true, 20, () -> {
                shoot("com_card");
                mc.options.hideGui = false;
                ClientAccess.openTerminal(SERVERS.east(6));
            });
            case 1208 -> when(true, 20, () -> shoot("terminal_screen"));
            case 1209 -> when(true, 1, () -> ClientAccess.openTerminal(SERVERS.east(4)));
            case 1210 -> when(true, 20, () -> shoot("terminal_computer"));
            case 1211 -> when(true, 1, mc::stop);
            case 1100 -> when(true, 60, () -> {
                server(ClientDemo::switchOnAll);
                mc.options.renderDistance().set(6);
            });
            case 1101 -> when(true, 100, () -> server(level -> toBreak = devices(level)));
            case 1102 -> when(true, 4, () -> {
                shoot("break");
                server(ClientDemo::breakNext);
            });
            case 1103 -> when(true, 3, () -> {
                if (toBreak == null || !toBreak.isEmpty()) {
                    server(ClientDemo::breakNext);
                    step = 1102;
                } else {
                    System.out.println("BROKEN: everything, and the game still runs");
                }
            });
            case 1104 -> when(true, 20, mc::stop);
            case 2 -> when(true, 60, () -> server(ClientDemo::switchOn));
            case 3 -> when(true, 5, () -> server(level -> {
                mc.execute(() -> shoot("world"));
                level.getServer().getPlayerList().getPlayers().getFirst().openMenu(computer(level, MONO), MONO);
            }));
            case 4 -> when(true, 20, () -> shoot("case"));
            case 5 -> when(true, 10, () -> server(level -> {
                BlockPos bare = MONO.above(-1).north(2);
                level.setBlockAndUpdate(bare, Registry.PC_CASE_XT.get().defaultBlockState());
                ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
                PcCaseBlockEntity computer = (PcCaseBlockEntity) level.getBlockEntity(bare);
                player.openMenu(computer, bare);
                TestComputer.put(computer, 0, Registry.MOTHERBOARD_XT);
                TestComputer.put(computer, 12, Registry.FLOPPY_DRIVE_360K);
                TestComputer.put(computer, 15, Registry.PSU_XT_63W);
                player.containerMenu.setCarried(Registry.CARD_CGA.toStack());
            }));
            case 6 -> when(true, 10, () -> shoot("bare"));
            case 7 -> when(true, 5, () -> {
                mc.player.closeContainer();
                ClientAccess.openTerminal(COLOUR);
            });
            case 8 -> when(true, 500, () -> {
                if (resumed) {  // answer the installer's question through the real keyboard path
                    mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    mc.screen.keyReleased(GLFW.GLFW_KEY_ENTER, 0, 0);
                }
            });
            case 9 -> when(true, 5, () -> shoot(resumed ? "resumed" : "terminal"));
            case 10 -> when(true, 20, () -> ClientAccess.openTerminal(MONO));
            case 11 -> when(true, 5, () -> shoot("mono"));
            case 12 -> when(true, 30, () -> {
                mc.setScreen(null);
                mc.options.hideGui = true;
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                        .teleportTo(level, 2, -60, -1.9, 0, 22));
            });
            case 13 -> when(true, 20, () -> shoot("later"));
            case 14 -> when(true, 20, () -> {
                mc.options.hideGui = false;
                server(level -> {
                    TestComputer.put(computer(level, COLOUR), 13, Registry.FLOPPY_DRIVE_360K);
                    level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 3.46, -60, -1.5, 0, 45.5F);
                });
            });
            case 15 -> when(true, 5, () -> shoot("front"));
            case 16 -> when(true, 20, () -> server(level -> computer(level, COLOUR).parts().eject(0)));
            case 17 -> when(true, 5, () -> shoot("ejected"));
            case 18 -> when(true, 20, () -> server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                    .teleportTo(level, 3.75, -60, 2.1, 180, 58)));
            case 19 -> when(true, 20, () -> shoot("back"));
            case 20 -> when(true, 20, () -> {
                mc.options.hideGui = true;
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                        .teleportTo(level, -1.5, -58, 10.5, 178, 3));
            });
            case 21 -> when(true, 20, () -> shoot("radio"));
            case 22 -> when(true, 20, () -> server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                    .teleportTo(level, 5.6, -60, 0.2, 75, 35)));
            case 23 -> when(true, 20, () -> {
                shoot("side");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                        .teleportTo(level, -1.0, -60, 3.4, 125, 38));
            });
            case 24 -> when(true, 20, () -> {
                shoot("modem");
                mc.options.fov().set(30);
                mc.options.hideGui = false;
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst()
                        .teleportTo(level, 0.1, -60, 3.0, 180, 35F));
            });
            case 25 -> when(true, 20, () -> shoot("ports"));
            case 26 -> when(true, 40, () -> {
                mc.options.fov().set(70);
                mc.options.hideGui = true;
                server(level -> {
                    BlockPos shop = MONO.north(12);
                    level.setBlockAndUpdate(shop, Registry.SOFTWARE_COUNTER.get().defaultBlockState());
                    var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                    villager.setVillagerData(villager.getVillagerData().setProfession(Registry.PROGRAMMER.get()));
                    villager.moveTo(shop.getX() + 1.7, shop.getY(), shop.getZ() + 0.5, 180, 0);
                    villager.setYHeadRot(180);
                    villager.setYBodyRot(180);
                    villager.setNoAi(true);
                    level.addFreshEntity(villager);
                    level.getServer().getPlayerList().getPlayers().getFirst()
                            .teleportTo(level, shop.getX() + 1.2, shop.getY(), shop.getZ() - 2.2, 0, 15);
                });
            });
            case 27 -> when(true, 5, () -> {
                shoot("programmer");
                mc.level.entitiesForRendering().forEach(e -> {
                    if (e instanceof net.minecraft.world.entity.npc.Villager) {
                        mc.gameMode.interact(mc.player, e, net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                });
            });
            case 28 -> when(mc.screen != null, 10, () -> { });
            case 29 -> when(true, 10, () -> shoot("trade"));
            case 100 -> when(true, 60, () -> server(level -> {
                computer(level, MONO).togglePower(level.getServer().getPlayerList().getPlayers().getFirst());
                stand(level, -0.6, -0.3, -1.6, -5, 25);
            }));
            case 101 -> when(true, 200, () -> {
                shoot("exchange");
                server(level -> stand(level, -1.2, 0.2, 2.3, 200, 32));
            });
            case 102 -> when(true, 10, () -> {
                shoot("exchange_back");
                server(level -> stand(level, -2.9, 0.8, -0.8, 0, 0));
            });
            case 103 -> when(true, 10, () -> {
                look(PHONE, new net.minecraft.world.phys.Vec3(0.5, 0.35, 0.5));
                use(mc);
            });
            case 900 -> when(shows(mc, PALMTOP, "C:\\>"), 20, () -> server(level -> {
                ComputerTests.type(palmtop(level), "term\r");
            }));
            case 901 -> when(shows(mc, PALMTOP, "Esc quits"), 40, () -> {
                mc.options.hideGui = true;
                server(level -> ComputerTests.type(palmtop(level), "ati\r"));
            });
            case 902 -> when(true, 60, () -> shoot("palmtop"));
            case 903 -> when(true, 10, () -> server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 4.9, -60.1, 0.9, -8, 28)));
            case 904 -> when(true, 40, () -> shoot("cabinet"));
            case 905 -> when(true, 10, () -> {
                mc.options.hideGui = false;
                ClientAccess.openTerminal(PALMTOP);
            });
            case 906 -> when(true, 30, () -> {
                shoot("palmtop_screen");
                server(level -> ComputerTests.type(palmtop(level), 0x01, 0x81));
            });
            case 907 -> when(true, 30, () -> {
                mc.keyboardHandler.setClipboard("cls\necho Pasted from outside: \u201CHello\u201D \u0407\n");
                long window = mc.getWindow().getWindow();
                for (int[] key : new int[][] {{GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_PRESS}, {GLFW.GLFW_KEY_V, GLFW.GLFW_PRESS},
                        {GLFW.GLFW_KEY_V, GLFW.GLFW_REPEAT}, {GLFW.GLFW_KEY_V, GLFW.GLFW_RELEASE}, {GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_RELEASE}}) {
                    mc.keyboardHandler.keyPress(window, key[0], 0, key[1], GLFW.GLFW_MOD_CONTROL);
                }
            });
            case 908 -> when(true, 1, () -> shoot("palmtop_ctrl_v"));
            case 909 -> when(true, 1, mc::stop);
            case 910 -> when(true, 200, () -> {
                mc.options.hideGui = true;
                server(level -> ComputerTests.type(palmtop(level), "dir d:/w\r"));
            });
            case 911 -> when(true, 60, () -> shoot("drives"));
            case 912 -> when(true, 1, () -> {
                mc.options.hideGui = false;
                // From the left, at the card that sticks out.
                server(level -> {
                    double x = PALMTOP.getX() - 0.8, z = PALMTOP.getZ() + 0.58;
                    at(level, x, PALMTOP.getY() - 0.6, z, -90, (float) Math.toDegrees(Math.atan2(1.62 - 0.6 - 0.05, 0.84)));
                });
            });
            case 913 -> when(true, 30, () -> shoot("drives_card"));
            case 914 -> when(true, 1, () -> {
                mc.options.hideGui = false;
                server(level -> {
                    computer(level, READER_PC).togglePower(level.getServer().getPlayerList().getPlayers().getFirst());
                    at(level, 4.4, -60.0, 4.0, 180, 53);
                });
            });
            case 915 -> when(true, 60, () -> shoot("drives_reader"));
            case 916 -> when(true, 1, () -> server(level -> at(level, 4.79, -60.0, 1.0, 0, 47)));
            case 917 -> when(true, 30, () -> shoot("drives_monitor"));
            case 918 -> when(true, 1, () -> server(level -> at(level, 4.85, -60.0, 0.9, 0, 54)));
            case 919 -> when(true, 30, () -> shoot("drives_reset"));
            case 920 -> when(true, 1, () -> server(level -> at(level, 7.74, -60.0, 1.0, 0, 54.7F)));
            case 921 -> when(true, 30, () -> shoot("drives_analyzer"));
            case 922 -> when(true, 1, () -> server(level -> at(level, 12.4, -60.0, 4.1, 180, 45)));
            case 923 -> when(true, 30, () -> shoot("wavelan_close"));
            case 924 -> when(true, 1, () -> server(level -> at(level, 9.5, -59.0, 5.5, 215, 20)));
            case 925 -> when(true, 30, () -> shoot("wavelan"));
            case 926 -> when(true, 1, () -> server(level -> {
                at(level, PALMTOP.getX() + 0.5, PALMTOP.getY() - 0.5, PALMTOP.getZ() - 0.9, 0, 40);
                ComputerTests.type(palmtop(level), "cls\rbattery\r");
                level.getServer().getPlayerList().getPlayers().getFirst().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                        TestPower.cells(Registry.PORTABLE_DRIVE_ITEM.toStack(), "nimh", 0.8));
            }));
            case 927 -> when(true, 40, () -> ClientAccess.openTerminal(PALMTOP));
            case 928 -> when(true, 40, () -> shoot("battery"));
            case 929 -> when(true, 1, () -> {
                mc.setScreen(null);
                mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
            });
            case 930 -> when(true, 30, () -> shoot("cells"));
            case 931 -> when(true, 1, mc::stop);
            case 500 -> when(true, 60, () -> server(level -> computer(level, MONO)
                    .togglePower(level.getServer().getPlayerList().getPlayers().getFirst())));
            case 501 -> when(true, 500, () -> server(level -> stand(level, -1.35, -0.1, -3.6, -27, 13)));
            case 502 -> when(true, 30, () -> {
                shoot("logo_day");
                server(level -> stand(level, 0.5, -0.45, -4.0, 0, 7));
            });
            case 503 -> when(true, 30, () -> {
                shoot("logo_front");
                server(level -> {
                    for (int x = -4; x <= 7; x++) {
                        for (int y = 0; y < 5; y++) {
                            level.setBlockAndUpdate(MONO.offset(x, y, 2), (y == 1 || y == 2 ? net.minecraft.world.level.block.Blocks.BOOKSHELF
                                    : net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS).defaultBlockState());
                        }
                    }
                    stand(level, -1.35, -0.1, -3.6, -27, 13);
                });
            });
            case 504 -> when(true, 60, () -> {
                shoot("logo_room");
                server(level -> {
                    level.setDayTime(18000);
                    level.setBlockAndUpdate(MONO.offset(-3, 1, -2), net.minecraft.world.level.block.Blocks.SEA_LANTERN.defaultBlockState());
                });
            });
            case 505 -> when(true, 60, () -> shoot("logo_night"));
            case 506 -> when(true, 1, mc::stop);
            case 400 -> when(true, 10, () -> icons(0xFF000000));
            case 401 -> when(true, 10, () -> {
                shoot("icons_black");
                icons(0xFFFFFFFF);
            });
            case 402 -> when(true, 10, () -> shoot("icons_white"));
            case 403 -> when(true, 1, mc::stop);
            case 600 -> when(true, 60, () -> server(ClientDemo::switchOn));
            case 601 -> when(shows(mc, MONO, "Press any key") && shows(mc, COLOUR, "Press any key"), 20, () -> server(level -> {
                ComputerTests.type(computer(level, MONO), 0x01, 0x81);
                ComputerTests.type(computer(level, COLOUR), 0x01, 0x81);
            }));
            case 602 -> when(shows(mc, MONO, "A:\\>") && shows(mc, COLOUR, "A:\\>"), 20, () -> server(level -> {
                PhoneTests.startSecondDrive(computer(level, MONO), "");
                PhoneTests.startSecondDrive(computer(level, COLOUR), "");
                ComputerTests.type(computer(level, MONO), "net 1\r");
                ComputerTests.type(computer(level, COLOUR), "net 2\r");
            }));
            case 603 -> when(shows(mc, MONO, "FTPALL") && shows(mc, COLOUR, "FTPALL"), 100, () -> server(level -> {
                ComputerTests.type(computer(level, MONO), "cls\rshare\r");
                ComputerTests.type(computer(level, COLOUR), "cls\rping ");
            }));
            case 604 -> when(shows(mc, MONO, "end the server") && shows(mc, COLOUR, "ping "), 20,
                    () -> server(level -> ComputerTests.type(computer(level, COLOUR), "192.168.1.1\r")));
            case 605 -> when(shows(mc, COLOUR, "Replies received"), 20, () -> { });
            case 606 -> when(true, 40, () -> ClientAccess.openTerminal(COLOUR));
            case 607 -> when(true, 30, () -> {
                shoot("ping");
                mc.setScreen(null);
                mc.options.fov().set(30);
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 0.1, -60, 3.0, 180, 35F));
            });
            case 608 -> when(true, 20, () -> {
                shoot("coax_port");
                mc.options.fov().set(60);
                mc.options.hideGui = true;
                server(level -> stand(level, 1.4, 0.6, 2.6, 180, 38));
            });
            case 609 -> when(true, 20, () -> {
                shoot("coax");
                mc.stop();
            });
            case 700 -> when(true, 60, () -> mc.options.hideGui = true);
            case 701 -> when(true, 20, () -> {
                shoot("mobile_network");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 2.2, -58.2, 4.4, 150, 25));
            });
            case 702 -> when(true, 20, () -> {
                shoot("mobile_back");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, -3.5, -54.5, -3.5, 330, -5));
            });
            case 703 -> when(true, 20, () -> {
                shoot("mobile_tower");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 6, -60, -4.5, 0, 12));
            });
            case 704 -> when(true, 20, () -> {
                shoot("mobile_hand");
                ClientAccess.openMobile(false);
            });
            case 705 -> when(true, 100, () -> {
                shoot("mobile_off");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            });
            case 706 -> when(true, 10, () -> {
                shoot("mobile_home");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            });
            case 707 -> when(true, 10, () -> {
                shoot("mobile_menu");
                mc.screen.keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0);
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            });
            case 708 -> when(true, 10, () -> {
                shoot("mobile_texts");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            });
            case 709 -> when(true, 10, () -> {
                shoot("mobile_text");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                "Привіт! Буду за годину.".chars().forEach(c -> mc.screen.charTyped((char) c, 0));
            });
            case 710 -> when(true, 10, () -> {
                shoot("mobile_write");
                mc.stop();
            });
            case 300 -> when(true, 60, () -> { });
            case 301 -> when(true, 20, () -> {
                shoot("stations");
                ClientAccess.openAnalyzer(STATION.west(2));
            });
            case 302 -> when(true, 5, () -> {
                shoot("analyzer");
                ClientAccess.openRadio(STATION);
            });
            case 303 -> when(true, 5, () -> {
                shoot("station_panel");
                ClientAccess.openRadio(STATION.west(3));
            });
            case 304 -> when(true, 20, () -> {
                shoot("jammer_panel");
                mc.setScreen(null);
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, -1, -60, 5.4, 180, 14));
            });
            case 305 -> when(true, 1, () -> {
                shoot("stations_back");
                mc.stop();
            });
            case 200 -> when(true, 30, () -> { });
            case 201 -> when(true, 10, () -> {
                shoot("walkies");
                ClientAccess.openWalkie(false);
            });
            case 202 -> when(true, 10, () -> {
                shoot("walkie_settings");
                mc.setScreen(null);
                mc.options.keyUse.setDown(true);
            });
            case 203 -> when(true, 20, () -> shoot("walkie_talking"));
            case 204 -> when(true, 1, () -> {
                mc.options.keyUse.setDown(false);
                mc.stop();
            });
            case 104 -> when(true, 10, () -> look(PHONE, tactcraft.mod.telephone.PhoneKeys.middle(tactcraft.mod.telephone.PhoneBlock.Kind.ROTARY, Direction.NORTH, '7')));
            case 105 -> when(true, 5, () -> {
                shoot("dial");
                look(PHONE.west(), new net.minecraft.world.phys.Vec3(0.5, 0.35, 0.5));
                use(mc);
            });
            case 106 -> when(true, 10, () -> look(PHONE.west(), tactcraft.mod.telephone.PhoneKeys.middle(tactcraft.mod.telephone.PhoneBlock.Kind.DESK, Direction.NORTH, '1')));
            case 107 -> when(true, 5, () -> {
                shoot("buttons");
                use(mc);
                mc.options.hideGui = true;
                server(level -> stand(level, -1.4, 0.7, -3.6, 0, 22));
            });
            case 108 -> when(true, 20, () -> {
                shoot("telephones");
                server(level -> stand(level, 1.5, -0.4, -1.4, 0, 38));
            });
            case 109 -> when(true, 20, () -> {
                shoot("phone_modem");
                mc.options.fov().set(30);
                server(level -> stand(level, 0.9, 0.2, 2.2, 197, 47));
            });
            case 110 -> when(true, 20, () -> {
                shoot("phone_modem_back");
                mc.options.fov().set(60);
                server(level -> {
                    buildPrinter(level);
                    stand(level, -6.2, 0.4, -8.4, 0, 28);
                });
            });
            case 111 -> when(true, 20, () -> {
                shoot("printer");
                server(level -> stand(level, -7.9, 0.3, -3.4, 219, 38));
            });
            case 112 -> when(true, 20, () -> {
                shoot("printer_back");
                server(level -> stand(level, -9.2, 0.1, -8.2, 0, 5));
            });
            case 113 -> when(true, 20, () -> {
                shoot("payphone");
                StringBuilder page = new StringBuilder("TactCraft report\n\n");
                for (int i = 1; i <= 60; i++) {
                    page.append("Line ").append(i).append("  The quick brown fox jumps over the lazy dog 0123456789\n");
                }
                ClientAccess.openPrintout(java.util.List.of(page.toString(), "Second sheet"), java.util.List.of());
            });
            case 114 -> when(true, 5, () -> {
                shoot("printout");
                mc.setScreen(null);
                server(level -> {
                    buildLine(level);
                    stand(level, 9, 3, -9, 15, 5);
                });
            });
            case 115 -> when(true, 40, () -> {
                shoot("poles");
                server(level -> stand(level, 11.5, 4.5, 4.5, 160, 5));
            });
            case 116 -> when(true, 20, () -> {
                shoot("pole_top");
                server(level -> stand(level, 8.5, 0.2, 15.2, 0, 15));
            });
            case 117 -> when(true, 20, () -> {
                shoot("boxes");
                server(level -> stand(level, 7.5, 0.3, -2.2, 0, 35));
            });
            case 118 -> when(true, 20, () -> shoot("exchanges"));
            case 1000 -> when(true, 40, () -> {
                mc.options.fov().set(50);
                server(level -> {
                    for (BlockPos pos : new BlockPos[] {AT, TOWER}) {
                        computer(level, pos).togglePower(level.getServer().getPlayerList().getPlayers().getFirst());
                    }
                });
            });
            case 1001 -> when(true, 160, () -> shoot("eras"));
            case 1002 -> when(true, 5, () -> server(level -> {
                computer(level, AT).parts().eject(0);
                level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 0.7, -60.3, -0.4, 0, 30);
            }));
            case 1003 -> when(true, 20, () -> {
                shoot("at_front");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 0.5, -60, 4.6, 180, 38));
            });
            case 1004 -> when(true, 20, () -> {
                shoot("at_back");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, 3.5, -60, 5, 180, 26));
            });
            case 1005 -> when(true, 20, () -> {
                shoot("tower_back");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().openMenu(computer(level, TOWER), TOWER));
            });
            case 1006 -> when(true, 20, () -> {
                shoot("tower_case");
                mc.player.closeContainer();
                ClientAccess.openTerminal(TOWER);
                pressKeysOfMinecraft(mc);
            });
            case 1007 -> when(true, 20, () -> {
                shoot("tower_terminal");
                mc.setScreen(null);
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, AT.getX() + 0.5, -59.8, AT.getZ() + 2.2, 0, 40));
            });
            case 1008 -> when(true, 20, () -> {
                shoot("hub_front");
                server(level -> level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, AT.getX() + 0.5, -59.8, AT.getZ() + 6.2, 180, 40));
            });
            case 1009 -> when(true, 20, () -> shoot("hub_back"));
            default -> mc.stop();
        }
    }

    private static final BlockPos PHONE = MONO.offset(-3, 1, 0);

    private static void stand(ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, MONO.getX() + x, MONO.getY() + y, MONO.getZ() + z, yaw, pitch);
    }

    private static void look(BlockPos pos, net.minecraft.world.phys.Vec3 at) {
        Minecraft.getInstance().player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atLowerCornerOf(pos).add(at));
    }

    /** Clicks what is under the cross-hair, once the camera has turned there. */
    static void use(Minecraft mc) {
        mc.gameRenderer.pick(1);
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) {
            mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        }
    }

    /** Draws a large prompt on a green screen: a boot sector, so that the computer itself shows it. */
    private static final String PROMPT = "fc31c08ed8b401b90020cd10b800b08ec031ffb9d007b82007f3abbe507cbf4201bd0500adb7045789c2b30d50b82007d1e27303b8db0fb90600f3abfecb75ed585f81c7a000fecf75dd4d75d7f4ebfd0060001800060018f061";

    // ---- Breaking everything while somebody looks: a game must not crash when it draws what has just gone ----

    private static volatile java.util.List<BlockPos> toBreak;

    private static java.util.List<BlockPos> devices(ServerLevel level) {
        java.util.List<BlockPos> found = new java.util.concurrent.CopyOnWriteArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(MONO.offset(-24, -3, -24), MONO.offset(24, 24, 24))) {
            if (level.getBlockEntity(pos) != null && net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(level.getBlockState(pos).getBlock()).getNamespace().equals("tactcraft")) {
                found.add(pos.immutable());
            }
        }
        System.out.println("BREAKING " + found.size());
        return found;
    }

    private static void switchOnAll(ServerLevel level) {
        for (BlockPos pos : devices(level)) {
            if (level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
                computer.togglePower(level.getServer().getPlayerList().getPlayers().getFirst());
            }
        }
    }

    private static void breakNext(ServerLevel level) {
        if (toBreak.isEmpty()) {
            return;
        }
        BlockPos pos = SHOW.equals("break_printer") ? toBreak.removeLast() : toBreak.removeFirst();  // the computer before its printer
        System.out.println("BREAK " + level.getBlockState(pos).getBlock() + " " + pos);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 4.5, 180, 20);
        level.destroyBlock(pos, true, player);
    }


    /** One computer on a wooden floor, for the icon of the mod. */
    private static void buildLogo(ServerLevel level) {
        level.setDayTime(6000);
        for (int x = -4; x <= 6; x++) {
            for (int z = -3; z <= 2; z++) {
                level.setBlockAndUpdate(MONO.offset(x, -1, z), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
        }
        PcCaseBlockEntity pc = TestComputer.build(level, MONO, Direction.NORTH, false);
        var floppy = Registry.FLOPPY_BLANK.toStack();
        tactcraft.mod.computer.DiskStore.identify(floppy);
        byte[] image = java.util.Arrays.copyOf(java.util.HexFormat.of().parseHex(PROMPT), 360 * 1024);
        image[510] = 0x55;
        image[511] = (byte) 0xAA;
        try {
            var folder = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("tactcraft/disks");
            java.nio.file.Files.createDirectories(folder);
            java.nio.file.Files.write(folder.resolve(floppy.get(Registry.DISK_ID.get()) + ".img"), image);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        pc.insertFloppy(level.getServer().getPlayerList().getPlayers().getFirst(), floppy, -1);
    }

    /** A computer, an exchange next to it, and two telephones on a table in front. */
    private static void buildPhones(ServerLevel level) {
        level.setDayTime(6000);
        PcCaseBlockEntity pc = TestComputer.build(level, MONO, Direction.NORTH, false);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        BlockPos at = MONO.west();
        level.setBlockAndUpdate(at, Registry.PHONE_EXCHANGE.get().defaultBlockState());
        var exchange = (tactcraft.mod.telephone.ExchangeBlockEntity) level.getBlockEntity(at);
        SerialPeer.connect(pc.serial(), 3, exchange, 0);
        TestPower.connect(level, MONO.west(4), Direction.NORTH, at);
        pc.insertFloppy(level.getServer().getPlayerList().getPlayers().getFirst(), Registry.FLOPPY_FREEDOS.toStack(), -1);
        TestComputer.put(pc, 11, Registry.CARD_SERIAL);
        BlockPos modem = MONO.east();
        level.setBlockAndUpdate(modem, Registry.PHONE_MODEM.get().defaultBlockState());
        var device = (tactcraft.mod.telephone.PhoneModemBlockEntity) level.getBlockEntity(modem);
        SerialPeer.connect(pc.serial(), 4, device, 0);
        tactcraft.mod.telephone.Lines.connect(device, exchange, 2);
        TestPower.connect(level, MONO.east(3), Direction.NORTH, modem);
        for (int i = 0; i < 2; i++) {
            BlockPos phone = PHONE.west(i);
            level.setBlockAndUpdate(phone.below(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(phone, (i == 0 ? Registry.PHONE_ROTARY : Registry.PHONE_DESK).get().defaultBlockState());
            tactcraft.mod.telephone.Lines.connect((tactcraft.mod.telephone.LineDevice) level.getBlockEntity(phone), exchange, i * 5);
        }
    }

    /** A computer with a printer, then a payphone and a wall telephone on a wall. */
    private static void buildPrinter(ServerLevel level) {
        BlockPos at = MONO.offset(-6, 0, -6), box = at.west();
        PcCaseBlockEntity pc = TestComputer.build(level, at, Direction.NORTH, false);
        TestComputer.put(pc, 11, Registry.CARD_PARALLEL);
        level.setBlockAndUpdate(box, Registry.PRINTER.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        var printer = (tactcraft.mod.printer.PrinterBlockEntity) level.getBlockEntity(box);
        tactcraft.mod.block.Cables.useParallelCable(player, Registry.PARALLEL_CABLE.toStack(), pc, -1);
        tactcraft.mod.block.Cables.useParallelCable(player, Registry.PARALLEL_CABLE.toStack(), printer, -1);
        level.setBlockAndUpdate(box, level.getBlockState(box).cycle(
                (net.minecraft.world.level.block.state.properties.BooleanProperty) level.getBlockState(box).getBlock().getStateDefinition().getProperty("paper")));
        var exchange = (tactcraft.mod.telephone.ExchangeBlockEntity) level.getBlockEntity(MONO.west());
        for (int i = 0; i < 2; i++) {
            BlockPos phone = MONO.offset(-10 - i, 1, -5);
            level.setBlockAndUpdate(phone.south(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(phone, (i == 0 ? Registry.PAYPHONE : Registry.PHONE_WALL).get().defaultBlockState());
            tactcraft.mod.telephone.Lines.connect((tactcraft.mod.telephone.LineDevice) level.getBlockEntity(phone), exchange, 10 + i);
        }
    }

    /** Two exchanges with a trunk, a row of poles, and a house with boxes and a telephone. */
    static void buildLine(ServerLevel level) {
        BlockPos at = MONO.offset(7, 0, 0);
        WirePoint[] exchanges = new WirePoint[2];
        for (int i = 0; i < 2; i++) {
            level.setBlockAndUpdate(at.east(i), Registry.PHONE_EXCHANGE.get().defaultBlockState());
            exchanges[i] = (WirePoint) level.getBlockEntity(at.east(i));
        }
        Lines.connect(Wire.TRUNK, exchanges[0], 24, exchanges[1], 24);
        WirePoint thick = exchanges[0], thin = exchanges[1];
        int thickPort = 12, thinPort = 3;
        for (int i = 0; i < 3; i++) {
            BlockPos foot = at.offset(3, 0, 6 * i - 2);
            for (int y = 0; y < 4; y++) {
                level.setBlockAndUpdate(foot.above(y), Registry.PHONE_POLE.get().defaultBlockState());
            }
            level.setBlockAndUpdate(foot.above(4), Registry.PHONE_POLE_TOP.get().defaultBlockState());
            WirePoint pole = (WirePoint) level.getBlockEntity(foot.above(4));
            Lines.connect(Wire.MULTI, thick, thickPort, pole, 0);
            Lines.connect(Wire.SINGLE, thin, thinPort, pole, 6);
            thick = thin = pole;
            thickPort = 1;
            thinPort = 7;
        }
        for (int i = 0; i < 25; i++) {
            level.setBlockAndUpdate(at.offset(i % 5 - 1, i / 5, 18), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
        }
        BlockPos big = at.offset(2, 1, 17), small = at.offset(1, 1, 17), phone = at.offset(0, 1, 17), other = at.offset(3, 1, 17);
        level.setBlockAndUpdate(big, Registry.PHONE_DISTRIBUTION_BOX.get().defaultBlockState());
        level.setBlockAndUpdate(small, Registry.PHONE_JUNCTION_BOX.get().defaultBlockState());
        level.setBlockAndUpdate(phone, Registry.PHONE_WALL.get().defaultBlockState());
        level.setBlockAndUpdate(other, Registry.PHONE_WALL.get().defaultBlockState());
        Lines.connect(Wire.MULTI, thick, thickPort, (WirePoint) level.getBlockEntity(big), 0);
        Lines.connect(Wire.SINGLE, (WirePoint) level.getBlockEntity(big), 9, (WirePoint) level.getBlockEntity(other), 0);
        Lines.connect(Wire.SINGLE, thin, thinPort, (WirePoint) level.getBlockEntity(small), 0);
        Lines.connect(Wire.SINGLE, (WirePoint) level.getBlockEntity(small), 1, (WirePoint) level.getBlockEntity(phone), 0);
    }

    private static void icons(int background) {
        Minecraft mc = Minecraft.getInstance();
        try {
            mc.setScreen(new IconSheet(background, mc.gameDirectory.toPath().resolve("icons.txt")));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** From the left as one sees them: register, switching centre, cabinet with its mast, a dish. */
    private static void buildMobile(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        BlockPos at = new BlockPos(0, -60, 2), mast = at.offset(-3, 0, 2);
        MobileTests.place(level, at.east(), Registry.HLR_RACK, Direction.NORTH);
        MobileTests.place(level, at, Registry.MSC_RACK, Direction.NORTH);
        tactcraft.mod.mobile.TowerBlockEntity tower = MobileTests.place(level, at.west(), Registry.BTS_CABINET, Direction.NORTH);
        for (int i = 0; i < 7; i++) {
            level.setBlockAndUpdate(mast.above(i), Registry.MAST_SECTION.get().defaultBlockState());
        }
        for (int i = 0; i < 7; i++) {
            level.setBlockAndUpdate(mast.above(i), net.minecraft.world.level.block.Block.updateFromNeighbourShapes(level.getBlockState(mast.above(i)), level, mast.above(i)));
        }
        level.setBlockAndUpdate(mast.above(7), Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
        for (int i = 0; i < 3; i++) {
            BlockPos post = at.offset(-6 - i, 0, 2);
            level.setBlockAndUpdate(post, net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            MobileTests.place(level, post.above(), i == 0 ? Registry.CELL_ANTENNA_SECTOR : i == 1 ? Registry.MICROWAVE_DISH : Registry.CELL_ANTENNA_SECTOR, Direction.NORTH);
        }
        level.setBlockAndUpdate(at.offset(-9, 0, 2), Registry.MAST_LIGHT.get().defaultBlockState());
        tower.connectAntenna(0, mast.above(7));
        tower.connectAntenna(1, at.offset(-6, 1, 2));
        TestPower.connectTower(level, at.offset(0, 0, 2), at.west(), at, at.east());
        MobileTests.trunk(player, at, at.east());
        MobileTests.trunk(player, at, at.west());
        PhoneTests.hold(player, Registry.BTS_CARRIER_MODULE);
        ComputerTests.click(player, at.west(), Direction.NORTH, 0.5);
        var phones = java.util.List.of(Registry.PHONE_BAG, Registry.PHONE_BRICK, Registry.PHONE_COMPACT, Registry.PHONE_FLIP, Registry.PHONE_GSM_BRICK, Registry.PAGER);
        for (int i = 0; i < phones.size(); i++) {
            BlockPos pos = new BlockPos(9 - i, -59, 0);
            level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(pos, Registry.CHARGER.get().defaultBlockState());
            ((tactcraft.mod.walkie.ChargerBlockEntity) level.getBlockEntity(pos)).swap(phones.get(i).toStack());
        }
        var home = ((tactcraft.mod.mobile.RegisterBlockEntity) level.getBlockEntity(at.east())).home();
        var card = home.issue(tactcraft.telephone.HomeRegister.Kind.SIM);
        var phone = Registry.PHONE_GSM_CANDYBAR.toStack();
        phone.set(Registry.SUBSCRIPTION.get(), new tactcraft.mod.mobile.Subscription(card.id(), card.number()));
        phone.set(Registry.MEMORY.get(), new tactcraft.mod.mobile.Memory(false,
                java.util.List.of(new tactcraft.mod.mobile.Memory.Text("5002", "The tower on the hill is ready. Bring the coax and two dishes.", false)),
                java.util.List.of(new tactcraft.mod.mobile.Memory.Entry("Bohdan", "5002"))));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, phone);
        player.teleportTo(level, -1.5, -60, -4.5, 0, 0);
    }

    private static final BlockPos PALMTOP = new BlockPos(0, -59, 1);

    private static tactcraft.mod.palmtop.PalmtopBlockEntity palmtop(ServerLevel level) {
        return (tactcraft.mod.palmtop.PalmtopBlockEntity) level.getBlockEntity(PALMTOP);
    }

    /** A palmtop at the data cable of a telephone in its cradle, and a battery cabinet that feeds an exchange. */
    private static void buildPalmtop(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        for (int x = -1; x <= 1; x++) {
            level.setBlockAndUpdate(PALMTOP.offset(x, -1, 0), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
        }
        MobileTests.place(level, PALMTOP, Registry.PALMTOP, Direction.NORTH);
        palmtop(level).togglePower(player);
        tactcraft.mod.walkie.ChargerBlockEntity cradle = MobileTests.place(level, PALMTOP.east(), Registry.CHARGER, Direction.NORTH);
        cradle.swap(Registry.PHONE_GSM_CANDYBAR.toStack());
        PhoneTests.hold(player, Registry.PHONE_DATA_CABLE);
        ComputerTests.click(player, PALMTOP, Direction.UP, 0.2);
        ComputerTests.click(player, PALMTOP.east(), Direction.UP, 0.2);
        MobileTests.place(level, PALMTOP.offset(4, -1, 2), Registry.PHONE_EXCHANGE, Direction.NORTH);
        MobileTests.place(level, PALMTOP.offset(5, -1, 2), Registry.BATTERY_CABINET, Direction.NORTH);
        for (int i = 0; i < 3; i++) {
            PhoneTests.hold(player, Registry.EXCHANGE_BATTERY);
            ComputerTests.click(player, PALMTOP.offset(5, -1, 2), Direction.NORTH, 0.5);
        }
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 1.0, -59.4, -0.4, 8, 42);
    }

    private static void at(ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, x, y, z, yaw, pitch);
    }

    private static final BlockPos READER_PC = PALMTOP.offset(4, -1, 1);

    /** A palmtop with a memory card and a portable drive, a computer with a card reader, and two spectrum analysers. */
    private static void buildDrives(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        for (int x = -1; x <= 1; x++) {
            level.setBlockAndUpdate(PALMTOP.offset(x, -1, 0), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
        }
        MobileTests.place(level, PALMTOP, Registry.PALMTOP, Direction.NORTH);
        DriveTests.place(player, PALMTOP.east(), TestPower.cells(Registry.PORTABLE_DRIVE_ITEM.toStack(), "alkaline", 1));
        PhoneTests.hold(player, Registry.SERIAL_CABLE);
        ComputerTests.click(player, PALMTOP, Direction.UP, 0.2);
        ComputerTests.click(player, PALMTOP.east(), Direction.UP, 0.1);
        PhoneTests.hold(player, Registry.FLOPPY_PBX_720K);
        ComputerTests.click(player, PALMTOP.east(), Direction.UP, 0.1);
        PhoneTests.hold(player, Registry.MEMORY_CARD_512K);
        ComputerTests.click(player, PALMTOP, Direction.UP, 0.2);
        palmtop(level).togglePower(player);
        BlockPos pc = READER_PC;
        PcCaseBlockEntity computer = TestComputer.build(level, pc, Direction.NORTH, true);
        TestComputer.put(computer, 10, Registry.CARD_MEMORY_READER);
        PhoneTests.hold(player, Registry.MEMORY_CARD_1MB);
        ComputerTests.click(player, pc, Direction.SOUTH, 0.2);
        MobileTests.place(level, pc.east(3), Registry.ANALYZER, Direction.NORTH);
        MobileTests.place(level, pc.east(4), Registry.ANALYZER, Direction.NORTH);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        ComputerTests.click(player, pc.east(4), Direction.NORTH, 11.9, 3);
        BlockPos wireless = pc.east(8);
        TestComputer.put(TestComputer.build(level, wireless, Direction.NORTH, tactcraft.mod.computer.CaseType.AT), 10, Registry.CARD_WAVELAN);
        MobileTests.place(level, wireless.offset(-2, 0, 0), Registry.CELL_ANTENNA_SECTOR, Direction.NORTH);
        PhoneTests.hold(player, Registry.COAX_CABLE);
        ComputerTests.click(player, wireless.offset(-2, 0, 0), Direction.UP, 0.5);
        ComputerTests.click(player, wireless, Direction.WEST, 0.2);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        at(level, 1.0, -59.4, -0.4, 8, 42);
    }

    private static final BlockPos SERVERS = new BlockPos(0, -60, 2);

    /** An archive with a terminal at its cable, and another one with a modem. */
    private static volatile String repoAnswer = "";
    private static java.util.concurrent.CompletableFuture<String> repoTask;

    private static void askRepo(tactcraft.archive.Publisher.Task task) {
        server(level -> {
            repoTask = tactcraft.mod.archive.Publishing.INSTANCE.ask(level.getServer().getPlayerList().getPlayers().getFirst(), task);
            repoTask.whenComplete((text, problem) -> repoAnswer = problem == null ? text : problem.getMessage());
        });
    }

    /** It gives a code and then waits for ever. */
    private static void fakeGitHub() {
        tactcraft.archive.Http http = request -> new tactcraft.archive.Http.Answer(200, request.address().getPath().endsWith("/code")
                ? "{\"device_code\":\"D\",\"user_code\":\"ABCD-1234\",\"verification_uri\":\"https://github.com/login/device\",\"interval\":5}" : "{\"error\":\"authorization_pending\"}");
        try {
            var field = Class.forName("tactcraft.mod.client.RepoClient").getDeclaredField("gitHub");
            field.setAccessible(true);
            field.set(null, new tactcraft.archive.GitHub(http, java.nio.file.Path.of("no-key.json"), System::currentTimeMillis, Thread::sleep));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void clickFirst(net.minecraft.client.Minecraft mc) {
        ((net.minecraft.client.gui.components.Button) mc.screen.children().getFirst()).onPress();
    }

    private static void buildArchive(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        ArchiveTests.archive(level, SERVERS);
        ArchiveTests.archive(level, SERVERS.east(2));
        level.setBlockAndUpdate(SERVERS.west(2), Registry.TERMINAL.get().defaultBlockState());
        level.setBlockAndUpdate(SERVERS.east(3), Registry.PHONE_MODEM.get().defaultBlockState());
        for (int[] ends : new int[][] {{0, -2}, {2, 3}}) {
            PhoneTests.hold(player, Registry.SERIAL_CABLE);
            ComputerTests.click(player, SERVERS.east(ends[0]), Direction.SOUTH, 0.2);
            ComputerTests.click(player, SERVERS.east(ends[1]), Direction.SOUTH, 0.2);
        }
        PhoneTests.emptyHand(player);
        TestPower.connect(level, SERVERS, Direction.NORTH, SERVERS);
        TestPower.connect(level, SERVERS.west(4), Direction.NORTH, SERVERS.west(2));
        at(level, SERVERS.getX() + 0.5, -60.2, SERVERS.getZ() - 2.6, 0, 18);
    }

    /** Three servers in a rack with a switch, and a monitor and a hub outside. */
    /** Blocks of another mod at a radio modem, at a computer and at a telephone modem. */
    private static void buildForeign(ServerLevel level) {
        TestComputer.build(level, SERVERS, Direction.NORTH, tactcraft.mod.computer.CaseType.TOWER);
        for (int i = 0; i < 3; i++) {
            BlockPos shop = SERVERS.west(1 + 2 * i);
            level.setBlockAndUpdate(shop, ForeignShop.block.defaultBlockState());
            if (i > 0) {
                level.setBlockAndUpdate(shop.west(), (i == 1 ? Registry.RADIO_MODEM : Registry.PHONE_MODEM).get().defaultBlockState());
            }
            SerialPeer other = SerialPeer.of(level.getBlockEntity(i == 0 ? SERVERS : shop.west())), here = SerialPeer.of(level.getBlockEntity(shop));
            SerialPeer.connect(other, other.free(), here, 0);
        }
    }

    private static void buildRack(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        var rack = RackTests.rack(level, SERVERS);
        BlockPos bench = SERVERS.east(20), screen = SERVERS.west(1), keys = SERVERS.west(1).north();
        for (int i = 0; i < 3; i++) {
            PcCaseBlockEntity server = TestComputer.build(level, bench.above(2 * i), Direction.NORTH, tactcraft.mod.computer.CaseType.SERVER);
            TestComputer.put(server, 11, Registry.CARD_NE2000);
            TestComputer.put(server, 10, Registry.CARD_MULTI_SERIAL);
            if (i == 0) {
                TestComputer.put(server, tactcraft.mod.computer.CaseInventory.TAPE_DRIVE, Registry.TAPE_DRIVE);
            }
            rack.insert(RackTests.take(player, bench.above(2 * i)), i);
        }
        rack.insert(Registry.NETWORK_SWITCH.toStack(), -1);
        rack.insert(Registry.KVM.toStack(), -1);
        MobileTests.place(level, screen, Registry.MONITOR_VGA, Direction.NORTH);
        MobileTests.place(level, keys, Registry.KEYBOARD_PS2, Direction.NORTH);
        TestPower.connect(level, screen.west(2), Direction.NORTH, screen);
        PhoneTests.hold(player, Registry.VGA_CABLE);
        ComputerTests.click(player, screen, Direction.SOUTH, 0.2);
        ComputerTests.click(player, SERVERS, Direction.UP, 0.2);
        ((tactcraft.mod.block.PeripheralBlockEntity) level.getBlockEntity(keys)).connect(SERVERS);
        BlockPos hub = SERVERS.east(3);
        MobileTests.place(level, hub, Registry.NETWORK_HUB, Direction.NORTH);
        PhoneTests.hold(player, Registry.NETWORK_UTP_CABLE);
        NetworkTests.socket(player, hub, 0);
        RackTests.back(player, SERVERS, tactcraft.mod.block.RackLayout.hubOutline(0));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        at(level, 0.1, -60, 0.1, 0, 14);
    }

    /** A server with a streamer and a tower at one switch box; an XT with a card for more serial ports and a terminal. */
    private static void buildServers(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        BlockPos tower = SERVERS.west(3), box = SERVERS.west(1).north(0), screen = SERVERS.west(2), keys = SERVERS.west(2).north();
        PcCaseBlockEntity server = TestComputer.build(level, SERVERS, Direction.NORTH, tactcraft.mod.computer.CaseType.SERVER);
        TestComputer.build(level, tower, Direction.NORTH, tactcraft.mod.computer.CaseType.TOWER);
        for (BlockPos pos : new BlockPos[] {SERVERS, tower}) {
            for (BlockPos old : new BlockPos[] {pos.above(), pos.north()}) {
                level.setBlockAndUpdate(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }
        TestComputer.put(server, tactcraft.mod.computer.CaseInventory.TAPE_DRIVE, Registry.TAPE_DRIVE);
        PhoneTests.hold(player, Registry.TAPE_CASSETTE);
        ComputerTests.click(player, SERVERS, Direction.NORTH, 8, 9.5);
        MobileTests.place(level, box, Registry.KVM, Direction.NORTH);
        MobileTests.place(level, screen, Registry.MONITOR_VGA, Direction.NORTH);
        MobileTests.place(level, keys, Registry.KEYBOARD_PS2, Direction.NORTH);
        for (BlockPos pos : new BlockPos[] {SERVERS, tower}) {
            PhoneTests.hold(player, Registry.KVM_CABLE);
            ComputerTests.click(player, box, Direction.UP, 0.2);
            ComputerTests.click(player, pos, Direction.SOUTH, 0.2);
        }
        PhoneTests.hold(player, Registry.VGA_CABLE);
        ComputerTests.click(player, screen, Direction.SOUTH, 0.2);
        ComputerTests.click(player, box, Direction.UP, 0.2);
        ((tactcraft.mod.block.PeripheralBlockEntity) level.getBlockEntity(keys)).connect(box);

        BlockPos xt = SERVERS.east(4), terminal = SERVERS.east(6);
        PcCaseBlockEntity pc = TestComputer.build(level, xt, Direction.NORTH, true);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        TestComputer.put(pc, 11, Registry.CARD_MULTI_SERIAL);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        if (pc.parts().getStackInSlot(tactcraft.mod.computer.CaseInventory.FIRST_DRIVE + 1).isEmpty()) {
            TestComputer.put(pc, tactcraft.mod.computer.CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        }
        pc.insertFloppy(player, Registry.FLOPPY_COMM.toStack(), 1);
        pc.parts().setStackInSlot(9, net.minecraft.world.item.ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, net.minecraft.world.item.ItemStack.EMPTY);
        MobileTests.place(level, terminal, Registry.TERMINAL, Direction.NORTH);
        TestPower.connect(level, terminal, Direction.NORTH, terminal);
        TestPower.connect(level, screen, Direction.NORTH, screen);
        PhoneTests.hold(player, Registry.SERIAL_CABLE);
        ComputerTests.click(player, xt, Direction.SOUTH, 0.2);
        ComputerTests.click(player, terminal, Direction.SOUTH, 0.2);
        for (int i = 0; i < 2; i++) {
            PhoneTests.hold(player, Registry.SERIAL_RJ45_CABLE);
            ComputerTests.click(player, xt, Direction.SOUTH, 0.2);
        }
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        at(level, 1.5, -58.8, -2.5, 0, 25);
    }

    private static final BlockPos AT = new BlockPos(0, -60, 2), TOWER = AT.east(3);

    /** A 286 and a 386, each with a mouse, a serial card and floppies. */
    private static void buildEras(ServerLevel level) {
        level.setDayTime(6000);
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        TestComputer.build(level, AT, Direction.NORTH, tactcraft.mod.computer.CaseType.AT).insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        TestComputer.build(level, TOWER, Direction.NORTH, tactcraft.mod.computer.CaseType.TOWER).insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        for (BlockPos pos : new BlockPos[] {AT, TOWER}) {
            BlockPos mouse = pos.north().west();
            level.setBlockAndUpdate(mouse, (pos == AT ? Registry.MOUSE_SERIAL : Registry.MOUSE_PS2).get().defaultBlockState());
            player.setShiftKeyDown(true);
            ComputerTests.click(player, mouse, Direction.UP, 0.1);
            player.setShiftKeyDown(false);
            ComputerTests.click(player, pos, Direction.WEST, 0.2);
        }
        // An NE2000 in each goes to a hub, which also ends a coaxial line; the tower has a wireless card, too.
        BlockPos hub = AT.south(4);
        level.setBlockAndUpdate(hub, Registry.NETWORK_HUB.get().defaultBlockState());
        TestPower.connect(level, hub, Direction.NORTH, hub);
        var pairs = tactcraft.mod.ethernet.TwistedPairs.of(level);
        for (BlockPos pos : new BlockPos[] {AT, TOWER}) {
            TestComputer.put(computer(level, pos), 11, Registry.CARD_NE2000);
            pairs.connect(new tactcraft.mod.ethernet.Coax.Node(pos, 4), new tactcraft.mod.ethernet.Coax.Node(hub, pos == AT ? 0 : 3));
        }
        BlockPos networkSwitch = hub.east(3);  // TestPower needs the room between
        level.setBlockAndUpdate(networkSwitch, Registry.NETWORK_SWITCH.get().defaultBlockState());
        TestPower.connect(level, networkSwitch, Direction.NORTH, networkSwitch);
        pairs.connect(new tactcraft.mod.ethernet.Coax.Node(hub, 1), new tactcraft.mod.ethernet.Coax.Node(networkSwitch, 0));
        TestComputer.put(computer(level, TOWER), 10, Registry.CARD_WAVELAN);
        var coax = tactcraft.mod.ethernet.Coax.of(level);
        for (var node : new tactcraft.mod.ethernet.Coax.Node[] {new tactcraft.mod.ethernet.Coax.Node(AT, 4), new tactcraft.mod.ethernet.Coax.Node(hub, 6)}) {
            coax.addTee(node);
            coax.terminate(node, 0);
        }
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 1.9, -59.6, -1.9, 0, 22);
    }

    private static final BlockPos STATION = new BlockPos(0, -59, 2);

    /** From the left as one sees them: base station, repeater, analyser, jammer. Antennas behind them. */
    private static void buildStations(ServerLevel level) {
        level.setDayTime(6000);
        var blocks = java.util.List.of(Registry.BASE_STATION, Registry.REPEATER, Registry.ANALYZER, Registry.JAMMER);
        var antennas = java.util.List.of(Registry.ANTENNA_WIRE, Registry.ANTENNA_WHIP, Registry.ANTENNA_YAGI, Registry.ANTENNA_WHIP, Registry.ANTENNA_WHIP);
        for (int i = 0; i < 5; i++) {
            BlockPos at = STATION.offset(1 - i, -1, 4);
            for (int y = 0; y < 2; y++) {
                level.setBlockAndUpdate(at.above(y), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            }
            level.setBlockAndUpdate(at.above(2), antennas.get(i).get().defaultBlockState());
        }
        for (int i = 0; i < 4; i++) {
            BlockPos pos = STATION.west(i);
            level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(pos, blocks.get(i).get().defaultBlockState());
            var radio = (tactcraft.mod.radio.RadioDeviceBlockEntity) level.getBlockEntity(pos);
            radio.connectAntenna(0, STATION.offset(1 - i, 1, 4));
            if (i == 1) {
                radio.connectAntenna(1, STATION.offset(-3, 1, 4));
            }
        }
        if (TestPower.exists()) {
            TestPower.connect(level, STATION.below(), Direction.NORTH, STATION);
            TestPower.plugIn(level, STATION.below(), Direction.NORTH, 1, STATION.west());
            TestPower.connect(level, STATION.west(3).below(), Direction.NORTH, STATION.west(3));
            TestPower.plugIn(level, STATION.west(3).below(), Direction.NORTH, 1, STATION.west(2));
        }
        var usual = new tactcraft.mod.walkie.WalkieSettings(true, 60, 7, 0);
        ((tactcraft.mod.radio.TunableRadio) level.getBlockEntity(STATION)).tune(tactcraft.mod.walkie.Band.VHF, usual);
        ((tactcraft.mod.radio.TunableRadio) level.getBlockEntity(STATION.west(3))).tune(tactcraft.mod.walkie.Band.VHF,
                new tactcraft.mod.walkie.WalkieSettings(true, 20, 2, 0));
        level.getServer().getPlayerList().getPlayers().getFirst().teleportTo(level, -1, -60, -0.6, 0, 22);
    }

    private static void buildWalkies(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        level.setDayTime(6000);
        var sets = java.util.List.of(Registry.WALKIE_CB, Registry.WALKIE_VHF, Registry.WALKIE_UHF);
        for (int i = 0; i < 3; i++) {
            BlockPos pos = new BlockPos(1 - i, -59, 2);
            level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(pos, Registry.CHARGER.get().defaultBlockState());
            ((tactcraft.mod.walkie.ChargerBlockEntity) level.getBlockEntity(pos)).swap(sets.get(i).toStack());
        }
        var stack = Registry.WALKIE_VHF.toStack();
        stack.set(Registry.WALKIE.get(), new tactcraft.mod.walkie.WalkieSettings(true, 60, 7, 0));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        player.teleportTo(level, 0.5, -60, -0.4, 0, 28);
    }

    private static void when(boolean ready, int pause, Runnable action) {
        if (ready) {
            action.run();
            step++;
            wait = pause;
        }
    }

    /** Whether a computer in the world has a text on its screen. A slow machine boots it slowly, too. */
    static boolean shows(Minecraft mc, BlockPos pos, String text) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> TestComputer.text((ComputerHost) server.overworld().getBlockEntity(pos)).contains(text)).join();
    }

    private static void createWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings("Demo", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("demo", settings, new WorldOptions(1, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
    }

    static void server(java.util.function.Consumer<ServerLevel> action) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> action.accept(server.overworld()));
    }

    private static PcCaseBlockEntity computer(ServerLevel level, BlockPos pos) {
        return (PcCaseBlockEntity) level.getBlockEntity(pos);
    }

    private static void build(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        level.setDayTime(6000);
        PcCaseBlockEntity mono = TestComputer.build(level, MONO, Direction.NORTH, false);
        TestComputer.put(mono, tactcraft.mod.computer.CaseInventory.FAN, Registry.CASE_FAN);
        TestComputer.put(mono, tactcraft.mod.computer.CaseInventory.UPS, Registry.UPS);
        PcCaseBlockEntity colour = TestComputer.build(level, COLOUR, Direction.NORTH, true);
        TestComputer.put(mono, 10, Registry.CARD_SERIAL);
        TestComputer.put(colour, 10, Registry.CARD_SERIAL);
        SerialPeer.connect(mono.serial(), 3, colour.serial(), 3);
        BlockPos modem = MONO.west(3).south(1), mast = modem.south(2).west(2);
        level.setBlockAndUpdate(modem, Registry.RADIO_MODEM.get().defaultBlockState());
        for (int i = 0; i < 5; i++) {
            level.setBlockAndUpdate(mast.above(i), Registry.MAST_SECTION.get().defaultBlockState());
        }
        for (int i = 0; i < 5; i++) {  // now that all stand, each looks up and down
            var state = level.getBlockState(mast.above(i));
            level.setBlockAndUpdate(mast.above(i), net.minecraft.world.level.block.Block.updateFromNeighbourShapes(state, level, mast.above(i)));
        }
        level.setBlockAndUpdate(mast.above(5), Registry.ANTENNA_YAGI.get().defaultBlockState());
        TestComputer.put(mono, 11, Registry.CARD_SERIAL);
        var radio = (tactcraft.mod.block.RadioModemBlockEntity) level.getBlockEntity(modem);
        SerialPeer.connect(mono.serial(), 4, radio, 0);
        radio.connectAntenna(mast.above(5));
        colour.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), -1);
        player.teleportTo(level, 2, -60, -2.8, 0, 22);
    }

    private static void buildNetwork(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        level.setDayTime(6000);
        var coax = tactcraft.mod.ethernet.Coax.of(level);
        for (BlockPos pos : new BlockPos[] {MONO, COLOUR}) {
            PcCaseBlockEntity pc = PhoneTests.computer(player, pos, Registry.FLOPPY_NET);
            pc.parts().setStackInSlot(tactcraft.mod.computer.CaseInventory.FIRST_FLOPPY + 1, NetworkTests.copy());
            TestComputer.put(pc, 11, Registry.CARD_NE1000);
            coax.addTee(pc.network().node(4));
            coax.terminate(pc.network().node(4), 0);
        }
        coax.connect(new tactcraft.mod.ethernet.Coax.End(computer(level, MONO).network().node(4), 1),
                new tactcraft.mod.ethernet.Coax.End(computer(level, COLOUR).network().node(4), 1));
        player.teleportTo(level, 2, -60, -2.8, 0, 22);
    }

    /** Later than {@link #build}, when the wires carry power. */
    private static void switchOn(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        computer(level, MONO).togglePower(player);
        computer(level, COLOUR).togglePower(player);
    }

    static void shoot(String name) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> { });
    }

    /** F2 and F11 are for the computer while somebody works with it: no screenshot, no full screen. */
    private static void pressKeysOfMinecraft(net.minecraft.client.Minecraft mc) {
        java.io.File[] before = new java.io.File(mc.gameDirectory, "screenshots").listFiles();
        boolean full = mc.getWindow().isFullscreen();
        for (int key : new int[] {org.lwjgl.glfw.GLFW.GLFW_KEY_F2, org.lwjgl.glfw.GLFW.GLFW_KEY_F11}) {
            for (int action = 1; action >= 0; action--) {
                mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, 0, action, 0);
            }
        }
        System.out.println("DEMO keys: full screen changed " + (mc.getWindow().isFullscreen() != full) + ", files before " + (before == null ? 0 : before.length));
    }
}
