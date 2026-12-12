package cn.choosec.clientflightmod.gametest;

import cn.choosec.clientflightmod.FlightPlacementGameTest;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public class PlacementObserverMixin {
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow public ServerPlayer player;
    @Unique private long flightGameTest$lastInteractionTick = Long.MIN_VALUE;
    @Unique private int flightGameTest$interactionsThisTick;

    @Inject(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;hasClientLoaded()Z"))
    private void observe(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        FlightPlacementGameTest.interactions++;
        if (awaitingPositionFromClient != null) FlightPlacementGameTest.pendingInteractions++;
        long tick = player.level().getGameTime();
        if (tick != flightGameTest$lastInteractionTick) {
            flightGameTest$lastInteractionTick = tick;
            flightGameTest$interactionsThisTick = 0;
        }
        FlightPlacementGameTest.maxInteractionsPerServerTick = Math.max(
                FlightPlacementGameTest.maxInteractionsPerServerTick, ++flightGameTest$interactionsThisTick);
    }
}
