package cn.choosec.clientflightmod.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

//#if MC>=12104
import cn.choosec.clientflightmod.CollisionProbe;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif

@Mixin(Minecraft.class)
public abstract class FlightInteractionMixin {
    //#if MC>=12104
    @Shadow
    protected abstract void startUseItem();

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void clientFlightMod$waitForProbe(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        var player = client.player;
        if (player == null || client.gameMode == null || client.gameMode.isDestroying()
                || player.isHandsBusy() || !(client.hitResult instanceof BlockHitResult target)
                || target.getType() != HitResult.Type.BLOCK) return;
        if (!CollisionProbe.isAwaitingCorrection()) return;

        var level = client.level;
        ItemStack mainHand = player.getMainHandItem().copy();
        ItemStack offHand = player.getOffhandItem().copy();
        if (CollisionProbe.deferInteraction(() -> {
            if (client.player != player || client.level != level || !player.isAlive()
                    || client.isPaused()
                    //#if MC>=260300
                    //$$ || client.gui.screen() != null || client.gui.overlay() != null
                    //#else
                    || client.screen != null || client.getOverlay() != null
                    //#endif
                    || !ItemStack.matches(mainHand, player.getMainHandItem())
                    || !ItemStack.matches(offHand, player.getOffhandItem())
                    || !(client.hitResult instanceof BlockHitResult current)
                    || current.getType() != target.getType()
                    || !current.getBlockPos().equals(target.getBlockPos())
                    || current.getDirection() != target.getDirection()) return;
            startUseItem();
        })) ci.cancel();
    }
    //#endif
}
