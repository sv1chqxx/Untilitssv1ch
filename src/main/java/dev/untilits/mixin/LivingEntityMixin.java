package dev.untilits.mixin;

import dev.untilits.Cfg;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Shadow private int jumpingCooldown;

    @Inject(method = "tickMovement", at = @At("HEAD"), require = 0)
    private void untilits$noJumpDelay(CallbackInfo ci) {
        if (Cfg.D.zeroJump && (Object) this == MinecraftClient.getInstance().player) jumpingCooldown = 0;
    }

    @Inject(method = "getHandSwingDuration", at = @At("RETURN"), cancellable = true, require = 0)
    private void untilits$swing(CallbackInfoReturnable<Integer> cir) {
        if (Cfg.D.swingOn && (Object) this == MinecraftClient.getInstance().player)
            cir.setReturnValue(Math.max(1, Math.round(cir.getReturnValue() * 100f / Cfg.D.swingSpeed)));
    }
}
