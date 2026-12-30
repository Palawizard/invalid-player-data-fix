package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.drops.DropProbe.Stack;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;

/** Reads saved stacks and effects with the game's own methods, which say nothing of what they cannot read. */
final class SavedParts {
    private SavedParts() {}

    /** The stack, or an empty one when the game cannot read it. */
    static ItemStack whole(ServerPlayer player, Tag tag) {
        return ItemStack.of((CompoundTag) tag);
    }

    /**
     * What became of a saved stack for which the game loaded {@code loaded}. The game keeps the tag
     * of a stack as it is, so a container never loses an item here.
     */
    static Stack fate(ServerPlayer player, NbtCompound saved, ItemStack loaded) {
        return whole(player, GameNbt.toGame(saved)).isEmpty() && loaded.isEmpty()
                ? Stack.dropped("the game reads this stack as empty")
                : Stack.KEPT;
    }

    static Optional<String> effectProblem(ServerPlayer player, NbtCompound effect) {
        return MobEffectInstance.load(GameNbt.toGame(effect)) == null
                ? Optional.of("the game knows no such effect")
                : Optional.empty();
    }
}
