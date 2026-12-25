package tactcraft.mod.mobile;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.network.MobileActionPayload;
import tactcraft.mod.network.MobilePayload.Phase;
import tactcraft.mod.walkie.Rechargeable;
import tactcraft.telephone.Modem;
import tactcraft.telephone.Tone;

/**
 * What a computer finds at the data cable of a mobile telephone: a modem that calls over the air, and commands for its
 * messages, as in GSM 07.05 and 07.07.
 */
public final class DataPort implements Modem.Extension {
    /** Bits per second. The narrow channels of the first generation do not carry more. */
    private static final int GSM_SPEED = 9600, FM_SPEED = 1200;

    private final Modem modem = new Modem("SOTA DATA", this);
    private MobileSession session;
    private String receiver;
    private boolean busy;

    public Modem modem() { return modem; }

    /** Whether a telephone answers. */
    public boolean isAlive() { return session != null; }

    boolean isCalling() { return busy; }

    void detach() {
        if (session != null) {
            session = null;
            busy = false;
            receiver = null;
            modem.start();
            modem.takeOutput();
        }
    }

    /** Every tick, while a telephone that is on stands in the cradle. */
    void tick(MobileSession current) {
        session = current;
        Phase phase = session.phase();
        modem.limit(session.model().isGsm() ? GSM_SPEED : FM_SPEED);
        modem.tick(phase == Phase.INCOMING, switch (phase) {
            case READY -> Tone.DIAL;
            case RINGING -> Tone.RINGING;
            case BUSY, ENDED, NO_CHANNEL -> Tone.BUSY;
            case ERROR, ABSENT, LOST, PAGED -> Tone.ERROR;
            default -> Tone.OFF;
        }, session.peerModem());
        modem.takeDialled();
        String number = modem.called();
        if (!modem.isOffHook()) {
            if (busy) {
                busy = false;
                session.hangUp();
            }
        } else if (!busy && number != null && phase == Phase.READY) {
            busy = true;
            session.dial(number);
        } else if (!busy && phase == Phase.INCOMING) {
            busy = true;
            session.answer();
        }
    }

    // ---- What the telephone reports ----

    void sent(boolean good) { modem.say(good ? "+CMGS: 1\r\n\r\nOK" : "+CMS ERROR: 500"); }

    void messageCame() {
        if (!modem.isOffHook()) {
            modem.say("+CMTI: \"ME\",1");
        }
    }

    // ---- Commands ----

    private static String quoted(String text) { return "\"" + text + "\""; }

    private static String ascii(String text) { return text.replaceAll("[^ -~]", "?"); }

    private static int index(String text) { return text.matches("[0-9]{1,2}") ? Integer.parseInt(text) - 1 : -1; }

    private static String line(int index, Memory.Text text) {
        return (index < 0 ? "+CMGR: " : "+CMGL: " + (index + 1) + ",") + quoted(text.read() ? "REC READ" : "REC UNREAD") + "," + quoted(text.from())
                + "\r\n" + ascii(text.text());
    }

    @Override
    public String obey(String command) {
        if (session == null) {
            return null;
        }
        ItemStack stack = session.stack();
        Memory memory = MobileItem.memory(stack);
        int equals = command.indexOf('=');
        String value = equals < 0 ? "" : command.substring(equals + 1);
        boolean pages = session.model().isGsm() || !session.model().canCall();  // the first generation has no messages
        switch (equals < 0 ? command : command.substring(0, equals)) {
            case "+CSQ" -> {
                double dbm = session.dbm();
                return "+CSQ: " + (dbm < -113 ? 99 : Math.min(31, Math.round((dbm + 113) / 2))) + ",99";
            }
            case "+COPS?" -> { return "+COPS: 0" + (session.networkName().isEmpty() ? "" : ",0," + quoted(session.networkName())); }
            case "+CREG?" -> { return "+CREG: 0," + (session.network() != null ? session.isGuest() ? 5 : 1 : session.phase() == Phase.NOT_ALLOWED ? 3 : 2); }
            case "+CNUM" -> { return "+CNUM: ," + quoted(session.number()) + ",129"; }
            case "+CPIN?" -> { return "+CPIN: READY"; }
            case "+CBC" -> { return "+CBC: 1," + Rechargeable.percent(stack); }
            case "+CMGF?" -> { return "+CMGF: 1"; }
            case "+CMGF" -> { return value.equals("1") ? "" : null; }
            case "+CMGL" -> {
                StringBuilder all = new StringBuilder();
                List<Memory.Text> texts = memory.texts();
                for (int i = 0; i < texts.size(); i++) {
                    all.append(i == 0 ? "" : "\r\n").append(line(i, texts.get(i)));
                    memory = memory.read(i);
                }
                MobileItem.remember(stack, memory);
                return pages ? all.toString() : null;
            }
            case "+CMGR", "+CMGD" -> {
                int i = index(value);
                if (i < 0 || i >= memory.texts().size()) {
                    return null;
                }
                boolean read = command.startsWith("+CMGR");
                MobileItem.remember(stack, read ? memory.read(i) : memory.withoutText(i));
                return read ? line(-1, memory.texts().get(i)) : "";
            }
            case "+CMGS" -> {
                String number = value.replace("\"", "");
                if (!session.model().isGsm() || !number.matches("[0-9*#]{1," + Memory.LONGEST_NUMBER + "}")) {
                    return null;
                }
                receiver = number;
                return "";
            }
            default -> { return null; }
        }
    }

    @Override
    public boolean wantsText() { return receiver != null; }

    @Override
    public void text(String text) {
        String to = receiver;
        receiver = null;
        if (text == null) {
            modem.say("OK");
        } else if (session == null || text.isBlank() || text.length() > MobileActionPayload.limit(text)) {
            sent(false);
        } else {
            session.send(to, text.strip());
        }
    }
}
