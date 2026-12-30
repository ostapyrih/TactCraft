package tactcraft.mod.mobile;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.radio.DeviceConsole;
import tactcraft.telephone.HomeRegister;
import tactcraft.telephone.HomeRegister.Kind;
import tactcraft.telephone.HomeRegister.Sms;
import tactcraft.telephone.HomeRegister.Subscriber;

/** The rack with the home register. The broken block keeps its subscribers, as a disk would. */
public final class RegisterBlockEntity extends RackBlockEntity {
    private final HomeRegister home = new HomeRegister();
    private final DeviceConsole console = new DeviceConsole(words -> {
        String answer = home.command(words);
        setChanged();
        return answer;
    });

    public RegisterBlockEntity(BlockPos pos, BlockState state) { super(Registry.HOME_REGISTER_ENTITY.get(), pos, state, 1); }

    public HomeRegister home() { return home; }

    @Override
    double load() { return 220; }

    @Override
    void switched(boolean on) { }

    @Override
    void work() { }

    @Override
    protected void receive(byte[] characters) { send(console.receive(characters)); }

    @Override
    Component describe() { return Component.translatable("message.tactcraft.register_status", home.name(), home.all().size()); }

    /** Makes a SIM card, a telephone of the first generation or a pager a subscriber. */
    void issue(Player player, ItemStack stack) {
        Subscription old = stack.get(Registry.SUBSCRIPTION.get());
        Subscriber known = old == null ? null : home.get(old.id());
        if (!isOn()) {
            Cables.say(player, "radio_no_power");
            return;
        }
        if (known == null) {
            known = home.issue(stack.getItem() instanceof MobileItem item ? item.model() == MobileItem.Model.PAGER ? Kind.PAGER : Kind.PHONE : Kind.SIM);
            if (known == null) {
                Cables.say(player, "register_full");
                return;
            }
            setChanged();
            Subscription subscription = new Subscription(known.id(), known.number());
            if (stack.getCount() > 1) {
                ItemStack one = stack.split(1);
                one.set(Registry.SUBSCRIPTION.get(), subscription);
                player.getInventory().placeItemBackInInventory(one);
            } else {
                stack.set(Registry.SUBSCRIPTION.get(), subscription);
            }
            Cables.click(level, worldPosition, 1.4F);
        }
        player.displayClientMessage(Component.translatable("message.tactcraft.number_issued", known.number()), true);
    }

    // ---- Saving ----

    private CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", home.name());
        tag.putInt("first", home.first());
        ListTag partners = new ListTag();
        home.partners().forEach(name -> partners.add(StringTag.valueOf(name)));
        tag.put("partners", partners);
        ListTag list = new ListTag();
        for (Subscriber s : home.all()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", s.id());
            entry.putString("number", s.number());
            entry.putString("kind", s.kind().name());
            entry.putBoolean("barred", s.isBarred());
            ListTag waiting = new ListTag();
            for (Sms sms : s.waiting()) {
                CompoundTag text = new CompoundTag();
                text.putUUID("id", sms.id());
                if (sms.sender() != null) {
                    text.putUUID("sender", sms.sender());
                }
                text.putString("from", sms.from());
                text.putString("text", sms.text());
                waiting.add(text);
            }
            entry.put("waiting", waiting);
            list.add(entry);
        }
        tag.put("subscribers", list);
        return tag;
    }

    private void read(CompoundTag tag) {
        home.clear();
        if (tag.contains("name")) {
            home.setName(tag.getString("name"));
        }
        if (tag.contains("first")) {
            home.setFirst(tag.getInt("first"));
        }
        tag.getList("partners", Tag.TAG_STRING).forEach(name -> home.partners().add(name.getAsString()));
        for (Tag element : tag.getList("subscribers", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) element;
            List<Sms> waiting = new ArrayList<>();
            for (Tag message : entry.getList("waiting", Tag.TAG_COMPOUND)) {
                CompoundTag text = (CompoundTag) message;
                waiting.add(new Sms(text.hasUUID("id") ? text.getUUID("id") : UUID.randomUUID(),
                        text.hasUUID("sender") ? text.getUUID("sender") : null, text.getString("from"), text.getString("text")));
            }
            Kind kind = entry.getString("kind").equals("PAGER") ? Kind.PAGER : entry.getString("kind").equals("PHONE") ? Kind.PHONE : Kind.SIM;
            UUID id = entry.getUUID("id");
            home.add(new Subscriber(id, entry.getString("number"), kind, entry.getBoolean("barred"), waiting));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("home", write());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        read(tag.getCompound("home"));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!home.all().isEmpty()) {
            CompoundTag tag = new CompoundTag();
            tag.put("home", write());
            components.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        CustomData data = input.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.contains("home")) {
            read(data.copyTag().getCompound("home"));
        }
    }
}
