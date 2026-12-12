package dev.untilits.mixin;

import dev.untilits.Cfg;
import dev.untilits.Gfx;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom Sky: цвет неба и скрытие солнца/луны/звёзд. */
@Mixin(targets = "net.minecraft.client.render.SkyRendering")
public abstract class SkyMixin {
    @ModifyVariable(method = "renderTopSky", at = @At("HEAD"), argsOnly = true, require = 0)
    private int untilits$skyColor(int color) {
        if (!Cfg.D.skyOn) return color;
        return (color & 0xFF000000) | (Gfx.hsv(Cfg.D.skyHue / 360f, 0.55f, 0.9f) & 0xFFFFFF);
    }

    @Inject(method = "renderCelestialBodies", at = @At("HEAD"), cancellable = true, require = 0)
    private void untilits$hideBodies(net.minecraft.client.util.math.MatrixStack m, float a, float b, float c, net.minecraft.world.MoonPhase p, float d, float e, CallbackInfo ci) {
        if (Cfg.D.skyOn && Cfg.D.skyHide) ci.cancel();
    }
}
