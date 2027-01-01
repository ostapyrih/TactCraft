package tactcraft.mod.client;

import tactcraft.emulator.VideoCard;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.ServerRackBlock;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.emulator.PastedText;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.Desk;
import tactcraft.mod.block.TerminalBlockEntity;
import tactcraft.mod.block.Connections;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.network.ButtonPayload;
import tactcraft.mod.network.KeyPayload;
import tactcraft.mod.network.MousePayload;
import tactcraft.mod.network.PastePayload;
import tactcraft.mod.network.PenPayload;
import tactcraft.mod.network.SeatPayload;
import tactcraft.mod.palmtop.PalmtopBlockEntity;

/** Sitting at the computer: its picture fills the window and every key goes to it. Shift+Esc gets up. */
final class TerminalScreen extends Screen implements KeyGrabber {
    private static final int FRAME = 0xFFD8CBA4, FRAME_DARK = 0xFF8C7F5E, GLASS = 0xFF101512;
    private static final int BORDER = 5, MARGIN = BORDER + 3, GAP = 12, PANEL = 76;

    private final BlockPos pcCase;
    private final TreeSet<Integer> held = new TreeSet<>();
    private int left, top, pictureWidth, pictureHeight;
    private boolean showsPicture = true;
    /** A television is all there is to look at. */
    private boolean onTelevision;
    private String problem;
    private Button reset, ctrlAltDel, paste, eject;
    /** Ctrl+V is still down: what it repeats is not for the computer. */
    private boolean pasteKeyDown;
    private Component notice;
    private long noticeEnd;
    private final boolean isAt;
    /** Whether the mouse moves the one of the computer. */
    private boolean captured;
    private double lastX = Double.NaN, lastY = Double.NaN, moveX, moveY;
    private int buttons;
    /** The pen touches the display of a palmtop, here. */
    private boolean penDown, penMoved;
    private int penX, penY;

    TerminalScreen(BlockPos pcCase) {
        super(Minecraft.getInstance().level.getBlockState(pcCase).getBlock().getName());
        this.pcCase = pcCase;
        isAt = Minecraft.getInstance().level.getBlockState(pcCase).getBlock() instanceof ServerRackBlock
                || Minecraft.getInstance().level.getBlockState(pcCase).getBlock() instanceof PcCaseBlock block && block.type() != CaseType.XT;
    }

