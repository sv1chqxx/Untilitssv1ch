package dev.untilits.mixin;

import dev.untilits.Particles;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ловит статус 35 (сработал тотем бессмертия) для эффекта частиц. */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class TotemMixin {
    @Inject(method = "onEntityStatus", at = @At("HEAD"), require = 0)
    private void untilits$totem(EntityStatusS2CPacket packet, CallbackInfo ci) {
        try {
            if (packet.getStatus() == 35) {
                var mc = net.minecraft.client.MinecraftClient.getInstance();
                if (mc.world != null) {
                    var e = packet.getEntity(mc.world);
                    if (e != null) Particles.onTotem(e);
                }
            }
        } catch (Throwable ignored) { }
    }
}
