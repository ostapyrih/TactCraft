package tactcraft.mod.radio;

import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieSettings;

/** A block with the front panel of a radio. */
public interface TunableRadio {
    Band band();

    WalkieSettings settings();

    void tune(Band band, WalkieSettings settings);

    /** On the client: whether it is a jammer, whose knobs mean power and width. */
    boolean isJammer();
}
