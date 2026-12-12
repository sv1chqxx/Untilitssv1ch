package dev.untilits.mixin;

import dev.untilits.Cfg;
import dev.untilits.Gfx;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fog Customizer: дальность тумана (все расстояния умножаются на коэффициент) и цвет. */
@Mixin(targets = "net.minecraft.client.render.fog.FogRenderer")
public abstract class FogMixin {
    private static final String M = "applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V";

    @Inject(method = M, at = @At("HEAD"), require = 0)
    private void untilits$fogColor(java.nio.ByteBuffer buf, int off, org.joml.Vector4f color, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        if (!Cfg.D.fogOn || !Cfg.D.fogTint) return;
        int rgb = Gfx.hsv(Cfg.D.fogHue / 360f, 0.55f, 0.95f);
        color.set(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, color.w);
    }

    private static float k(float v) { return Cfg.D.fogOn ? v * Cfg.D.fogPct / 100f : v; }

    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private float untilits$f0(float v) { return k(v); }
    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private float untilits$f1(float v) { return k(v); }
    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private float untilits$f2(float v) { return k(v); }
    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 3, require = 0)
    private float untilits$f3(float v) { return k(v); }
    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 4, require = 0)
    private float untilits$f4(float v) { return k(v); }
    @ModifyVariable(method = M, at = @At("HEAD"), argsOnly = true, ordinal = 5, require = 0)
    private float untilits$f5(float v) { return k(v); }
}
