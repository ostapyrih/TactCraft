package tactcraft.mod.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.mobile.Memory;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.mobile.Subscription;
import tactcraft.mod.network.MobileActionPayload;
import tactcraft.mod.network.MobileActionPayload.Action;
import tactcraft.mod.network.MobilePayload;
import tactcraft.mod.network.MobilePayload.Phase;
import tactcraft.mod.walkie.Rechargeable;

/** The front of a mobile telephone: its display, the keys, and the green and red button. */
final class MobileScreen extends Screen {
    private static final ResourceLocation TEXTURE = TactCraft.id("textures/gui/gui_phone.png");
    private static final int U = 60, V = 8, WIDTH = 136, HEIGHT = 242;
    /** The display, from the corner of the picture. */
    private static final int LCD_X = 25, LCD_Y = 48, LCD_W = 86, LCD_H = 54;
    private static final int[] KEY_X = {23, 54, 85}, KEY_Y = {138, 160, 182, 204};
    private static final int KEY_W = 26, KEY_H = 18, CALL_X = 24, END_X = 80, CALL_Y = 114, CALL_W = 32, CALL_H = 16;
    private static final String KEYS = "123456789*0#";
    private static final int INK = 0xFF1C2C14, PALE = 0xFF34482A;
    private static final float SCALE = 0.75F;
    private static final int LINE = 8, ROWS = 5, TEXT_WIDTH = (int) (LCD_W / SCALE);
    private static final int LONGEST_NUMBER = 12, LONGEST_NAME = 12;

    private enum Page { HOME, MENU, NAMES, NAME, NEW_NAME, NEW_NUMBER, TEXTS, TEXT, WRITE_TO, WRITE }

    private record Row(Component text, Runnable action) { }

    private final boolean offHand;
    private Page page = Page.HOME;
    private String input = "", receiver = "";
    private int chosen, index;
    private int left, top;

    MobileScreen(boolean offHand) {
        super(Component.empty());
        this.offHand = offHand;
    }

