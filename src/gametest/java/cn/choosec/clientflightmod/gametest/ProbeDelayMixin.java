package cn.choosec.clientflightmod.gametest;

import cn.choosec.clientflightmod.ProbeDelay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ProbeDelayMixin {
    // Runs after the vanilla thread check, before the production correction interceptor.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;change()Lnet/minecraft/world/entity/PositionMoveRotation;"),
            order = 900, cancellable = true)
    private void delayProbe(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (ProbeDelay.intercept(packet, (ClientPacketListener) (Object) this)) ci.cancel();
    }
}
