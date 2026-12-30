package fr.palawi.invalidplayerdatafix.mixin;

import fr.palawi.invalidplayerdatafix.mc.DecodeProblems;
import net.minecraft.util.ProblemReporter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notices when the game reports data it could not read, or could only read in part (ADR-PDR-015). */
@Mixin(ProblemReporter.Collector.class)
abstract class ProblemCollectorMixin {
    @Inject(method = "report", at = @At("HEAD"))
    private void invalidplayerdatafix$countProblem(ProblemReporter.Problem problem, CallbackInfo ci) {
        DecodeProblems.reported();
    }
}
