package tactcraft.mod.client;

import java.util.TreeSet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.network.KeyPayload;

/** Sitting at the computer: its picture fills the window and every key goes to it. Shift+Esc gets up. */
final class TerminalScreen extends Screen {
    private static final int FRAME = 0xFFD8CBA4, FRAME_DARK = 0xFF8C7F5E, GLASS = 0xFF101512;
    private static final int BORDER = 5, FOOTER = 26;

    private final BlockPos pcCase;
    private final TreeSet<Integer> held = new TreeSet<>();
    private int left, top, pictureWidth, pictureHeight;

    TerminalScreen(BlockPos pcCase) {
        super(Component.translatable("block.tactcraft.pc_case_xt"));
        this.pcCase = pcCase;
    }

    @Override
    protected void init() {
        // The picture of a real monitor is 4:3 whatever the resolution.
        pictureHeight = Math.min(height - 2 * BORDER - FOOTER, (width - 2 * BORDER) * 3 / 4);
        pictureWidth = pictureHeight * 4 / 3;
        left = (width - pictureWidth) / 2;
        top = (height - FOOTER - pictureHeight) / 2;
        Button reset = Button.builder(Component.literal("Ctrl+Alt+Del"), b -> restart())
                .bounds(width / 2 + 4, height - 22, 90, 18).build();
        Button close = Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 94, height - 22, 90, 18).build();
        addRenderableWidget(close);
        addRenderableWidget(reset);
    }

    private void restart() {
        int[] keys = {0x1D, 0x38, 0x53};
        for (int key : keys) {
            send(key);
        }
        for (int key : keys) {
            send(key | 0x80);
        }
        setFocused(null);
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.canInteractWithBlock(pcCase, 2)
                || !(minecraft.level.getBlockState(pcCase).getBlock() instanceof PcCaseBlock)) {
            onClose();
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
        if (screen != null) {
            screen.smooth();
            graphics.blit(screen.texture(), left, top, pictureWidth, pictureHeight, 0, 0, 640, 200, 640, 200);
        }
        String hint = screen == null ? "message.tactcraft.switched_off"
                : !Connections.hasKeyboard(minecraft.level, pcCase) ? "message.tactcraft.no_keyboard" : null;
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
