package tactcraft.mod.block;

import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.api.SocketPlace;
import tactcraft.api.TextSocket;
import tactcraft.archive.ArchivePort.Kind;
import tactcraft.archive.Conversation;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.telephone.PhoneModemBlockEntity;
import tactcraft.mod.walkie.ChargerBlockEntity;

/** The serial port of a block of another mod that talks in lines. */
public final class ForeignText extends ForeignSerial implements TextSocket {
    /** At 9600 baud, in a twentieth of a second. */
    private static final int CHARACTERS = 48;

    private final Service service;
    private final Conversation conversation;

    public ForeignText(BlockEntity owner, SocketPlace place, String callSign, Service service) {
        super(owner, place, characters -> { });
        this.service = service;
        conversation = new Conversation(callSign, new Conversation.Listener() {
            @Override
            public void arrived(Kind way, String caller) { service.arrived(); }

            @Override
            public void line(String text) { service.line(text); }

            @Override
            public void left() { service.left(); }

            @Override
            public int patience() { return service.patience(); }
        });
    }

    /** What the cable leads to; nothing also when that has no power. */
    static Kind kind(SerialPeer peer, int lines) {
        boolean telephone = peer instanceof PhoneModemBlockEntity || peer instanceof ChargerBlockEntity, radio = peer instanceof RadioModemBlockEntity;
        return peer == null || (telephone || radio) && (lines & SerialEvent.DSR) == 0 ? Kind.NOTHING
                : telephone ? Kind.TELEPHONE : radio ? Kind.RADIO : Kind.COMPUTER;
    }

    @Override
    public void tick() {
        super.tick();
        SerialPeer peer = other();
        int lines = peer == null ? 0 : peer.linesFrom(cable(0).port());
        Kind kind = service.isReady() ? kind(peer, lines) : Kind.NOTHING;
        conversation.tick(kind, (lines & SerialEvent.DCD) != 0, (lines & SerialEvent.DSR) != 0);
        if (kind != Kind.NOTHING && (kind == Kind.COMPUTER || (lines & SerialEvent.CTS) != 0)) {
            super.send(conversation.takeOutput(CHARACTERS));
        }
    }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        if (service.isReady()) {
            SerialPeer peer = other();
            conversation.receive(SerialDeviceBlockEntity.characters(events), peer != null && (peer.linesFrom(cable(0).port()) & SerialEvent.DCD) != 0);
        }
    }

    /** A cable to a computer carries what a null modem carries. */
    @Override
    public int linesFrom(int port) {
        return !service.isReady() ? 0 : SerialEvent.CTS | (conversation.isReady() ? SerialEvent.DSR | SerialEvent.DCD : 0);
    }

    @Override
    protected void cableChanged() { conversation.reset(); }

    @Override
    public boolean isBusy() { return way() != null; }

    @Override
    public Way way() {
        return switch (conversation.way()) {
            case NOTHING -> null;
            case COMPUTER -> Way.CABLE;
            case TELEPHONE -> Way.TELEPHONE;
            case RADIO -> Way.RADIO;
        };
    }

    @Override
    public String caller() { return conversation.caller(); }

    @Override
    public void print(String text) { conversation.print(text); }

    @Override
    public void send(byte[] characters) { print(new String(characters, StandardCharsets.ISO_8859_1)); }

    @Override
    public void setEcho(boolean echo) { conversation.setEcho(echo); }

    @Override
    public void close() { conversation.close(); }
}
