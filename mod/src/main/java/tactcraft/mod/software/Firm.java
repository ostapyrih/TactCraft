package tactcraft.mod.software;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The made-up companies that publish software. Their names are not translated. */
public enum Firm {
    MIDSOFT("MidSoft", 0x5C8DF0),
    OTAMAN("Otaman Computing", 0xE05050),
    BORSHLAND("Borshland", 0xC0455E),
    DZVIN("Dzvin Systems", 0xE0C040),
    HAYLOFT("Hayloft", 0x5DB85D),
    SOTA("Sota Telecom", 0xF0923C),
    VEZHA("Vezha Broadcast", 0xA070E0),
    NOVAK("Novak", 0xC03838),
    BLINCHYK("Blinchyk Labs", 0x40B8C8),
    PIXELON("Pixelon", 0xE84C3C),
    LABS("TactCraft Labs", 0xA8A8A8);

    private final String title;
    private final int color;

    Firm(String title, int color) {
        this.title = title;
        this.color = color;
    }

    public MutableComponent title() { return Component.literal(title).withColor(color); }

    /** How it is written in saves. */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Returns null for an unknown name. */
    static Firm byId(String id) {
        for (Firm firm : values()) {
            if (firm.id().equals(id)) {
                return firm;
            }
        }
        return null;
    }
}
