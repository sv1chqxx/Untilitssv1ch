package dev.untilits;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

/** Лёгкий оверлей: 2D-рамки ESP и Tracers (линии из прицела). Один проход по сущностям, по одной заливке на линию. */
public final class Tracers {
    private static final float[] P = new float[3];

    private static final java.util.List<Entity> CAND = new java.util.ArrayList<>();
    private static int timer;

    private Tracers() { }

    /** Раз в несколько тиков собираем кандидатов (игроки/мобы/предметы в радиусе), чтобы не обходить всех сущностей каждый кадр. */
    public static void tick(MinecraftClient mc) {
        Cfg.Data d = Cfg.D;
        if (mc.world == null || mc.player == null || !(d.tracers || d.esp || d.espMobs || d.espItems || d.weak)) {
            CAND.clear();
            return;
        }
        if (timer-- > 0) return;
        timer = 3;
        CAND.clear();
        double r = Math.max(d.espRange, d.tracerRange);
        double r2 = r * r;
        int n = 0;
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || Esp.kind(e) == 0) continue;
            if (e.squaredDistanceTo(mc.player) > r2) continue;
            CAND.add(e);
            if (++n >= 300) break;
        }
    }

    public static void render(DrawContext c, MinecraftClient mc, float tp) {
        Cfg.Data d = Cfg.D;
        boolean anyEsp = d.esp || d.espMobs || d.espItems || d.weak;
        if ((!d.tracers && !anyEsp) || mc.world == null || mc.player == null) return;
        int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();
        float cx = sw / 2f, cy = sh / 2f;
        double espR2 = (double) d.espRange * d.espRange, trR2 = (double) d.tracerRange * d.tracerRange;
        for (int i = 0, n = CAND.size(); i < n; i++) {
            Entity e = CAND.get(i);
            if (e.isRemoved()) continue;
            int k = Esp.kind(e);
            if (k == 0) continue;
            double dist2 = e.squaredDistanceTo(mc.player);
            boolean box = anyEsp && dist2 <= espR2 && Esp.boxWanted(e, k);
            boolean tr = d.tracers && dist2 <= trR2
                    && (k == 1 || ((k == 2 || k == 3) ? d.tracersMobs : d.tracersItems));
            if (!box && !tr) continue;
            int col = 0xFF000000 | Esp.color(e);
            Vec3d lp = e.getLerpedPos(tp);
            double hw = e.getWidth() * 0.5, h = e.getHeight();
            if (box && !box(c, lp.x, lp.y, lp.z, hw, h, col, sw, sh)) box = false;
            if (tr && Projector.project(lp.x, lp.y + h * 0.5, lp.z, P)) {
                line(c, cx, cy, P[0], P[1], 0xE0000000 | (col & 0xFFFFFF));
            }
        }
    }

    private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    /** Точный 3D-каркас хитбокса (12 рёбер с обрезкой по ближней плоскости). @return true, если хоть одно ребро нарисовано. */
    public static boolean box(DrawContext c, double x, double y, double z, double hw, double h, int col, int sw, int sh) {
        double[][] v = new double[8][];
        for (int i = 0; i < 8; i++) v[i] = new double[]{x + ((i & 1) == 0 ? -hw : hw), y + ((i & 2) == 0 ? 0 : h), z + ((i & 4) == 0 ? -hw : hw)};
        float[] o = new float[4];
        boolean any = false;
        for (int[] e : EDGES) {
            double[] a = v[e[0]], b = v[e[1]];
            if (Projector.projectSegment(a[0], a[1], a[2], b[0], b[1], b[2], o)) { HudExtra.line(c, o[0], o[1], o[2], o[3], col); any = true; }
        }
        return any;
    }

    /** Линия одной повёрнутой заливкой (вместо сотен пикселей). Начало чуть отодвинуто от центра прицела. */
    public static void line(DrawContext c, float x0, float y0, float x1, float y1, int col) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 8f) return;
        float inset = 5f;
        x0 += dx / len * inset; y0 += dy / len * inset;
        len -= inset;
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x0, y0);
        m.rotate((float) Math.atan2(dy, dx));
        c.fill(0, 0, Math.min(4000, (int) len), 1, col);
        m.popMatrix();
    }
}
