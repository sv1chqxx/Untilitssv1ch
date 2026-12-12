package dev.untilits.mixin;

import dev.untilits.Cfg;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Screen Stretch: растяжение картинки по горизонтали через матрицу проекции. */
@Mixin(GameRenderer.class)
public abstract class VisualsMixin {
    @Inject(method = "getBasicProjectionMatrix", at = @At("RETURN"), cancellable = true, require = 0)
    private void untilits$stretch(float fov, CallbackInfoReturnable<org.joml.Matrix4f> cir) {
        if (!Cfg.D.stretchOn || Cfg.D.stretchPct == 100) return;
        cir.setReturnValue(new org.joml.Matrix4f(cir.getReturnValue()).scale(Cfg.D.stretchPct / 100f, 1f, 1f));
    }
}
