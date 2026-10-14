package cn.choosec.clientflightmod.gametest;

import cn.choosec.clientflightmod.FlightPlacementGameTest;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public class BuildLimitObserverMixin {
    @Inject(method = "sendBuildLimitMessage", at = @At("HEAD"))
    private void observe(boolean upper, int limit, CallbackInfo ci) {
        FlightPlacementGameTest.buildLimitMessages++;
    }
}
