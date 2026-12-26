package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * The 8042 of an AT with the keyboard and a PS/2 mouse behind it. It also holds two wires that have nothing to do with
 * keys: the gate of address line 20 and the reset line of the processor.
 */
final class KeyboardController {
    interface Wires {
        void setA20(boolean on);

        boolean isA20();

        void resetProcessor();
    }

    private static final int BUFFER = 64;
    /** Bytes come over a serial wire: the next one is never there at once. */
    private static final long BYTE_TIME = Pit8253.FREQUENCY / 1000;
    private static final int KEY_INTERRUPT = 1, MOUSE_INTERRUPT = 2, SYSTEM = 4, KEYS_OFF = 0x10, MOUSE_OFF = 0x20, TRANSLATE = 0x40;
    private static final int ACKNOWLEDGE = 0xFA, STREAMING = 0x20;

    private final Wires wires;
    private final ArrayDeque<Integer> keys = new ArrayDeque<>(), mouse = new ArrayDeque<>(), answers = new ArrayDeque<>();
    private int config, output;
    private boolean full, fromMouse;
    private long next = Card.NEVER;
    private int command;          // waits for its data byte
    private int keyCommand, mouseCommand;
    private boolean keysOn, mouseOn, hasMouse;
    private int sampleRate, resolution, scaling;
    private int buttons, moveX, moveY;

    KeyboardController(Wires wires) {
        this.wires = wires;
        reset();
    }

    void reset() {
        config = SYSTEM | TRANSLATE | KEYS_OFF | MOUSE_OFF;
        output = 0;
        full = fromMouse = false;
        next = Card.NEVER;
        command = keyCommand = mouseCommand = 0;
        keysOn = true;
        keys.clear();
        mouse.clear();
        answers.clear();
        resetMouse();
    }

    private void resetMouse() {
        mouseOn = false;
        sampleRate = 100;
        resolution = 2;
        scaling = 1;
        moveX = moveY = 0;
    }

    void setMouse(boolean connected) { hasMouse = connected; }

    // ---- The two devices ----

    void key(int code, long now) {
        if (keysOn && keys.size() < BUFFER) {
            keys.add(code);
            schedule(now);
        }
    }

    boolean hasKeys() { return !keys.isEmpty(); }

    /** @param x to the right @param y down @param pressed bit 0 left, bit 1 right, bit 2 middle */
    void moveMouse(int x, int y, int pressed, long now) {
        if (!hasMouse || !mouseOn) {
            buttons = pressed & 7;
            return;
        }
        moveX += x;
        moveY -= y;
        if (mouse.size() > 6 && (pressed & 7) == buttons) {
            return;  // the program is slow: the way adds up
        }
        buttons = pressed & 7;
        do {
            int dx = Math.clamp(moveX, -255, 255), dy = Math.clamp(moveY, -255, 255);
            moveX -= dx;
            moveY -= dy;
            mouse.add(8 | buttons | (dx < 0 ? 0x10 : 0) | (dy < 0 ? 0x20 : 0));
            mouse.add(dx & 0xFF);
            mouse.add(dy & 0xFF);
        } while ((moveX != 0 || moveY != 0) && mouse.size() < BUFFER);
        schedule(now);
    }

    private void keyByte(int value) {
        int before = keyCommand;
        keyCommand = 0;
        if (before != 0 && value < 0x80) {  // data of ED, F0 and F3
            keys.add(ACKNOWLEDGE);
            return;
        }
        keys.add(value == 0xEE ? 0xEE : ACKNOWLEDGE);
        switch (value) {
            case 0xED, 0xF0, 0xF3 -> keyCommand = value;
            case 0xF2 -> {
                keys.add(0xAB);
                keys.add(0x41);  // translated
            }
            case 0xF4 -> keysOn = true;
            case 0xF5 -> keysOn = false;
            case 0xFF -> {
                keysOn = true;
                keys.add(0xAA);
            }
            default -> { }
        }
    }

    private void mouseByte(int value) {
        if (!hasMouse) {
            return;
        }
        int before = mouseCommand;
        mouseCommand = 0;
        mouse.clear();
        mouse.add(ACKNOWLEDGE);
        if (before == 0xF3) {
            sampleRate = value;
        } else if (before == 0xE8) {
            resolution = value & 3;
        } else {
            switch (value) {
                case 0xE6 -> scaling = 1;
                case 0xE7 -> scaling = 2;
                case 0xE8, 0xF3 -> mouseCommand = value;
                case 0xE9 -> {
                    mouse.add((mouseOn ? STREAMING : 0) | (scaling == 2 ? 0x10 : 0)
                            | (buttons & 1) << 2 | (buttons & 4) >> 1 | (buttons & 2) >> 1);
                    mouse.add(resolution);
                    mouse.add(sampleRate);
                }
                case 0xF2 -> mouse.add(0);
                case 0xF4 -> mouseOn = true;
                case 0xF5 -> mouseOn = false;
                case 0xF6 -> resetMouse();
                case 0xFF -> {
                    resetMouse();
                    mouse.add(0xAA);
                    mouse.add(0);
                }
                default -> { }
            }
        }
    }

