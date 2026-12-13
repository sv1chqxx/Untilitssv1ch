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
        double e = 0.003, x0 = b.getX() - e, y0 = b.getY() - e, z0 = b.getZ() - e, x1 = b.getX() + 1 + e, y1 = b.getY() + 1 + e, z1 = b.getZ() + 1 + e;
        double[][] v = new double[8][];
        for (int i = 0; i < 8; i++) v[i] = new double[]{(i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1};
        int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        float[] o = new float[4];
        for (int[] ed : edges) {
            double[] p = v[ed[0]], q = v[ed[1]];
            if (Projector.projectSegment(p[0], p[1], p[2], q[0], q[1], q[2], o)) line(c, o[0], o[1], o[2], o[3], col);
        }
    }

    /** Отрезок с обрезкой по экрану (Лян-Барски), чтобы длинные рёбра вблизи не пропадали. */
    private static void line(DrawContext c, float x0, float y0, float x1, float y1, int col) {
        float w = c.getScaledWindowWidth() + 40f, h = c.getScaledWindowHeight() + 40f;
        float dx = x1 - x0, dy = y1 - y0, t0 = 0f, t1 = 1f;
        float[] p = {-dx, dx, -dy, dy}, q = {x0 + 20f, w - 20f - x0 + 20f - 20f, y0 + 20f, h - 20f - y0 + 20f - 20f};
        q[1] = (c.getScaledWindowWidth() + 20f) - x0; q[3] = (c.getScaledWindowHeight() + 20f) - y0;
        q[0] = x0 + 20f; q[2] = y0 + 20f;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < 1e-6f) { if (q[i] < 0) return; continue; }
            float r = q[i] / p[i];
            if (p[i] < 0) { if (r > t1) return; if (r > t0) t0 = r; } else { if (r < t0) return; if (r < t1) t1 = r; }
        }
        float ax = x0 + dx * t0, ay = y0 + dy * t0, bx = x0 + dx * t1, by = y0 + dy * t1;
        float len = (float) Math.hypot(bx - ax, by - ay);
        if (len < 0.5f) return;
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(ax, ay);
        m.rotate((float) Math.atan2(by - ay, bx - ax));
        c.fill(0, -1, (int) Math.ceil(len), 1, col);
        m.popMatrix();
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
