package tactcraft.api;

/** A block entity of another mod with network sockets. */
public interface EthernetHost {
    /** Always the same ones, on the client too. Make them in the constructor. */
    EthernetSockets ethernetSockets();
}