    private ItemStack stack() { return minecraft.player.getItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND); }

    private Memory memory() { return MobileItem.memory(stack()); }

    private MobilePayload state() {
        Subscription subscription = stack().get(Registry.SUBSCRIPTION.get());
        return MobilePayload.latest(subscription == null ? null : subscription.id());
    }

    private MobileItem.Model model() { return ((MobileItem) stack().getItem()).model(); }

    private void send(Action action, String number, String text) { PacketDistributor.sendToServer(new MobileActionPayload(offHand, action, number, text)); }

    private static Component text(String key, Object... values) { return Component.translatable("gui.tactcraft.mobile_" + key, values); }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!(stack().getItem() instanceof MobileItem)) {
            onClose();
        }
    }

    private void go(Page next) {
        page = next;
        input = "";
        chosen = 0;
    }

    // ---- Pages ----

    private boolean isTyping() { return page == Page.HOME || page == Page.NEW_NAME || page == Page.NEW_NUMBER || page == Page.WRITE_TO || page == Page.WRITE; }

    private boolean isNumber() { return page != Page.WRITE && page != Page.NEW_NAME; }

    private int limit() { return page == Page.WRITE ? MobileActionPayload.limit(input) : page == Page.NEW_NAME ? LONGEST_NAME : LONGEST_NUMBER; }

    /** What one can choose on this page. */
    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        Memory memory = memory();
        switch (page) {
            case MENU -> {
                if (model().canCall()) {
                    rows.add(new Row(text("names"), () -> go(Page.NAMES)));
                }
                if (model().isGsm() || !model().canCall()) {
                    rows.add(new Row(text("texts", memory.unread()), () -> go(Page.TEXTS)));
                }
                if (model().isGsm()) {
                    rows.add(new Row(text("write"), () -> go(Page.WRITE_TO)));
                }
                rows.add(new Row(text("switch_off"), () -> {
                    send(Action.POWER, "", "");
                    go(Page.HOME);
                }));
            }
            case NAMES -> {
                for (int i = 0; i < memory.names().size(); i++) {
                    int at = i;
                    rows.add(new Row(Component.literal(memory.names().get(i).name()), () -> {
                        go(Page.NAME);
                        index = at;
                    }));
                }
                rows.add(new Row(text("add"), () -> go(Page.NEW_NAME)));
            }
            case NAME -> {
                Memory.Entry entry = memory.names().get(index);
                rows.add(new Row(Component.literal(entry.number()), () -> {
                    send(Action.DIAL, entry.number(), "");
                    go(Page.HOME);
                }));
                if (model().isGsm()) {
                    rows.add(new Row(text("write"), () -> write(entry.number())));
                }
                rows.add(new Row(text("delete"), () -> {
                    send(Action.FORGET, String.valueOf(index), "");
                    go(Page.NAMES);
                }));
            }
            case TEXTS -> {
                for (int i = 0; i < memory.texts().size(); i++) {
                    int at = i;
                    Memory.Text text = memory.texts().get(i);
                    rows.add(new Row(Component.literal((text.read() ? "  " : "* ") + memory.name(text.from())), () -> {
                        send(Action.READ, String.valueOf(at), "");
                        go(Page.TEXT);
                        index = at;
                    }));
                }
            }
            default -> { }
        }
        return rows;
    }

    private void write(String number) {
        go(Page.WRITE);
        receiver = number;
    }

    private boolean isGone() {
        return page == Page.NAME && index >= memory().names().size() || page == Page.TEXT && index >= memory().texts().size();
    }

    // ---- Buttons ----

    private void green() {
        Phase phase = state().phase();
        if (!memory().on()) {
            send(Action.POWER, "", "");
        } else if (phase == Phase.INCOMING) {
            send(Action.ANSWER, "", "");
            go(Page.HOME);
        } else {
            switch (page) {
                case HOME -> {
                    if (!input.isEmpty() && model().canCall()) {
                        send(Action.DIAL, input, "");
                        input = "";
                    } else if (!phase.isCall()) {
                        go(Page.MENU);
                    }
                }
                case WRITE_TO -> {
                    if (!input.isEmpty()) {
                        write(input);
                    }
                }
                case WRITE -> {
                    if (!input.isBlank()) {
                        send(Action.SEND, receiver, input);
                        go(Page.HOME);
                    }
                }
                case NEW_NAME -> {
                    if (!input.isBlank()) {
                        receiver = input;
                        go(Page.NEW_NUMBER);
                    }
                }
                case NEW_NUMBER -> {
                    if (!input.isEmpty()) {
                        send(Action.SAVE, input, receiver);
                        go(Page.NAMES);
                    }
                }
                case TEXT -> {
                    if (model().isGsm()) {
                        write(memory().texts().get(index).from());
                    }
                }
                default -> {
                    List<Row> rows = rows();
                    if (chosen < rows.size()) {
                        rows.get(chosen).action.run();
                    }
                }
            }
        }
    }

    private void red() {
        Phase phase = state().phase();
        if (phase.isCall() || phase.isOver()) {
            send(Action.HANG_UP, "", "");
        } else if (!memory().on()) {
            send(Action.POWER, "", "");
        } else if (page == Page.HOME && input.isEmpty()) {
            send(Action.POWER, "", "");
        } else if (page == Page.HOME) {
            input = "";
        } else {
            go(page == Page.TEXT ? Page.TEXTS : page == Page.NAME ? Page.NAMES : page == Page.MENU ? Page.HOME : Page.MENU);
        }
    }

    private void type(char c) {
        if (memory().on() && isTyping() && input.length() < limit() && (isNumber() ? KEYS.indexOf(c) >= 0 : c >= ' ')) {
            input += c;
            if (input.length() > limit()) {  // one Cyrillic letter makes the message shorter
                input = input.substring(0, input.length() - 1);
            }
        }
    }

    private void click() { minecraft.player.playSound(Registry.SOUND_MOBILE_KEY.get(), 0.3F, 1); }

    @Override
    public boolean charTyped(char c, int modifiers) {
        type(c);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> green();
            case GLFW.GLFW_KEY_BACKSPACE -> input = input.isEmpty() ? input : input.substring(0, input.length() - 1);
            case GLFW.GLFW_KEY_DOWN -> choose(1);
            case GLFW.GLFW_KEY_UP -> choose(-1);
            case GLFW.GLFW_KEY_DELETE -> delete();
            default -> { return super.keyPressed(key, scanCode, modifiers); }
        }
        return true;
    }

    private void delete() {
        if (page == Page.TEXT) {
            send(Action.DELETE, String.valueOf(index), "");
            go(Page.TEXTS);
        }
    }

    private void choose(int step) {
        int count = rows().size();
        chosen = count == 0 ? 0 : Math.floorMod(chosen + step, count);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        choose(vertical < 0 ? 1 : -1);
        return true;
    }

    private static boolean in(double x, double y, int bx, int by, int w, int h) { return x >= bx && x < bx + w && y >= by && y < by + h; }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = mouseX - left, y = mouseY - top;
        if (in(x, y, CALL_X, CALL_Y, CALL_W, CALL_H)) {
            click();
            green();
            return true;
        }
        if (in(x, y, END_X, CALL_Y, CALL_W, CALL_H)) {
            click();
            red();
            return true;
        }
        for (int i = 0; i < KEYS.length(); i++) {
            if (in(x, y, KEY_X[i % 3], KEY_Y[i / 3], KEY_W, KEY_H)) {
                click();
                type(KEYS.charAt(i));
                return true;
            }
        }
        if (in(x, y, LCD_X, LCD_Y + LINE, LCD_W, LCD_H - LINE) && memory().on()) {
            List<Row> rows = rows();
            int row = first(rows.size()) + (int) ((y - LCD_Y - LINE - 2) / LINE);
            if (page == Page.HOME && input.isEmpty() && !state().phase().isCall()) {
                go(Page.MENU);
            } else if (row < rows.size()) {
                rows.get(row).action.run();
            } else if (page == Page.TEXT && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                delete();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    // ---- Display ----

    private int first(int count) { return Math.max(0, Math.min(chosen - ROWS + 2, count - ROWS)); }

    private void print(GuiGraphics graphics, int row, Component text, int color) { print(graphics, row, text.getVisualOrderText(), color); }

    private void print(GuiGraphics graphics, int row, FormattedCharSequence text, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(left + LCD_X + 1, top + LCD_Y + row * LINE + (row > 0 ? 3 : 1), 0);
        graphics.pose().scale(SCALE, SCALE, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
    }

    /** The end of a long text, so that one sees what one writes. */
    private void paragraph(GuiGraphics graphics, int row, String text, boolean end) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), TEXT_WIDTH - 2);
        int room = ROWS + 1 - row, from = end ? Math.max(0, lines.size() - room) : Math.min(chosen, Math.max(0, lines.size() - room));
        for (int i = from; i < Math.min(lines.size(), from + room); i++) {
            print(graphics, row + i - from, lines.get(i), INK);
        }
    }

    private void status(GuiGraphics graphics, MobilePayload state) {
        int x = left + LCD_X, y = top + LCD_Y;
        for (int i = 0; i < 5; i++) {
            graphics.fill(x + 1 + i * 2, y + 6 - i, x + 2 + i * 2, y + 7, i < state.bars() ? INK : 0x30000000);
        }
        int charge = Rechargeable.percent(stack());
        graphics.fill(x + LCD_W - 13, y + 1, x + LCD_W - 1, y + 7, INK);
        graphics.fill(x + LCD_W - 12, y + 2, x + LCD_W - 2, y + 6, 0xFF718C6A);
        graphics.fill(x + LCD_W - 12, y + 2, x + LCD_W - 12 + charge / 10, y + 6, INK);
        graphics.pose().pushPose();
        graphics.pose().translate(x + 14, y + 1, 0);
        graphics.pose().scale(SCALE, SCALE, 1);
        graphics.drawString(font, state.network().isEmpty() ? "" : state.network(), 0, 0, INK, false);
        graphics.pose().popPose();
    }

    private void home(GuiGraphics graphics, MobilePayload state) {
        Phase phase = state.phase();
        Subscription subscription = stack().get(Registry.SUBSCRIPTION.get());
        if (subscription == null) {
            print(graphics, 2, text(model().isGsm() ? "no_sim" : "no_number"), INK);
        } else if (phase.isCall() || phase.isOver()) {
            print(graphics, 1, text("phase_" + phase.name().toLowerCase(java.util.Locale.ROOT)), INK);
            print(graphics, 3, Component.literal(memory().name(state.party())), INK);
        } else if (phase != Phase.READY) {
            print(graphics, 2, text("phase_" + (phase == Phase.OFF ? "no_network" : phase.name().toLowerCase(java.util.Locale.ROOT))), INK);
        } else {
            print(graphics, 1, text("own_number", subscription.number()), PALE);
        }
        if (!phase.isCall()) {
            print(graphics, 3, Component.literal(input + (input.isEmpty() || System.currentTimeMillis() / 400 % 2 == 0 ? "" : "_")), INK);
            long unread = memory().unread();
            print(graphics, 5, unread > 0 ? text("unread", unread) : text("menu"), unread > 0 ? INK : PALE);
        }
    }

    private void display(GuiGraphics graphics) {
        if (!memory().on() || Rechargeable.charge(stack()) <= 0) {
            return;
        }
        MobilePayload state = state();
        status(graphics, state);
        if (isGone()) {
            go(Page.HOME);
        }
        if (page == Page.HOME || state.phase() == Phase.INCOMING) {
            home(graphics, state);
            return;
        }
        String cursor = System.currentTimeMillis() / 400 % 2 == 0 ? "" : "_";
        switch (page) {
            case NEW_NAME, NEW_NUMBER, WRITE_TO -> {
                print(graphics, 1, text(page == Page.NEW_NAME ? "ask_name" : page == Page.WRITE_TO ? "ask_receiver" : "ask_number"), PALE);
                print(graphics, 3, Component.literal(input + cursor), INK);
            }
            case WRITE -> {
                print(graphics, 1, text("writing", memory().name(receiver), limit() - input.length()), PALE);
                paragraph(graphics, 2, input + cursor, true);
            }
            case TEXT -> {
                Memory.Text text = memory().texts().get(index);
                print(graphics, 1, Component.literal(memory().name(text.from())), PALE);
                paragraph(graphics, 2, text.text().isEmpty() ? text("call_me").getString() : text.text(), false);
            }
            default -> {
                List<Row> rows = rows();
                chosen = Math.min(chosen, Math.max(0, rows.size() - 1));
                if (rows.isEmpty()) {
                    print(graphics, 2, text("nothing"), PALE);
                }
                int from = first(rows.size());
                for (int i = from; i < Math.min(rows.size(), from + ROWS); i++) {
                    int row = i - from + 1;
                    if (i == chosen) {
                        graphics.fill(left + LCD_X, top + LCD_Y + row * LINE + 2, left + LCD_X + LCD_W, top + LCD_Y + (row + 1) * LINE + 2, INK);
                    }
                    print(graphics, row, rows.get(i).text, i == chosen ? 0xFF9CB890 : INK);
                }
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        if (stack().getItem() instanceof MobileItem) {
            display(graphics);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        graphics.blit(TEXTURE, left, top, U, V, WIDTH, HEIGHT);
    }
}
