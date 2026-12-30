package tactcraft.api;

/** A block entity of another mod with a serial port. */
public interface SerialHost {
    /** Always the same one, on the client too. Make it in the constructor. */
    SerialSocket serialSocket();
}
