package tactcraft.mod.telephone;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.api.CallEvent;
import tactcraft.api.PayphoneEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.telephone.Tone;

/** A telephone and the player who holds its handset. The line feeds it, so it needs no mains. */
public final class PhoneBlockEntity extends BlockEntity implements LineDevice {
    /** The cord of the handset, in blocks. */
    private static final double CORD = 5;
    /** The bell rings one second in five. */
    private static final int RING_CYCLE = 100, RING = 20;
    /** Game ticks to turn the dial to the stop, and between two pulses: ten in a second. */
    private static final int PULL = 7, PULSE = 2, REST = 6;
    private static final int MOST_WAITING = 8, HOOK_TICKS = 4;

    /** Nobody holds two handsets. */
    private static final Map<Player, PhoneBlockEntity> HOLDING = new WeakHashMap<>();

    private final Line line = new Line(this);
    private UUID user;
    private Tone tone = Tone.OFF;
    private int ringTicks;
    /** Digits that wait for the dial to come back. */
    private final Queue<Character> waiting = new ArrayDeque<>();
    private char turning;
    private int turnTicks;
    private boolean talking;
    private long hungUp;
    /** Gold coins are the money of payphones. */
    public static final Item COIN = Items.GOLD_NUGGET;
    private static final int SECONDS_PER_COIN = 120, WARNING_TICKS = 200, MOST_COINS = 10;
    private UUID owner;
    /** Coins that wait for a call, and those that calls have used. */
    private int coins, box;
    private int paidTicks;
    private boolean incoming, free;
    private final CallMeter meter = new CallMeter();

