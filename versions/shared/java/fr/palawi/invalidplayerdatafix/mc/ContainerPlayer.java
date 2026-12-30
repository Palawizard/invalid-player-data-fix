package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.data.Section;
import fr.palawi.invalidplayerdatafix.core.data.Slots;
import fr.palawi.invalidplayerdatafix.core.data.Unit;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** A loaded player whose stacks are in the containers of the inventory and the ender chest. */
class ContainerPlayer implements LoadedPlayer {
    protected final ServerPlayer player;
    private final CompoundTag tag;
    private final List<ItemStack> inventory;
    private final List<ItemStack> enderChest;

    ContainerPlayer(ServerPlayer player, CompoundTag tag) {
        this(player, tag, player.getInventory().getContainerSize());
    }

    /** @param inventorySize how many slots of the inventory container are saved under a slot number */
    ContainerPlayer(ServerPlayer player, CompoundTag tag, int inventorySize) {
        this.player = player;
        this.tag = tag;
        this.inventory = stacks(player.getInventory(), inventorySize);
        this.enderChest = stacks(
                player.getEnderChestInventory(), player.getEnderChestInventory().getContainerSize());
    }

    private static List<ItemStack> stacks(Container container, int size) {
        return IntStream.range(0, size).mapToObj(container::getItem).toList();
    }

    @Override
    public final boolean inWorld() {
        return player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    @Override
    public final NbtCompound data() {
        return GameNbt.toCore(tag);
    }

    @Override
    public final int dataVersion() {
        return GameCalls.dataVersion();
    }

    @Override
    public final Stack stack(Unit unit) {
        return loaded(unit)
                .map(stack -> SavedParts.fate(player, (NbtCompound) unit.payload(), stack))
                .orElse(Stack.KEPT);
    }

    @Override
    public final boolean itemExists(String id) {
        return GameCalls.itemExists(id);
    }

    @Override
    public final Optional<String> effectProblem(NbtCompound effect) {
        return SavedParts.effectProblem(player, effect);
    }

    @Override
    public final boolean entityTypeExists(String id) {
        return GameCalls.entityTypeExists(id);
    }

    @Override
    public final Optional<Throwable> attachmentFailure(String key) {
        return Optional.ofNullable(DecodeProblems.attachments(player).get(key));
    }

    @Override
    public final NbtCompound saved() {
        return GameNbt.toCore(GameCalls.saved(player));
    }

    @Override
    public final boolean stillInSlot(Unit unit) {
        return loaded(unit).filter(stack -> stack == current(unit)).isPresent();
    }

    @Override
    public void clearSlot(Unit unit) {
        container(unit).setItem(index(unit), ItemStack.EMPTY);
    }

    /** What the game loaded for this unit; empty when this version loads no such slot. */
    protected Optional<ItemStack> loaded(Unit unit) {
        if (unit.section() == Section.EQUIPMENT) {
            return Optional.empty();
        }
        List<ItemStack> stacks = unit.section() == Section.ENDER_CHEST ? enderChest : inventory;
        int index = index(unit);
        return index < stacks.size() ? Optional.of(stacks.get(index)) : Optional.empty();
    }

    /** What is now in the slot of a unit that {@link #loaded} knows. */
    protected ItemStack current(Unit unit) {
        return container(unit).getItem(index(unit));
    }

    private Container container(Unit unit) {
        return unit.section() == Section.ENDER_CHEST ? player.getEnderChestInventory() : player.getInventory();
    }

    private static int index(Unit unit) {
        return Slots.containerIndex(Integer.parseInt(unit.slot().orElseThrow()));
    }
}
