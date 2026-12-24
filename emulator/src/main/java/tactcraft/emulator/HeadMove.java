package tactcraft.emulator;

/**
 * The heads of a drive moved to another cylinder.
 *
 * @param drive number among the drives of its kind
 * @param cylinders how far
 * @param delayMillis when it started, counted from the start of the tick
 */
public record HeadMove(boolean hardDisk, int drive, int cylinders, int delayMillis) { }
