package dev.untilits;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Hunger Bar, Crosshair, Toggle Sprint, Reach Display. */
public final class HudExtra {
    private static double reach;
    private static long reachAt;

    private HudExtra() { }

    public static void register() {
        HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, prev -> (ctx, tc) -> { if (Cfg.D.hungerBar) prev.render(ctx, tc); });
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, prev -> (ctx, tc) -> {
            if (Cfg.D.crossOn) drawCross(ctx); else prev.render(ctx, tc);
        });
    }

    private static void drawCross(DrawContext c) {
        int cx = c.getScaledWindowWidth() / 2, cy = c.getScaledWindowHeight() / 2;
        int len = 3 + Cfg.D.crossSize / 25, gap = Cfg.D.crossGap, col = 0xEEFFFFFF;
        c.fill(cx - gap - len, cy, cx - gap, cy + 1, col);
        c.fill(cx + gap + 1, cy, cx + gap + len + 1, cy + 1, col);
        c.fill(cx, cy - gap - len, cx + 1, cy - gap, col);
        c.fill(cx, cy + gap + 1, cx + 1, cy + gap + len + 1, col);
    }

    public static void tick(MinecraftClient mc) {
        if (Cfg.D.noHurtCam && mc.player != null) mc.player.hurtTime = 0;
        if (!Cfg.D.toggleSprint || mc.player == null || mc.currentScreen != null) return;
        PlayerEntity p = mc.player;
        if (mc.options.forwardKey.isPressed() && !p.isSneaking() && !p.horizontalCollision && p.getHungerManager().getFoodLevel() > 6) p.setSprinting(true);
    }

    public static void sendHotkey(int i) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.player.networkHandler == null) return;
        String t = Cfg.D.hkText[i].trim();
        if (t.isEmpty()) return;
        if (t.startsWith("/")) mc.player.networkHandler.sendChatCommand(t.substring(1));
        else mc.player.networkHandler.sendChatMessage(t);
    }

    public static void renderWorld(DrawContext c, MinecraftClient mc) {
        if (!Cfg.D.blockOutline || mc.world == null) return;
        if (!(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bhr) || bhr.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) return;
        net.minecraft.util.math.BlockPos b = bhr.getBlockPos();
        int col = Gfx.withAlpha(Gfx.hsv(Cfg.D.outlineHue / 360f, 0.7f, 1f), 235);
        float[][] pts = new float[8][];
        boolean[] ok = new boolean[8];
        for (int i = 0; i < 8; i++) {
            float[] o = new float[3];
            ok[i] = Projector.project(b.getX() + (i & 1), b.getY() + ((i & 2) >> 1), b.getZ() + ((i & 4) >> 2), o);
            pts[i] = o;
        }
        int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] e : edges) if (ok[e[0]] && ok[e[1]]) TargetEsp.seg(c, pts[e[0]][0], pts[e[0]][1], pts[e[1]][0], pts[e[1]][1], col);
    }

    public static void noteAttack(PlayerEntity p, Entity e) {
        Vec3d eye = p.getEyePos();
        Box b = e.getBoundingBox();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX)), y = Math.max(b.minY, Math.min(eye.y, b.maxY)), z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        reach = Math.sqrt(eye.squaredDistanceTo(x, y, z));
        reachAt = System.currentTimeMillis();
    }

    public static void render(DrawContext c, MinecraftClient mc) {
        if (!Cfg.D.reachHud || System.currentTimeMillis() - reachAt > 3000) return;
        String s = "Reach " + String.format(java.util.Locale.ROOT, "%.2f", reach);
        int w = Gfx.tw(s) + 12, x = c.getScaledWindowWidth() / 2 - w / 2, y = c.getScaledWindowHeight() / 2 + 16;
        Gfx.glass(c, x, y, w, 15, 6, false);
        Gfx.text(c, s, x + 6, y + 4, Gfx.TEXT);
    }
}
