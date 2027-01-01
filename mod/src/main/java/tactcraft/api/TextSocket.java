package tactcraft.api;

import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.mod.block.ForeignText;

/**
 * A serial port that talks in lines of text, with one caller at a time. The cable goes to a computer, to a telephone modem, which
 * then answers calls, or to a radio modem. Your block need not know which: it gets lines and prints lines.
 *
 * <p>On the radio a caller begins each line with the call sign of the block, and everybody on that frequency hears both sides. A
 * call sign proves nothing: anybody can set any.
 *
 * <p>Use it as a {@link SerialSocket}: return it from {@link SerialHost} and pass the same things on.
 *
 * @since API 1.1.0
 */
public interface TextSocket extends SerialSocket {
    /** How a caller got here. */
    enum Way { CABLE, TELEPHONE, RADIO }

    /** What answers. All is called on the server, in a tick. */
    interface Service {
        /** Somebody is there. At a cable that is with the first line, which follows. */
        void arrived();

        /** A line without its end, up to 120 printable ASCII characters; on the radio also without the call sign. */
        void line(String text);

        /** The caller hung up, closed the program, or said nothing for too long; or the cable or the power is gone. Not after {@link TextSocket#close}. */
        default void left() { }

        /** Whether it has power. Nobody can call it without. */
        default boolean isReady() { return true; }

        /** Seconds of silence after which the caller has to go. */
        default int patience() { return 300; }
    }

    /**
     * The mod places the socket on the back of the block and draws it. The block entity has to be a {@link SerialHost}.
     *
     * @param callSign for the radio: one to six capital letters and digits
     */
    static TextSocket create(BlockEntity owner, String callSign, Service service) { return new ForeignText(owner, null, callSign, service); }

    /** For a block whose own model shows the socket. */
    static TextSocket create(BlockEntity owner, SocketPlace place, String callSign, Service service) { return new ForeignText(owner, place, callSign, service); }

    /** Whether somebody is there. */
    boolean isBusy();

    /** How the caller got here, or null when nobody is there. */
    Way way();

    /** The call sign of a caller on the radio, otherwise null. */
    String caller();

    /**
     * Sends text to the caller; lines end with {@code \n}. Anything but printable ASCII becomes a question mark. It takes its time, 960
     * characters a second at a cable and less through a modem. Lost when nobody is there.
     */
    void print(String text);

    /** Whether characters come back as they are typed, as people expect and programs do not. On at first, and never on the radio. */
    void setEcho(boolean echo);

    /** Ends the conversation after what was printed. A telephone modem hangs up. */
    void close();

    /** The same as {@link #print}. */
    @Override
    void send(byte[] characters);
}
