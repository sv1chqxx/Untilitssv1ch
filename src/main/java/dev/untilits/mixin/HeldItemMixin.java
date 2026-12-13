package dev.untilits.mixin;

import dev.untilits.Cfg;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** View Model (смещение предмета в руке) и Item Resize (размер). */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemMixin {
    private static boolean untilits$active() { return Cfg.D.vmOn || Cfg.D.itemResize || Cfg.D.vmPose != 0; }
    /** tx,ty,tz, rx,ry,rz — позы руки: катана, блок, низкая, высокая, боком, перевёрнутая. */
    private static final float[][] POSES = {{0,0,0,0,0,0}, {0.10f,-0.12f,-0.05f,18,-38,-32}, {-0.10f,0.06f,0,-12,22,38}, {0.14f,-0.28f,0.05f,32,0,-12}, {-0.05f,0.16f,-0.10f,-26,10,12}, {0.20f,0,-0.10f,0,-62,-22}, {0,-0.10f,0,180,0,0}};

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), require = 0)
    private void untilits$head(AbstractClientPlayerEntity player, float tickProgress, float pitch, Hand hand, float swing, ItemStack item, float equip, MatrixStack m, OrderedRenderCommandQueue q, int light, CallbackInfo ci) {
        if (!untilits$active()) return;
        m.push();
        float side = hand == Hand.MAIN_HAND ? 1f : -1f;
        if (Cfg.D.vmPose != 0) {
            float[] ps = POSES[Math.max(0, Math.min(6, Cfg.D.vmPose))];
            m.translate(side * ps[0], ps[1], ps[2]);
            m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(ps[3]));
            m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(side * ps[4]));
            m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(side * ps[5]));
        }
        if (Cfg.D.vmOn) m.translate(side * Cfg.D.vmX / 100.0, Cfg.D.vmY / 100.0, Cfg.D.vmZ / 100.0);
        if (Cfg.D.itemResize) { float s = Cfg.D.itemScale / 100f; m.scale(s, s, s); }
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"), require = 0)
    private void untilits$tail(AbstractClientPlayerEntity player, float tickProgress, float pitch, Hand hand, float swing, ItemStack item, float equip, MatrixStack m, OrderedRenderCommandQueue q, int light, CallbackInfo ci) {
        if (!untilits$active()) return;
        m.pop();
    }
}
