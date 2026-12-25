package tactcraft.mod.client;

import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.network.ButtonPayload;
import tactcraft.mod.network.KeyPayload;
import tactcraft.mod.palmtop.PalmtopBlockEntity;

/** Sitting at the computer: its picture fills the window and every key goes to it. Shift+Esc gets up. */
final class TerminalScreen extends Screen {
    private static final int FRAME = 0xFFD8CBA4, FRAME_DARK = 0xFF8C7F5E, GLASS = 0xFF101512;
    private static final int BORDER = 5, MARGIN = BORDER + 3, GAP = 12, PANEL = 76;

    private final BlockPos pcCase;
    private final TreeSet<Integer> held = new TreeSet<>();
    private int left, top, pictureWidth, pictureHeight;
    private boolean showsPicture = true;
    private String problem;
    private Button reset, ctrlAltDel;

    TerminalScreen(BlockPos pcCase) {
        super(Minecraft.getInstance().level.getBlockState(pcCase).getBlock().getName());
        this.pcCase = pcCase;
    }

    @Override
    protected void init() {
        // The picture of a real monitor is 4:3 whatever the resolution.
        pictureHeight = Math.min(height - 2 * MARGIN, (width - 2 * MARGIN - GAP - PANEL) * 3 / 4);
        pictureWidth = pictureHeight * 4 / 3;
        left = (width - pictureWidth - GAP - PANEL) / 2;
        top = (height - pictureHeight) / 2;
        button("gui.tactcraft.power", 0, () -> press(false));
        reset = button("gui.tactcraft.reset", 1, () -> press(true));
        ctrlAltDel = button("Ctrl+Alt+Del", 2, this::restart);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(left + pictureWidth + GAP, top + pictureHeight - 18, PANEL, 18).build());
    }

    private Button button(String text, int row, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable(text), b -> {
            action.run();
            setFocused(null);
        }).bounds(left + pictureWidth + GAP, top + 14 + row * 21, PANEL, 18).build());
    }

    private void press(boolean reset) {
        PacketDistributor.sendToServer(new ButtonPayload(pcCase, reset));
    }

    private void restart() {
        int[] keys = {0x1D, 0x38, 0x53};
        for (int key : keys) {
            send(key);
        }
        for (int key : keys) {
            send(key | 0x80);
        }
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.canInteractWithBlock(pcCase, Cables.REACH)
                || !(minecraft.level.getBlockEntity(pcCase) instanceof ComputerHost)) {
            onClose();
        } else {
            lookAround();
        }
    }

    /** What is missing to work with the computer. */
    private void lookAround() {
        if (minecraft.level.getBlockEntity(pcCase) instanceof PalmtopBlockEntity) {
            return;  // all in one
        }
        BlockEntity monitor = Connections.search(minecraft.level, pcCase, Port.VIDEO);
        RemoteScreens.RemoteScreen screen = RemoteScreens.get(pcCase);
        showsPicture = false;
        if (monitor == null) {
            problem = "message.tactcraft.no_monitor";
        } else if (!monitor.getBlockState().getValue(MonitorBlock.LIT)) {
            problem = "message.tactcraft.monitor_unplugged";
        } else if (screen != null && ((MonitorBlock) monitor.getBlockState().getBlock()).signal() != screen.frame().card()) {
            problem = "message.tactcraft.wrong_monitor";
        } else {
            showsPicture = true;
            problem = Connections.search(minecraft.level, pcCase, Port.KEYBOARD) == null ? "message.tactcraft.no_keyboard" : null;
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left - BORDER, top - BORDER, left + pictureWidth + BORDER, top + pictureHeight + BORDER, FRAME_DARK);
        graphics.fill(left - BORDER + 1, top - BORDER + 1, left + pictureWidth + BORDER - 1,
                top + pictureHeight + BORDER - 1, FRAME);
        graphics.fill(left - 1, top - 1, left + pictureWidth + 1, top + pictureHeight + 1, FRAME_DARK);
        graphics.fill(left, top, left + pictureWidth, top + pictureHeight, GLASS);
        RemoteScreens.RemoteScreen screen = RemoteScreens.get(pcCase);
        boolean on = screen != null;
        reset.active = on;
        ctrlAltDel.active = on;
        int side = left + pictureWidth + GAP;
        graphics.fill(side, top + 2, side + 6, top + 8, on ? 0xFF38E048 : 0xFF4A4D4B);
        graphics.drawString(font, Component.translatable(on ? "gui.tactcraft.on" : "gui.tactcraft.off"), side + 9, top + 1, 0xFFE0E0E0);
        graphics.drawString(font, "Shift+Esc", side, top + pictureHeight - 29, 0xFFA0A0A0);
        if (on && showsPicture) {
            screen.smooth();
            graphics.blit(screen.texture(), left, top, pictureWidth, pictureHeight, 0, 0, 640, 200, 640, 200);
        }
        String hint = screen == null ? "message.tactcraft.switched_off"
                : problem;
        if (hint != null) {
            graphics.drawCenteredString(font, Component.translatable(hint), width / 2, top + pictureHeight / 2, 0xFFE0E0E0);
        }
    }

    private void send(int scanCode) {
        PacketDistributor.sendToServer(new KeyPayload(pcCase, (byte) scanCode));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && hasShiftDown()) {
            onClose();
            return true;
        }
        int code = ScanCodes.of(key);
        if (code != 0) {
            held.add(code);
            send(code);  // also for the repeats the operating system generates
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        int code = ScanCodes.of(key);
        if (code != 0 && held.remove(code)) {
            send(code | 0x80);
        }
        return true;
    }

    @Override
    public void removed() {
        held.forEach(code -> send(code | 0x80));  // or the computer would think they are still down
        held.clear();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
