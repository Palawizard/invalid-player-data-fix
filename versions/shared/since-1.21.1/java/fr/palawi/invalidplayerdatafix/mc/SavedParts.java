package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.drops.DropProbe.Stack;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reads saved stacks and effects with the game's codecs, which say what they cannot read. */
final class SavedParts {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    private SavedParts() {}

    /** The stack, or an empty one when the game cannot read all of it. */
    static ItemStack whole(ServerPlayer player, Tag tag) {
        // Not ItemStack.parse, which also gives a stack that lost some of its content.
        DataResult<ItemStack> decoded = ItemStack.CODEC.parse(ops(player), tag);
        decoded.error()
                .ifPresent(error ->
                        LOGGER.warn("[{}] the game cannot read a restored stack: {}", ModInfo.MOD_ID, error.message()));
        return decoded.result().orElse(ItemStack.EMPTY);
    }

    /** What became of a saved stack for which the game loaded {@code loaded}. */
    static Stack fate(ServerPlayer player, NbtCompound saved, ItemStack loaded) {
        DataResult<ItemStack> decoded = ItemStack.CODEC.parse(ops(player), GameNbt.toGame(saved));
        if (decoded.error().isEmpty()) {
            return Stack.KEPT;
        }
        String problem = decoded.error().get().message();
        if (loaded.isEmpty()) {
            return Stack.dropped(problem);
        }
        ItemStack part = decoded.resultOrPartial().orElse(ItemStack.EMPTY);
        return ItemStack.isSameItem(loaded, part) ? Stack.keptInPart(problem, encoded(player, loaded)) : Stack.KEPT;
    }

    /** Empty when the game cannot save this stack either; its unknown item ids are looked for instead. */
    private static Optional<NbtCompound> encoded(ServerPlayer player, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(ops(player), stack).result().map(tag -> GameNbt.toCore((CompoundTag) tag));
    }

    static Optional<String> effectProblem(ServerPlayer player, NbtCompound effect) {
        DataResult<MobEffectInstance> decoded = MobEffectInstance.CODEC.parse(ops(player), GameNbt.toGame(effect));
        return decoded.resultOrPartial().isPresent()
                ? Optional.empty()
                : decoded.error().map(DataResult.Error::message);
    }

    private static DynamicOps<Tag> ops(ServerPlayer player) {
        return player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    }
}
