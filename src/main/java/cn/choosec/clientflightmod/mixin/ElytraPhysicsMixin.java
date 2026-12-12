package cn.choosec.clientflightmod.mixin;

import cn.choosec.clientflightmod.ReflectionCache;
//#if MC<=12101
//$$ import net.minecraft.client.Minecraft;
//$$ import net.minecraft.client.Options;
//#endif
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static cn.choosec.clientflightmod.ClientFlightMod.*;
import static cn.choosec.clientflightmod.Elytra.*;

@Mixin(LivingEntity.class)
public class ElytraPhysicsMixin {
    @Inject(method = "isFallFlying", at = @At("RETURN"), cancellable = true)
    private void clientFlightMod$preferOrdinaryFlight(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof LocalPlayer player
                && player.getAbilities().mayfly && player.getAbilities().flying) {
            // Preserve the server's glide flag so gliding can resume when local flight ends.
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void onTravel(Vec3 movementInput, CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer player
                && elytraToggle && player.getAbilities().mayfly && player.isFallFlying()) {
            ci.cancel();
            handleElytraMovement(player);
        }
    }

    @Unique
    private static void handleElytraMovement(LocalPlayer player) {
        boolean freeCameraActive = false;
        if (ReflectionCache.isInitialized()) {
            try {
                Object cameraInstance = ReflectionCache.getGetCameraMethod().invoke(null);
                freeCameraActive = cameraInstance != null;
            } catch (Exception e) {
                LOGGER.debug("Failed to check camera status", e);
            }
        }

        //#if MC>12101
        boolean sprinting = checkPermanentSprint() || player.input.keyPresses.sprint();
        float forward = 0.0f;
        if (player.input.keyPresses.forward() != player.input.keyPresses.backward()) {
            forward = player.input.keyPresses.forward() ? 1.0f : -1.0f;
        }
        float sideways = 0.0f;
        if (player.input.keyPresses.left() != player.input.keyPresses.right()) {
            sideways = player.input.keyPresses.left() ? 1.0f : -1.0f;
        }
        //#else
        //$$ Options options = Minecraft.getInstance().options;
        //$$ boolean sprinting = checkPermanentSprint() || options.keySprint.isDown();
        //$$ float forward = player.input.forwardImpulse;
        //$$ float sideways = player.input.leftImpulse;
        //#endif

        Vec3 horizontal = Vec3.ZERO;
        if (forward != 0 || sideways != 0) {
            float yaw = (float) Math.toRadians(player.getYRot());
            Vec3 dir = new Vec3(
                    -Mth.sin(yaw) * forward + Mth.cos(yaw) * sideways,
                    0,
                    Mth.cos(yaw) * forward + Mth.sin(yaw) * sideways
            ).normalize();
            horizontal = dir.scale(calculateSpeed(sprinting, true));
        }

        double vertical = 0;
        if (!freeCameraActive) {
            float verticalways = 0.0f;
            //#if MC>12101
            if (player.input.keyPresses.jump() != player.input.keyPresses.shift()) {
                verticalways = player.input.keyPresses.jump() ? 1.0f : -1.0f;
            //#else
            //$$ if (player.input.jumping != player.input.shiftKeyDown) {
            //$$     verticalways = player.input.jumping ? 1.0f : -1.0f;
            //#endif
            }
            vertical = calculateSpeed(false, false) * VERTICAL_RATIO * verticalways;
        }

        player.setDeltaMovement(horizontal.add(0, vertical, 0));
        //#if MC>=260300
        //$$ player.syncVelocity = true;
        //#else
        player.hurtMarked = true;
        //#endif

        player.move(MoverType.SELF, player.getDeltaMovement());
    }
}