    // ---- The controller ----

    private boolean waiting() {
        return !answers.isEmpty() || (config & KEYS_OFF) == 0 && !keys.isEmpty() || (config & MOUSE_OFF) == 0 && !mouse.isEmpty();
    }

    private void schedule(long now) {
        if (!full && waiting()) {
            next = Math.min(next, now + 1);
        }
    }

    long nextEvent() { return next; }

    void run(long now) {
        if (next > now) {
            return;
        }
        next = Card.NEVER;
        fill();
    }

    private void fill() {
        if (full) {
            return;
        }
        if (!answers.isEmpty()) {
            output = answers.remove();
            fromMouse = false;
        } else if ((config & KEYS_OFF) == 0 && !keys.isEmpty()) {
            output = keys.remove();
            fromMouse = false;
        } else if ((config & MOUSE_OFF) == 0 && !mouse.isEmpty()) {
            output = mouse.remove();
            fromMouse = true;
        } else {
            return;
        }
        full = true;
    }

    boolean isKeyInterrupting() { return full && !fromMouse && (config & KEY_INTERRUPT) != 0; }

    boolean isMouseInterrupting() { return full && fromMouse && (config & MOUSE_INTERRUPT) != 0; }

    int readData(long now) {
        if (full) {
            full = false;
            next = waiting() ? now + BYTE_TIME : Card.NEVER;
        }
        return output;
    }

    int readStatus() { return (full ? 1 : 0) | SYSTEM | 0x10 | (full && fromMouse ? 0x20 : 0); }

    private void answer(int value) {
        answers.add(value);
        fill();
    }

    void writeCommand(int value, long now) {
        command = 0;
        switch (value) {
            case 0x20 -> answer(config);
            case 0x60, 0xD1, 0xD2, 0xD3, 0xD4 -> command = value;
            case 0xA7 -> config |= MOUSE_OFF;
            case 0xA8 -> config &= ~MOUSE_OFF;
            case 0xA9, 0xAB -> answer(0);
            case 0xAA -> answer(0x55);
            case 0xAD -> config |= KEYS_OFF;
            case 0xAE -> config &= ~KEYS_OFF;
            case 0xC0 -> answer(0x80);
            case 0xD0 -> answer(0xCD | (wires.isA20() ? 2 : 0));
            case 0xDD -> wires.setA20(false);
            case 0xDF -> wires.setA20(true);
            default -> {
                if (value >= 0xF0 && (value & 1) == 0) {
                    wires.resetProcessor();
                }
            }
        }
        schedule(now);
    }

    void writeData(int value, long now) {
        int waiting = command;
        command = 0;
        switch (waiting) {
            case 0x60 -> config = value;
            case 0xD1 -> {
                wires.setA20((value & 2) != 0);
                if ((value & 1) == 0) {
                    wires.resetProcessor();
                }
            }
            case 0xD2 -> answer(value);
            case 0xD3 -> mouse.add(value);
            case 0xD4 -> {
                config &= ~MOUSE_OFF;
                mouseByte(value);
            }
            default -> {
                config &= ~KEYS_OFF;
                keyByte(value);
            }
        }
        schedule(now);
    }

    void save(DataOutput out) throws IOException {
        for (ArrayDeque<Integer> queue : java.util.List.of(keys, mouse, answers)) {
            out.writeByte(queue.size());
            for (int value : queue) {
                out.writeByte(value);
            }
        }
        for (int value : new int[] {config, output, command, keyCommand, mouseCommand, sampleRate, resolution, scaling, buttons}) {
            out.writeByte(value);
        }
        out.writeInt(moveX);
        out.writeInt(moveY);
        out.writeBoolean(full);
        out.writeBoolean(fromMouse);
        out.writeBoolean(keysOn);
        out.writeBoolean(mouseOn);
        out.writeLong(next);
    }

    void load(DataInput in) throws IOException {
        for (ArrayDeque<Integer> queue : java.util.List.of(keys, mouse, answers)) {
            queue.clear();
            for (int count = in.readUnsignedByte(); count > 0; count--) {
                queue.add(in.readUnsignedByte());
            }
        }
        config = in.readUnsignedByte();
        output = in.readUnsignedByte();
        command = in.readUnsignedByte();
        keyCommand = in.readUnsignedByte();
        mouseCommand = in.readUnsignedByte();
        sampleRate = in.readUnsignedByte();
        resolution = in.readUnsignedByte();
        scaling = in.readUnsignedByte();
        buttons = in.readUnsignedByte();
        moveX = in.readInt();
        moveY = in.readInt();
        full = in.readBoolean();
        fromMouse = in.readBoolean();
        keysOn = in.readBoolean();
        mouseOn = in.readBoolean();
        next = in.readLong();
    }
}