    public PhoneBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PHONE_ENTITY.get(), pos, state);
    }

    private PhoneBlock.Kind kind() { return ((PhoneBlock) getBlockState().getBlock()).kind(); }

    // ---- Coins ----

    void setOwner(Player player) {
        owner = player.getUUID();
        setChanged();
    }

    void insertCoin(Player player, ItemStack stack) {
        if (!isHeldBy(player)) {
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_lift"), true);
        } else if (free) {
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_free"), true);
        } else if (coins >= MOST_COINS) {
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_full"), true);
        } else {
            coins++;
            stack.consume(1, player);
            play(SoundEvents.CHAIN_PLACE, 0.5F);
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_coins", coins, SECONDS_PER_COIN), true);
            setChanged();
        }
    }

    /** The owner takes the coins with a screwdriver. Others get nothing, not even the cable. Returns false when the box is empty. */
    boolean openCoinBox(Player player) {
        if (kind() != PhoneBlock.Kind.PAY) {
            return false;
        }
        if (owner != null && !owner.equals(player.getUUID()) && !player.isCreative()) {
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_locked"), true);
            return true;
        }
        if (box == 0) {
            return false;
        }
        player.displayClientMessage(Component.translatable("message.tactcraft.payphone_box", box), true);
        for (; box > 0; box -= Math.min(box, COIN.getDefaultMaxStackSize())) {
            player.getInventory().placeItemBackInInventory(new ItemStack(COIN, Math.min(box, COIN.getDefaultMaxStackSize())));
        }
        play(SoundEvents.CHAIN_BREAK, 0.6F);
        setChanged();
        return true;
    }

    /** The telephone is broken. */
    void dropCoins() {
        for (int left = box + coins; left > 0; left -= COIN.getDefaultMaxStackSize()) {
            Block.popResource(level, worldPosition, new ItemStack(COIN, Math.min(left, COIN.getDefaultMaxStackSize())));
        }
        box = coins = 0;
    }

    /** Coins that no call has used come back when the handset is down. */
    private void returnCoins(ServerPlayer player) {
        if (coins > 0) {
            ItemStack stack = new ItemStack(COIN, coins);
            coins = 0;
            if (player != null) {
                player.getInventory().placeItemBackInInventory(stack);
            } else if (!isRemoved()) {
                Block.popResource(level, worldPosition, stack);
            }
            setChanged();
        }
        paidTicks = 0;
    }

    /** Whoever calls pays from the moment somebody answers. Whoever is called does not. */
    private void charge(ServerPlayer player, boolean connected) {
        if (kind() != PhoneBlock.Kind.PAY || incoming || free || !connected) {
            return;
        }
        if (paidTicks == 0) {
            if (coins == 0) {
                if (player != null) {
                    player.displayClientMessage(Component.translatable("message.tactcraft.payphone_time_up"), true);
                }
                hangUp();
                return;
            }
            coins--;
            box++;
            paidTicks = SECONDS_PER_COIN * 20;
            play(SoundEvents.CHAIN_HIT, 0.5F);
            setChanged();
        }
        paidTicks--;
        if (paidTicks == WARNING_TICKS && coins == 0 && player != null) {
            player.displayClientMessage(Component.translatable("message.tactcraft.payphone_soon"), true);
            play(Registry.SOUND_BEEP.get(), 0.15F);
        }
    }

    /** What is in the box, for the owner. */
    public int coinsEarned() { return box; }

    /** Lifted again at once, the line still counts as put down for a moment, so that the exchange notices. */
    @Override
    public boolean isOffHook() { return user != null && level.getGameTime() - hungUp >= HOOK_TICKS; }

    @Override
    public Line link() { return line; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(PhoneBlock.FACING);
        return kind() == PhoneBlock.Kind.WALL ? new Socket(ExchangeSockets.place(facing, 8, 2, 14.3), Direction.DOWN, true)
                : new Socket(ExchangeSockets.place(facing, 8, 1.4, kind() == PhoneBlock.Kind.PAY ? 14.8 : 13.8), facing.getOpposite(), true);
    }

    public boolean isHeldBy(Player player) { return player.getUUID().equals(user); }

    public Tone tone() { return tone; }

    UUID user() { return user; }

    private void play(SoundEvent sound, float volume) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, 1);
    }

    private static void tell(ServerPlayer player, HandsetPayload payload) {
        if (player.connection.hasChannel(HandsetPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    void pickUp(ServerPlayer player) {
        PhoneBlockEntity other = HOLDING.get(player);
        if (other != null && other.isHeldBy(player)) {
            other.hangUp();
        }
        HOLDING.put(player, this);
        ExchangeBlockEntity exchange = line.exchange();
        incoming = exchange != null && exchange.isRinging(line());
        user = player.getUUID();
        free = kind() == PhoneBlock.Kind.PAY && NeoForge.EVENT_BUS.post(new PayphoneEvent(player, line.id())).isFree();
        tone = Tone.OFF;
        level.setBlockAndUpdate(worldPosition, getBlockState().setValue(PhoneBlock.OFF_HOOK, true));
        play(Registry.SOUND_PHONE_HOOK_UP.get(), 0.4F);
        tell(player, new HandsetPayload(true, tone, HandsetPayload.NO_KEY));
        if (exchangePos() == null) {
            player.displayClientMessage(Component.translatable("message.tactcraft.phone_no_line"), true);
        }
    }

    public void hangUp() {
        ServerPlayer player = player();
        if (player != null) {
            HOLDING.remove(player, this);
            tell(player, HandsetPayload.DOWN);
        }
        if (user != null) {
            Conversations.end(user);
        }
        meter.end();
        user = null;
        hungUp = level.getGameTime();
        waiting.clear();
        turnTicks = 0;
        talking = false;
        returnCoins(player);
        if (!isRemoved() && getBlockState().getValue(PhoneBlock.OFF_HOOK)) {
            level.setBlockAndUpdate(worldPosition, getBlockState().setValue(PhoneBlock.OFF_HOOK, false));
            play(Registry.SOUND_PHONE_HOOK_DOWN.get(), 0.4F);
        }
    }

    private ServerPlayer player() {
        return user != null && level.getPlayerByUUID(user) instanceof ServerPlayer player ? player : null;
    }

    /** @param key 0 to 9, * or # */
    public void press(char key) {
        if (kind() == PhoneBlock.Kind.PAY && !incoming && !free && coins == 0 && paidTicks == 0) {
            ServerPlayer caller = player();
            if (caller != null) {
                caller.displayClientMessage(Component.translatable("message.tactcraft.payphone_insert"), true);
            }
            return;
        }
        if (kind() == PhoneBlock.Kind.ROTARY) {
            if (waiting.size() < MOST_WAITING) {
                waiting.add(key);
            }
            return;
        }
        ServerPlayer player = player();
        if (player != null) {
            tell(player, new HandsetPayload(true, tone, key));
        }
        dialled(key);
    }

    private void dialled(char key) {
        ExchangeBlockEntity exchange = line.exchange();
        if (exchange != null) {
            exchange.digit(line(), key);
        }
    }

    void serverTick() {
        line.check();
        if (user != null) {
            ServerPlayer player = player();
            if (player == null || !player.isAlive() || player.isSpectator()
                    || !player.getEyePosition().closerThan(worldPosition.getCenter(), CORD)) {
                hangUp();
            }
        } else if (getBlockState().getValue(PhoneBlock.OFF_HOOK)) {
            hangUp();  // the player was gone when the world was loaded
        }
        ExchangeBlockEntity exchange = line.exchange();
        ring(exchange != null && exchange.isRinging(line()));
        if (user != null) {
            Lines.wake(level, exchangePos());
            turnDial();
            listen(exchange);
        }
    }

    private void ring(boolean ringing) {
        if (!ringing) {
            if (ringTicks % RING_CYCLE > 0 && ringTicks % RING_CYCLE < RING) {
                play(Registry.SOUND_PHONE_RING_END.get(), 0.8F);
            }
            ringTicks = 0;
            return;
        }
        if (ringTicks % RING_CYCLE == 0) {
            play(Registry.SOUND_PHONE_RING.get(), 1.5F);
        } else if (ringTicks % RING_CYCLE == RING) {
            play(Registry.SOUND_PHONE_RING_END.get(), 1.5F);
        }
        ringTicks++;
    }

    /** The digit reaches the exchange when the dial is back, after as many pulses as it says. */
    private void turnDial() {
        if (turnTicks == 0) {
            if (waiting.isEmpty()) {
                return;
            }
            turning = waiting.remove();
            play(Registry.SOUND_PHONE_DIAL.get(), 0.4F);
        }
        turnTicks++;
        int pulses = turning == '0' ? 10 : turning - '0', back = turnTicks - PULL;
        if (back >= 0 && back < pulses * PULSE && back % PULSE == 0) {
            play(Registry.SOUND_PHONE_PULSE.get(), 0.4F);
        } else if (back == pulses * PULSE) {
            dialled(turning);
        } else if (back >= pulses * PULSE + REST) {
            turnTicks = 0;
        }
    }

    private void listen(ExchangeBlockEntity exchange) {
        ServerPlayer player = player();
        if (player == null) {
            return;
        }
        LineDevice peer = exchange == null ? null : exchange.peer(line());
        Tone now = exchange == null ? Tone.OFF : peer instanceof PhoneModemBlockEntity modem && modem.isWhistling() ? Tone.CARRIER
                : exchange.tone(line());
        if (now != tone) {
            tone = now;
            tell(player, new HandsetPayload(true, tone, HandsetPayload.NO_KEY));
        }
        boolean connected = exchange != null && exchange.isConnected(line());
        if (connected && !incoming) {
            Component refusal = meter.talk(new CallEvent.Caller((ServerLevel) level, line.id(), user,
                    kind() == PhoneBlock.Kind.PAY ? CallEvent.Kind.PAYPHONE : CallEvent.Kind.LANDLINE));
            if (refusal != null) {
                player.displayClientMessage(refusal, true);
                hangUp();
                return;
            }
        } else {
            meter.end();
        }
        UUID other = peer instanceof PhoneBlockEntity phone ? phone.user : exchange == null ? null : exchange.mobileUser(line());
        if (other == null) {
            Conversations.end(user);
        } else {
            Conversations.join(user, other);
        }
        if (other != null && !talking && !ModList.get().isLoaded("voicechat")) {
            player.displayClientMessage(Component.translatable("message.tactcraft.no_voice"), true);
        }
        talking = other != null;
        charge(player, connected);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        line.save(tag);
        if (kind() == PhoneBlock.Kind.PAY) {
            tag.putInt("coins", coins);
            tag.putInt("box", box);
            if (owner != null) {
                tag.putUUID("owner", owner);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        line.load(tag);
        coins = tag.getInt("coins");
        box = tag.getInt("box");
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        line.save(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void setRemoved() {
        super.setRemoved();  // first, so that hanging up does not bring the block back
        if (level != null && !level.isClientSide && user != null) {
            hangUp();
        }
    }
}
