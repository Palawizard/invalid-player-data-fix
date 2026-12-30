package fr.palawi.invalidplayerdatafix.mixin;

import fr.palawi.invalidplayerdatafix.core.drops.DroppedException;
import fr.palawi.invalidplayerdatafix.mc.DecodeProblems;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Notices the attachments NeoForge skips while it loads a player, where it logs them (ADR-PDR-015). */
@Mixin(AttachmentHolder.class)
abstract class AttachmentHolderMixin {
    @ModifyArg(
            method =
                    "deserializeAttachments(Lnet/minecraft/world/level/storage/ValueInput;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;error(Ljava/lang/String;Ljava/lang/Object;)V"),
            index = 1)
    private Object invalidplayerdatafix$unknownKey(String message, Object key) {
        invalidplayerdatafix$skipped(
                key, new DroppedException("no attachment type is registered or saved under this key"));
        return key;
    }

    @ModifyArg(
            method =
                    "deserializeAttachments(Lnet/minecraft/world/level/storage/ValueInput;Ljava/util/function/Predicate;)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lorg/slf4j/Logger;error(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V"),
            index = 2)
    private Object invalidplayerdatafix$failedRead(String message, Object key, Object failure) {
        invalidplayerdatafix$skipped(key, (Throwable) failure);
        return failure;
    }

    @Unique
    private void invalidplayerdatafix$skipped(Object key, Throwable failure) {
        if ((Object) this instanceof ServerPlayer player) {
            DecodeProblems.attachment(player, String.valueOf(key), failure);
        }
    }
}
