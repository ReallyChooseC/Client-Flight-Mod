package cn.choosec.clientflightmod.gametest;

import cn.choosec.clientflightmod.CollisionProbe;
import cn.choosec.clientflightmod.FlightPlacementGameTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CollisionProbe.class, remap = false)
public class ProbeObserverMixin {
    @Inject(method = "deferInteraction", at = @At("RETURN"))
    private static void observe(Runnable interaction, CallbackInfoReturnable<Boolean> cir) {
        FlightPlacementGameTest.deferCalls++;
        if (cir.getReturnValue()) FlightPlacementGameTest.deferredInteractions++;
    }
}