    @Override
    protected void init() {
        // The picture of a real monitor is 4:3 whatever the resolution.
        pictureHeight = Math.min(height - 2 * MARGIN, (width - 2 * MARGIN - GAP - PANEL) * 3 / 4);
        pictureWidth = pictureHeight * 4 / 3;
        left = (width - pictureWidth - GAP - PANEL) / 2;
        top = (height - pictureHeight) / 2;
        PacketDistributor.sendToServer(new SeatPayload(pcCase, true));
        button("gui.tactcraft.power", 0, () -> press(ButtonPayload.Button.POWER));
        reset = terminal() != null ? button("", 1, () -> press(ButtonPayload.Button.SPEED)) : button("gui.tactcraft.reset", 1, () -> press(ButtonPayload.Button.RESET));
        ctrlAltDel = button("Ctrl+Alt+Del", 2, this::restart);
        ctrlAltDel.visible = terminal() == null;
        paste = button("gui.tactcraft.paste", 3, this::paste);
        eject = palmtop() == null ? null : button("gui.tactcraft.eject_card", 4, () -> press(ButtonPayload.Button.EJECT_CARD));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(left + pictureWidth + GAP, top + pictureHeight - 18, PANEL, 18).build());
    }

    /** The middle of the picture in a window of this width: it is left of the middle, because of the buttons. */
    static int middle(int width) { return (width - GAP - PANEL) / 2; }

    private Button button(String text, int row, Runnable action) {
        return addRenderableWidget(Button.builder(Component.translatable(text), b -> {
            action.run();
            setFocused(null);
        }).bounds(left + pictureWidth + GAP, top + 14 + row * 21, PANEL, 18).build());
    }

    private void press(ButtonPayload.Button button) {
        PacketDistributor.sendToServer(new ButtonPayload(pcCase, button));
    }

    /** Null for other computers. */
    private PalmtopBlockEntity palmtop() { return minecraft.level.getBlockEntity(pcCase) instanceof PalmtopBlockEntity palmtop ? palmtop : null; }

    /** Null for a computer. */
    private TerminalBlockEntity terminal() { return minecraft.level.getBlockEntity(pcCase) instanceof TerminalBlockEntity terminal ? terminal : null; }

    private void restart() {
        int[] keys = {0x1D, 0x38, 0x53};
        for (int key : keys) {
            send(key);
        }
        for (int key : keys) {
            send(key | 0x80);
        }
    }

    /** Types what was copied outside Minecraft. */
    private void paste() {
        PastedText pasted = PastedText.of(minecraft.keyboardHandler.getClipboard());
        releaseAll();  // Ctrl of Ctrl+V would turn the letters into commands
        if (!pasted.text().isEmpty()) {
            PacketDistributor.sendToServer(new PastePayload(pcCase, pasted.text()));
        }
        notice = pasted.text().isEmpty() ? Component.translatable("gui.tactcraft.paste_empty")
                : pasted.cut() ? Component.translatable("gui.tactcraft.paste_cut", pasted.text().length())
                : pasted.replaced() > 0 ? Component.translatable("gui.tactcraft.paste_replaced", pasted.replaced())
                : Component.translatable("gui.tactcraft.paste_typing");
        noticeEnd = System.currentTimeMillis() + 5000;
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !Cables.canReach(minecraft.player, pcCase)
                || !(minecraft.level.getBlockEntity(pcCase) instanceof Desk)) {
            onClose();
        } else {
            lookAround();
            if (penMoved) {
                sendPen();
            }
            if (captured) {
                sendMouse(false);
            }
        }
    }

    /** What is missing to work with the computer. */
    private void lookAround() {
        if (minecraft.level.getBlockEntity(pcCase) instanceof PalmtopBlockEntity || terminal() != null) {
            return;  // all in one
        }
        BlockEntity monitor = Connections.search(minecraft.level, pcCase, Port.VIDEO);
        RemoteScreens.RemoteScreen screen = RemoteScreens.get(pcCase);
        showsPicture = false;
        BlockPos television = minecraft.level.getBlockEntity(pcCase) instanceof PcCaseBlockEntity computer ? computer.television() : null;
        onTelevision = (monitor == null || !monitor.getBlockState().getValue(MonitorBlock.LIT)) && television != null
                && minecraft.level.getBlockEntity(television) instanceof TvBlockEntity tv && tv.isLit() && tv.input() == TvInput.RCA;
        if (onTelevision) {
            showsPicture = true;
            problem = Connections.search(minecraft.level, pcCase, Port.KEYBOARD) == null ? "message.tactcraft.no_keyboard" : null;
        } else if (monitor == null) {
            problem = "message.tactcraft.no_monitor";
        } else if (!monitor.getBlockState().getValue(MonitorBlock.LIT)) {
            problem = monitor instanceof MonitorBlockEntity own && own.isSwitchedOff() ? "message.tactcraft.monitor_switched_off" : "message.tactcraft.monitor_unplugged";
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
        if (terminal() != null) {
            reset.setMessage(Component.translatable("gui.tactcraft.baud", terminal().baud()));
        }
        ctrlAltDel.active = on;
        paste.active = on && problem == null;
        int side = left + pictureWidth + GAP;
        graphics.fill(side, top + 2, side + 6, top + 8, on ? 0xFF38E048 : 0xFF4A4D4B);
        graphics.drawString(font, Component.translatable(on ? "gui.tactcraft.on" : "gui.tactcraft.off"), side + 9, top + 1, 0xFFE0E0E0);
        if (minecraft.level.getBlockEntity(pcCase) instanceof ComputerHost computer && computer.hasMouse()) {
            int y = top + 103;
            for (var line : font.split(Component.translatable(captured ? "gui.tactcraft.mouse_release" : "gui.tactcraft.mouse_capture"), PANEL)) {
                graphics.drawString(font, line, side, y, 0xFFA0A0A0);
                y += 10;
            }
        }
        if (eject != null && palmtop() != null) {
            eject.active = palmtop().hasCard();
            int y = top + 122;
            for (String drive : List.of("gui.tactcraft.palmtop_a", "gui.tactcraft.palmtop_c", "gui.tactcraft.palmtop_d")) {
                for (var line : font.split(Component.translatable(drive), PANEL)) {
                    graphics.drawString(font, line, side, y, 0xFFA0A0A0);
                    y += 10;
                }
            }
        }
        graphics.drawString(font, "Shift+Esc", side, top + pictureHeight - 29, 0xFFA0A0A0);
        if (on && showsPicture) {
            screen.smooth();
            graphics.blit(onTelevision && screen.frame().card() == VideoCard.CGA ? screen.composite() : screen.texture(), left, top, pictureWidth, pictureHeight, 0, 0, 640, 200, 640, 200);
        }
        if (notice != null && System.currentTimeMillis() < noticeEnd) {
            var lines = font.split(notice, pictureWidth - 12);
            graphics.fill(left, top, left + pictureWidth, top + 7 + lines.size() * 10, 0xE0101512);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawCenteredString(font, lines.get(i), left + pictureWidth / 2, top + 4 + i * 10, 0xFFFFE9A8);
            }
        }
        String hint = screen == null ? terminal() != null ? "message.tactcraft.terminal_off" : "message.tactcraft.switched_off"
                : problem;
        if (hint != null) {
            graphics.drawCenteredString(font, Component.translatable(hint), left + pictureWidth / 2, top + pictureHeight / 2, 0xFFE0E0E0);
        }
    }

    private int code(int key) { return isAt ? ScanCodes.ofAt(key) : ScanCodes.of(key); }

    private void send(int scanCode) {
        if ((scanCode & ScanCodes.PREFIXED) != 0) {
            PacketDistributor.sendToServer(new KeyPayload(pcCase, (byte) 0xE0));
        }
        PacketDistributor.sendToServer(new KeyPayload(pcCase, (byte) scanCode));
    }

    /** F2, F11, F3 and Ctrl+B are for the program on the computer. With Ctrl+Shift the first two do what they do in Minecraft. */
    @Override
    public boolean grabKey(int key, int scan, int action, int modifiers) {
        if ((key == GLFW.GLFW_KEY_F2 || key == GLFW.GLFW_KEY_F11) && hasControlDown() && hasShiftDown()) {
            return false;
        }
        if (action == GLFW.GLFW_RELEASE) {
            keyReleased(key, scan, modifiers);
        } else {
            keyPressed(key, scan, modifiers);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && hasShiftDown()) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && (pasteKeyDown || (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) == GLFW.GLFW_MOD_CONTROL)) {
            if (!pasteKeyDown && paste.active) {
                paste();
            }
            pasteKeyDown = true;
            return true;
        }
        int code = code(key);
        if (code != 0) {
            held.add(code);
            send(code);  // also for the repeats the operating system generates
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_V) {
            pasteKeyDown = false;
        }
        int code = code(key);
        if (code != 0 && held.remove(code)) {
            send(code | 0x80);
        }
        return true;
    }

    // ---- The mouse of the computer ----

    private void capture(boolean value) {
        if (captured != value) {
            captured = value;
            buttons = 0;
            long window = minecraft.getWindow().getWindow();
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, value ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
            lastX = lastY = Double.NaN;
            moveX = moveY = 0;
            sendMouse(true);
        }
    }

    @Override
    public void mouseMoved(double x, double y) {
        if (captured) {
            if (!Double.isNaN(lastX)) {
                double scale = minecraft.getWindow().getGuiScale();
                moveX += (x - lastX) * scale;
                moveY += (y - lastY) * scale;
            }
            lastX = x;
            lastY = y;
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (penDown) {
            movePen(x, y);
            return true;
        }
        return captured || super.mouseDragged(x, y, button, dx, dy);
    }

    private void movePen(double x, double y) {
        penX = Math.clamp((int) ((x - left) * 640 / pictureWidth), 0, 639);
        penY = Math.clamp((int) ((y - top) * 200 / pictureHeight), 0, 199);
        penMoved = true;  // told with the next tick
    }

    private void sendPen() {
        penMoved = false;
        PacketDistributor.sendToServer(new PenPayload(pcCase, (short) penX, (short) penY, penDown));
    }

    private void liftPen() {
        if (penDown) {
            if (penMoved) {
                sendPen();
            }
            penDown = false;
            sendPen();
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (captured) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
                capture(false);
            } else if (button < 2) {
                buttons |= 1 << button;
                sendMouse(true);
            }
            return true;
        }
        if (palmtop() != null && button == 0 && x >= left && x < left + pictureWidth && y >= top && y < top + pictureHeight) {
            penDown = true;
            movePen(x, y);
            sendPen();
            return true;
        }
        if (showsPicture && button == 0 && x >= left && x < left + pictureWidth && y >= top && y < top + pictureHeight
                && minecraft.level.getBlockEntity(pcCase) instanceof ComputerHost computer && computer.hasMouse()) {
            capture(true);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (penDown && button == 0) {
            liftPen();
            return true;
        }
        if (captured) {
            if (button < 2 && (buttons >> button & 1) != 0) {
                buttons &= ~(1 << button);
                sendMouse(true);
            }
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void sendMouse(boolean always) {
        int x = Math.clamp((long) moveX, -MousePayload.LIMIT, MousePayload.LIMIT), y = Math.clamp((long) moveY, -MousePayload.LIMIT, MousePayload.LIMIT);
        if (always || x != 0 || y != 0) {
            moveX -= x;
            moveY -= y;
            PacketDistributor.sendToServer(new MousePayload(pcCase, (short) x, (short) y, (byte) buttons));
        }
    }

    @Override
    public void removed() {
        capture(false);
        releaseAll();
        liftPen();
        if (minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(new SeatPayload(pcCase, false));
        }
    }

    /** Another window comes in front of this one, and the player stays at the computer. */
    void coverWith(Screen window) {
        capture(false);
        releaseAll();
        liftPen();
        minecraft.pushGuiLayer(window);
    }

    /** Or the computer would think they are still down. */
    private void releaseAll() {
        held.forEach(code -> send(code | 0x80));
        held.clear();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
