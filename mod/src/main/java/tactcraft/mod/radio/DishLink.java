package tactcraft.mod.radio;

import tactcraft.radio.Point;
import tactcraft.radio.Site;

/** A radio link between two dishes on 7 GHz. Their beams are so narrow that they disturb nobody. */
public final class DishLink extends Airwaves.Placed {
    private static final double MHZ = 7000;
    /** 100 mW, two dishes with 35 dB, and a receiver that needs -78 dBm. */
    private static final double BUDGET = 20 + 2 * 35 + 78;
    private static final int INTERVAL = 100;

    private final Airwaves air;
    private final Point to;
    private Site far;
    private int ticks;
    private volatile Double reserve;

    DishLink(Airwaves air, Point from, Point to) {
        air.super(from);
        this.air = air;
        this.to = to;
    }

    /** By how much the signal is stronger than needed, dB; null while it is not known. */
    public Double reserve() { return reserve; }

    @Override
    void start() { far = air.ether.addSite(to); }

    @Override
    void work() {
        if (ticks++ % INTERVAL == 0) {
            reserve = BUDGET - air.ether.linkLoss(site, far, MHZ);
        }
    }

    @Override
    void end() { }
}
