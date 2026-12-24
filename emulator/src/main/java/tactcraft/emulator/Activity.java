package tactcraft.emulator;

/**
 * How hard the parts of a machine worked during the last tick. It decides what they take from the power supply.
 *
 * @param cpu share of the time the processor executed instructions instead of waiting, 0 to 1
 * @param floppyMotors bit n is set while the motor of floppy drive n turns
 * @param hardDisk whether a hard disk moved its heads or transferred data
 */
public record Activity(double cpu, int floppyMotors, boolean hardDisk) {
    public static final Activity IDLE = new Activity(0, 0, false);

    public boolean floppyMotor(int drive) { return (floppyMotors >> drive & 1) != 0; }
}
