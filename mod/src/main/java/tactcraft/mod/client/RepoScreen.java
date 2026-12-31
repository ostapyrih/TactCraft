package tactcraft.mod.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import tactcraft.archive.GitHub;
import tactcraft.archive.Publisher;

/** Asks the player before REPO does anything in their name on GitHub. In front of the picture of the computer. */
final class RepoScreen extends Screen {
    private static final int WIDTH = 290, LINE = 10, FILES = 6;
    private static final int PAPER = 0xFF202624, EDGE = 0xFF8C7F5E, TEXT = 0xFFE0E0E0, PALE = 0xFFA0A0A0, YELLOW = 0xFFFFE9A8;

    private enum Step { ASK, WORK, CODE, INSTALL }

    private final int id;
    private final Publisher.Task task;
    private Step step = Step.ASK;
    private GitHub.Code code;
    /** Whether the player wants another account than the saved one. */
    private volatile boolean other;
    private boolean answered;
    private volatile boolean stopped;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int left, top, boxHeight;

    RepoScreen(int id, Publisher.Task task) {
        super(Component.translatable("gui.tactcraft.repo"));
        this.id = id;
        this.task = task;
    }

    int id() { return id; }

    private void line(String key, Object... values) { lines.addAll(font.split(Component.translatable("gui.tactcraft.repo_" + key, values), WIDTH - 24)); }

    /** What comes from the server is no text to translate or to colour. */
    private void plain(String text) { lines.addAll(font.split(Component.literal(text.replaceAll("[^ -~]", "?")).withColor(YELLOW), WIDTH - 24)); }

    @Override
    protected void init() {
        lines.clear();
        List<Button> buttons = new ArrayList<>();
        switch (step) {
            case ASK -> {
                describe();
                buttons.add(button(CommonComponents.GUI_YES, this::start));
                if (task instanceof Publisher.Login && RepoClient.gitHub().login() != null) {
                    buttons.add(button(Component.translatable("gui.tactcraft.repo_other"), () -> {
                        other = true;
                        start();
                    }));
                }
                buttons.add(button(CommonComponents.GUI_NO, this::onClose));
            }
            case WORK -> {
                line("working");
                buttons.add(button(CommonComponents.GUI_CANCEL, this::onClose));
            }
            case CODE -> {
                line("code");
                plain(code.address());
                buttons.add(button(Component.translatable("gui.tactcraft.repo_open"), () -> {
                    minecraft.keyboardHandler.setClipboard(code.code());
                    Util.getPlatform().openUri(code.address());
                }));
                buttons.add(button(CommonComponents.GUI_CANCEL, this::onClose));
            }
            case INSTALL -> {
                line("install");
                buttons.add(button(Component.translatable("gui.tactcraft.repo_open"), () -> Util.getPlatform().openUri(GitHub.INSTALL)));
                buttons.add(button(Component.translatable("gui.tactcraft.repo_again"), this::start));
                buttons.add(button(CommonComponents.GUI_CANCEL, this::onClose));
            }
        }
        boxHeight = 64 + lines.size() * LINE + (step == Step.CODE ? 26 : 0);
        left = Math.max(4, TerminalScreen.middle(width) - WIDTH / 2);
        top = Math.max(4, (height - boxHeight) / 2);
        int size = (WIDTH - 24 - (buttons.size() - 1) * 6) / buttons.size();
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i);
            button.setRectangle(size, 20, left + 12 + i * (size + 6), top + boxHeight - 30);
            addRenderableWidget(button);
        }
    }

    private static Button button(Component text, Runnable action) { return Button.builder(text, b -> action.run()).build(); }

    private void describe() {
        switch (task) {
            case Publisher.Login x -> {
                if (RepoClient.gitHub().login() != null) {
                    line("known", RepoClient.gitHub().login());
                    line("beware");
                    return;
                }
                line("login");
            }
            case Publisher.Logout x -> line("logout");
            case Publisher.Create create -> {
                line("create");
                plain(create.repository() + ": " + create.title());
            }
            case Publisher.Commit commit -> {
                line("commit");
                plain(commit.address());
                plain("\"" + commit.message() + "\"");
                List<String> files = new ArrayList<>();
                commit.files().forEach((path, content) -> files.add("+ " + path + "  " + content.length));
                commit.deleted().forEach(path -> files.add("- " + path));
                files.stream().limit(FILES).forEach(this::plain);
                if (files.size() > FILES) {
                    line("more", files.size() - FILES);
                }
            }
        }
        String login = RepoClient.gitHub().login();
        if (login != null) {
            line("as", login);
        }
        line("beware");
    }

    private void go(Step next) {
        step = next;
        rebuildWidgets();
    }

    private void start() {
        go(Step.WORK);
        RepoClient.work(gitHub -> {
            if (stopped) {
                throw new Publisher.Problem("You stopped it.");
            }
            return switch (task) {
                case Publisher.Login x -> login(gitHub, shown -> minecraft.execute(() -> {
                    code = shown;
                    if (!answered) {
                        go(Step.CODE);
                    }
                }), () -> stopped);
                case Publisher.Logout x -> {
                    gitHub.logout();
                    yield "";
                }
                case Publisher.Create create -> gitHub.create(create);
                case Publisher.Commit commit -> gitHub.commit(commit);
            };
        }, (text, problem) -> {
            if (answered) {
                return;
            }
            if (problem instanceof GitHub.NotInstalled) {
                go(Step.INSTALL);
            } else {
                finish(problem == null, problem == null ? text : problem.getMessage());
            }
        });
    }

    /** The page of GitHub only when the saved key does not fit any more. */
    private String login(GitHub gitHub, Consumer<GitHub.Code> show, BooleanSupplier stopped) throws IOException, InterruptedException {
        String known = other || gitHub.login() == null ? null : gitHub.check();
        return known != null ? known : gitHub.login(show, stopped);
    }

    private void finish(boolean good, String text) {
        answer(good, text);
        close();
    }

    private void answer(boolean good, String text) {
        if (!answered) {
            answered = true;
            RepoClient.answer(id, good, text);
        }
    }

    private void close() {
        stopped = true;
        if (minecraft.screen == this) {
            minecraft.popGuiLayer();
        }
    }

    /** The command at the computer has ended. */
    void withdraw() {
        answered = true;
        close();
    }

    @Override
    public void onClose() { finish(false, step == Step.ASK ? "You said no." : "You stopped it. If it had begun already, look with REPO PULL."); }

    /** The whole pile of windows goes away, for example when the player dies. */
    @Override
    public void removed() {
        stopped = true;
        answer(false, "You stopped it.");
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x90000000);
        graphics.fill(left - 1, top - 1, left + WIDTH + 1, top + boxHeight + 1, EDGE);
        graphics.fill(left, top, left + WIDTH, top + boxHeight, PAPER);
        graphics.drawCenteredString(font, title, left + WIDTH / 2, top + 8, TEXT);
        int y = top + 24;
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, left + 12, y, step == Step.WORK ? PALE : TEXT);
            y += LINE;
        }
        if (step == Step.CODE) {
            graphics.pose().pushPose();
            graphics.pose().translate(left + WIDTH / 2f, y + 4, 0);
            graphics.pose().scale(2, 2, 1);
            graphics.drawCenteredString(font, code.code(), 0, 0, YELLOW);
            graphics.pose().popPose();
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
