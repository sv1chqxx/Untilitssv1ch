package dev.untilits;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/** 3D-сцены убийства: автобус, из которого двое забирают тело, и FPV-дрон, влетающий в цель и взрывающийся. Рисуются полигонами по проекции. */
public final class Kill3D {
    private record Scene(boolean bus, double x, double y, double z, double yaw, long start, long dur, long seed, java.util.UUID id, net.minecraft.entity.player.SkinTextures skin, int shirt, int pants) { }
    private static final List<Scene> SCENES = new ArrayList<>();
    private static boolean boomed;
    private static final float[] A = new float[3], B = new float[3], C = new float[3], D = new float[3];

    private Kill3D() { }

    private static int armorRgb(net.minecraft.item.ItemStack st, int fb) {
        if (st == null || st.isEmpty()) return fb;
        String id = net.minecraft.registry.Registries.ITEM.getId(st.getItem()).getPath();
        if (id.contains("netherite")) return 0x4A3F46;
        if (id.contains("diamond")) return 0x3DDCD0;
        if (id.contains("iron")) return 0xD0D0D0;
        if (id.contains("gold")) return 0xF2C73A;
        if (id.contains("chainmail")) return 0x8C8C8C;
        if (id.contains("copper")) return 0xC77B58;
        if (id.contains("leather")) return 0xA06540;
        return fb;
    }

    /** Аварийно убрать все сцены (например, когда игрок получил урон). */
    public static void panic() { SCENES.clear(); }

    public static boolean hides(net.minecraft.entity.Entity e) {
        if (SCENES.isEmpty()) return false;
        long now = System.currentTimeMillis();
        for (Scene s : SCENES) if (s.bus && s.id != null && s.id.equals(e.getUuid()) && now - s.start < s.dur) return true;
        return false;
    }

    public static void start(boolean bus, double x, double y, double z, double yaw, net.minecraft.entity.Entity victim) {
        while (SCENES.size() >= 2) SCENES.remove(0);
        java.util.UUID id = victim != null ? victim.getUuid() : null;
        int hue = id == null ? 0 : (id.hashCode() & 0xFFFF);
        int shirt = Gfx.hsv((hue % 360) / 360f, 0.55f, 0.75f) & 0xFFFFFF, pants = Gfx.hsv(((hue / 7) % 360) / 360f, 0.45f, 0.4f) & 0xFFFFFF;
        if (victim instanceof net.minecraft.entity.LivingEntity le) {
            shirt = armorRgb(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST), shirt);
            pants = armorRgb(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS), pants);
        }
        net.minecraft.entity.player.SkinTextures skin = victim instanceof net.minecraft.client.network.AbstractClientPlayerEntity ap ? ap.getSkin() : null;
        long dur = (long) ((bus ? Cfg.D.killBusDur : Cfg.D.killFpvDur) * 1000L);
        SCENES.add(new Scene(bus, x, y, z, yaw, System.currentTimeMillis(), dur, System.nanoTime() & 0xFFFF, id, skin, shirt, pants));
    }

    /** Поза камеры дрона {x,y,z,yawDeg,pitchDeg} или null, если камера дрона не активна. */
    public static double[] camPose() {
        if (!Cfg.D.killCam || !Cfg.D.killFx) return null;
        var pl = MinecraftClient.getInstance().player;
        if (pl != null && pl.hurtTime > 0) { SCENES.clear(); return null; }
        long now = System.currentTimeMillis();
        for (Scene s : SCENES) {
            if (s.bus || now - s.start > s.dur) continue;
            double D = s.dur / 1000.0, flight = D * 0.72;
            double t = Math.min((now - s.start) / 1000.0, flight - 0.01);
            double[] p = dronePos(s, t), q = dronePos(s, t + 0.05);
            double dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
            // смотрим на цель, чуть смещаясь по курсу полёта
            double tx = s.x - p[0], ty = s.y + 1.0 - p[1], tz = s.z - p[2];
            double h = Math.sqrt(tx * tx + tz * tz);
            return new double[]{p[0], p[1], p[2], Math.toDegrees(Math.atan2(-tx, tz)), Math.toDegrees(-Math.atan2(ty, h))};
        }
        return null;
    }

    private static double[] dronePos(Scene s, double t) {
        double flight = s.dur / 1000.0 * 0.72;
        java.util.Random rnd = new java.util.Random(s.seed);
        double ang = rnd.nextDouble() * Math.PI * 2;
        double sx = s.x + Math.cos(ang) * 26, sz = s.z + Math.sin(ang) * 26, sy = s.y + 12;
        double u = Math.min(1.0, t / flight), e = Math.pow(u, 1.55), wob = (1 - u) * 0.9;
        return new double[]{lerp(sx, s.x, e) + Math.sin(u * 11) * wob * Math.cos(ang + 1.57), lerp(sy, s.y + 1.0, e) + Math.sin(u * 9 + 1) * wob * 0.5, lerp(sz, s.z, e) + Math.sin(u * 11) * wob * Math.sin(ang + 1.57)};
    }

    public static void clear() { SCENES.clear(); }

    // ======================================================= меш / полигоны

    private record Face(float[] xs, float[] ys, float depth, int col, boolean edge) { }

    private static final class Frame {
        double ox, oy, oz, yaw, pitch;
        Frame(double ox, double oy, double oz, double yaw, double pitch) { this.ox = ox; this.oy = oy; this.oz = oz; this.yaw = yaw; this.pitch = pitch; }
        double[] w(double x, double y, double z) {
            double cp = Math.cos(pitch), sp = Math.sin(pitch);
            double y1 = y * cp - z * sp, z1 = y * sp + z * cp;
            double cy = Math.cos(yaw), sy = Math.sin(yaw);
            double x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
            return new double[]{ox + x2, oy + y1, oz + z2};
        }
    }

    private static final int[][] QUADS = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
    private static final double LX = 0.35, LY = 0.85, LZ = 0.4;

    private static final class Mesh {
        final List<Face> faces = new ArrayList<>();

        /** Бокс с центром (cx,cy,cz) и полуразмерами; swing — поворот вокруг оси X в точке (pvx,pvy,pvz). */
        void box(Frame f, double cx, double cy, double cz, double hx, double hy, double hz, double swing, double pvx, double pvy, double pvz, int rgb) {
            double[][] v = new double[8][];
            double cs = Math.cos(swing), sn = Math.sin(swing);
            for (int i = 0; i < 8; i++) {
                double x = cx + ((i & 1) == 0 ? -hx : hx), y = cy + ((i & 2) == 0 ? -hy : hy), z = cz + ((i & 4) == 0 ? -hz : hz);
                double ry = y - pvy, rz = z - pvz;
                double y2 = pvy + ry * cs - rz * sn, z2 = pvz + ry * sn + rz * cs;
                v[i] = f.w(x, y2, z);
                v[i][2] = v[i][2];
                double[] wv = f.w(x, y2, z2);
                v[i] = wv;
            }
            double mx = 0, my = 0, mz = 0;
            for (double[] p : v) { mx += p[0]; my += p[1]; mz += p[2]; }
            mx /= 8; my /= 8; mz /= 8;
            double camX = Projector.camX(), camY = Projector.camY(), camZ = Projector.camZ();
            for (int[] q : QUADS) {
                double[] p0 = v[q[0]], p1 = v[q[1]], p2 = v[q[2]];
                double ux = p1[0] - p0[0], uy = p1[1] - p0[1], uz = p1[2] - p0[2];
                double wx = p2[0] - p0[0], wy = p2[1] - p0[1], wz = p2[2] - p0[2];
                double nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
                double fcx = (p0[0] + v[q[2]][0]) / 2, fcy = (p0[1] + v[q[2]][1]) / 2, fcz = (p0[2] + v[q[2]][2]) / 2;
                if (nx * (fcx - mx) + ny * (fcy - my) + nz * (fcz - mz) < 0) { nx = -nx; ny = -ny; nz = -nz; }
                if (nx * (camX - fcx) + ny * (camY - fcy) + nz * (camZ - fcz) <= 0) continue;   // обратная грань
                double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nl < 1e-9) continue;
                double lit = (nx * LX + ny * LY + nz * LZ) / nl;
                double shade = 0.58 + 0.42 * Math.max(0, lit);
                int r = (int) (((rgb >> 16) & 255) * shade), g = (int) (((rgb >> 8) & 255) * shade), b = (int) ((rgb & 255) * shade);
                float[] xs = new float[4], ys = new float[4];
                float depth = 0;
                boolean ok = true;
                float[] o = new float[3];
                for (int k = 0; k < 4; k++) {
                    double[] p = v[q[k]];
                    if (!Projector.project(p[0], p[1], p[2], o)) { ok = false; break; }
                    xs[k] = o[0]; ys[k] = o[1]; depth += o[2];
                }
                if (!ok) continue;
                faces.add(new Face(xs, ys, depth / 4f, 0xFF000000 | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b), true));
            }
        }

        void draw(DrawContext c) {
            faces.sort((a, b) -> Float.compare(b.depth, a.depth));
            int s = Math.max(1, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
            int sh = c.getScaledWindowHeight() * s, sw = c.getScaledWindowWidth() * s;
            var mx = c.getMatrices();
            mx.pushMatrix();
            mx.scale(1f / s, 1f / s);
            for (Face f : faces) {
                float minY = Math.min(Math.min(f.ys[0], f.ys[1]), Math.min(f.ys[2], f.ys[3])) * s;
                float maxY = Math.max(Math.max(f.ys[0], f.ys[1]), Math.max(f.ys[2], f.ys[3])) * s;
                if (maxY - minY < 0.8f) continue;
                int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(sh - 1, (int) Math.ceil(maxY));
                int step = Math.max(1, (y1 - y0) / 26);
                for (int y = y0; y <= y1; y += step) {
                    double yc = (y + 0.5 * step) / s, lo = 1e9, hi = -1e9;
                    for (int e = 0; e < 4; e++) {
                        int n = (e + 1) & 3;
                        double ya = f.ys[e], yb = f.ys[n];
                        if ((ya <= yc && yb > yc) || (yb <= yc && ya > yc)) {
                            double x = f.xs[e] + (yc - ya) * (f.xs[n] - f.xs[e]) / (yb - ya);
                            if (x < lo) lo = x;
                            if (x > hi) hi = x;
                        }
                    }
                    if (hi > lo) {
                        int xa = Math.max(0, (int) Math.floor(lo * s)), xb = Math.min(sw, (int) Math.ceil(hi * s));
                        if (xb > xa) c.fill(xa, y, xb, y + step, f.col);
                    }
                }
            }
            mx.popMatrix();
        }
    }

    // ======================================================= фигуры

    private static void figure(Mesh m, Frame f, int shirt, int pants, int skin, double swing, double armSwing) { figure(m, f, shirt, pants, skin, swing, armSwing, false); }

    private static void figure(Mesh m, Frame f, int shirt, int pants, int skin, double swing, double armSwing, boolean army) {
        m.box(f, 0, 1.75, 0, .25, .25, .25, 0, 0, 0, 0, skin);
        if (army) {
            m.box(f, 0, 1.93, 0, .29, .14, .29, 0, 0, 0, 0, 0x3F4A2B);       // каска
            m.box(f, 0, 1.2, .14, .27, .3, .03, 0, 0, 0, 0, 0x5C5237);       // разгрузка
            m.box(f, 0, .06, 0, .27, .06, .16, 0, 0, 0, 0, 0x1A1A1A);        // берцы
        }
        m.box(f, 0, 1.125, 0, .25, .375, .125, 0, 0, 0, 0, shirt);
        m.box(f, -.375, 1.125, 0, .125, .375, .125, armSwing, -.375, 1.5, 0, shirt);
        m.box(f, .375, 1.125, 0, .125, .375, .125, -armSwing, .375, 1.5, 0, shirt);
        m.box(f, -.125, .375, 0, .125, .375, .125, swing, -.125, .75, 0, pants);
        m.box(f, .125, .375, 0, .125, .375, .125, -swing, .125, .75, 0, pants);
    }

    private static double ease(double t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * Math.max(0, Math.min(1, t)); }
    private static double seg(double t, double a, double b) { return Math.max(0, Math.min(1, (t - a) / (b - a))); }

    // ======================================================= рендер

    public static void render(DrawContext c, MinecraftClient mc) {
        if (SCENES.isEmpty()) return;
        long now = System.currentTimeMillis();
        SCENES.removeIf(s -> now - s.start > s.dur + 200);
        for (Scene s : new ArrayList<>(SCENES)) {
            double t = (now - s.start) / 1000.0;
            if (s.bus) bus(c, mc, s, t); else fpv(c, mc, s, t);
        }
    }

    // ---------------- автобус: один большой блок с надписями, человечек уносит тело

    private static void label(DrawContext c, Frame f, double[] o, double[] a, double[] n, double halfL, String text, int fg, int bg) {
        double[] p0 = f.w(o[0], o[1], o[2]), pn = f.w(o[0] + n[0], o[1] + n[1], o[2] + n[2]);
        if ((pn[0] - p0[0]) * (Projector.camX() - p0[0]) + (pn[1] - p0[1]) * (Projector.camY() - p0[1]) + (pn[2] - p0[2]) * (Projector.camZ() - p0[2]) <= 0) return;
        int w = Gfx.tw(text) + 8, h = 12;
        double halfH = halfL * h / w;
        float[][] q = new float[4][3];   // TL, TR, BL, BR (по локальной оси a)
        double[][] pts = {
                {o[0] - a[0] * halfL, o[1] + halfH, o[2] - a[2] * halfL}, {o[0] + a[0] * halfL, o[1] + halfH, o[2] + a[2] * halfL},
                {o[0] - a[0] * halfL, o[1] - halfH, o[2] - a[2] * halfL}, {o[0] + a[0] * halfL, o[1] - halfH, o[2] + a[2] * halfL}};
        for (int i = 0; i < 4; i++) {
            double[] wp = f.w(pts[i][0], pts[i][1], pts[i][2]);
            if (!Projector.project(wp[0], wp[1], wp[2], q[i])) return;
        }
        // текст всегда читается слева направо на экране
        int L = q[0][0] <= q[1][0] ? 0 : 1, R = 1 - L, BL = L + 2;
        float ex = (q[R][0] - q[L][0]) / w, ey = (q[R][1] - q[L][1]) / w;
        float fx2 = (q[BL][0] - q[L][0]) / h, fy2 = (q[BL][1] - q[L][1]) / h;
        if (Math.abs(ex) + Math.abs(ey) < 0.02f) return;
        var mx = c.getMatrices();
        mx.pushMatrix();
        mx.mul(new org.joml.Matrix3x2f(ex, ey, fx2, fy2, q[L][0], q[L][1]));
        c.fill(0, 0, w, h, bg);
        Gfx.text(c, text, 4, 2, fg);
        mx.popMatrix();
    }

    private static void bus(DrawContext c, MinecraftClient mc, Scene s, double t) {
        double kk = (s.dur / 1000.0) / 9.0;
        double u = t / kk;
        double yaw = s.yaw;
        double fx = Math.sin(yaw), fz = Math.cos(yaw);
        double sx = Math.cos(yaw), sz = -Math.sin(yaw);
        double cx = s.x + sx * 4.6, cz = s.z + sz * 4.6, gy = s.y;
        double dist;
        if (u < 2.0) dist = -34 * Math.pow(1 - u / 2.0, 3);
        else if (u < 7.4) dist = 0;
        else dist = 46 * Math.pow(seg(u, 7.4, 9.0), 2);
        double bx = cx + fx * dist, bz = cz + fz * dist;
        boolean moving = u < 2.0 || u > 7.4;
        Frame bf = new Frame(bx, gy + (moving ? Math.sin(t * 20) * 0.015 : 0), bz, yaw, 0);
        Mesh m = new Mesh();
        m.box(bf, 0, 1.45, 0, 1.25, 1.3, 3.6, 0, 0, 0, 0, 0x4D535A);   // один большой блок
        // человечек
        double[] doorW = bf.w(-1.5, 0, 0);
        double vx = s.x, vz = s.z;
        double dx = vx - doorW[0], dz = vz - doorW[2];
        double dl = Math.max(0.01, Math.sqrt(dx * dx + dz * dz));
        double ux = dx / dl, uz = dz / dl;
        double outYaw = Math.atan2(ux, uz), backYaw = outYaw + Math.PI;
        double stopX = vx - ux * 0.75, stopZ = vz - uz * 0.75;      // где человечек встаёт у тела
        double carryYaw = outYaw + Math.PI / 2;
        double walkOut = seg(u, 2.4, 4.2), pick = ease(seg(u, 4.2, 5.0)), walkBack = seg(u, 5.0, 6.8), enter = seg(u, 6.8, 7.2);
        double mx0 = lerp(doorW[0], stopX, walkOut), mz0 = lerp(doorW[2], stopZ, walkOut);
        mx0 = lerp(mx0, doorW[0], walkBack); mz0 = lerp(mz0, doorW[2], walkBack);
        corpseFrame = null;
        if (u > 2.4 && u < 7.2) {
            boolean walking = u < 4.2 || u > 5.0;
            double yawM = u < 4.6 ? outYaw : backYaw;
            double sw = walking ? Math.sin(t * 9) * 0.65 : 0;
            double arms = pick > 0.05 && u < 7.0 ? -2.3 * pick : sw;
            double vis = enter > 0 ? 1 - enter : 1;
            if (vis > 0.15) figure(m, new Frame(mx0, gy, mz0, yawM, 0), 0x5B6B3A, 0x434F2A, 0xE0AC84, sw, arms, true);
            // тело: лежит -> на плечах -> внутри
            double cxp, cyp, czp;
            double carryOx = mx0 + 0.95 * Math.sin(carryYaw), carryOz = mz0 + 0.95 * Math.cos(carryYaw);
            cxp = lerp(vx, carryOx, pick); cyp = lerp(gy + 0.22, gy + 1.55, pick); czp = lerp(vz, carryOz, pick);
            if (vis > 0.15) {
                Frame cf = new Frame(cxp, cyp, czp, carryYaw, -Math.PI / 2);
                figure(m, cf, s.shirt, s.pants, 0xC68E63, 0, 0, false);
                corpseFrame = cf;
            }
        } else if (u <= 2.4) {
            Frame cf = new Frame(vx, gy + 0.22, vz, carryYaw, -Math.PI / 2);
            figure(m, cf, s.shirt, s.pants, 0xC68E63, 0, 0, false);
            corpseFrame = cf;
        }
        m.draw(c);

        // надписи лежат на гранях блока и не поворачиваются к камере
        double[] up = {0, 1, 0};
        for (int sd = -1; sd <= 1; sd += 2) {
            label(c, bf, new double[]{sd * 1.26, 1.55, 0}, new double[]{0, 0, 1}, new double[]{sd, 0, 0}, 3.0, "ТЦК", 0xFFFFD84A, 0xCC0A0B0C);
            label(c, bf, new double[]{sd * 1.26, 0.55, 0}, new double[]{0, 0, 1}, new double[]{sd, 0, 0}, 2.4, "ВОЕННЫЙ КОМИССАРИАТ", 0xFFE8E8E8, 0x990A0B0C);
        }
        label(c, bf, new double[]{0, 1.55, 3.61}, new double[]{1, 0, 0}, new double[]{0, 0, 1}, 1.1, "ТЦК", 0xFFFFD84A, 0xCC0A0B0C);
        label(c, bf, new double[]{0, 1.55, -3.61}, new double[]{1, 0, 0}, new double[]{0, 0, -1}, 1.1, "ТЦК", 0xFFFFD84A, 0xCC0A0B0C);

        if (corpseFrame != null && s.skin != null) {
            double[] hd = corpseFrame.w(0, 1.75, 0);
            float[] o = new float[3];
            if (Projector.project(hd[0], hd[1], hd[2], o)) {
                int fs = Math.max(6, Math.min(64, (int) (TargetEsp.pxPerBlock(hd[0], hd[1], hd[2]) * 0.5f)));
                net.minecraft.client.gui.PlayerSkinDrawer.draw(c, s.skin, (int) o[0] - fs / 2, (int) o[1] - fs / 2, fs);
            }
        }
    }

    private static Frame corpseFrame;
    private static long lastBuzz;

    // ---------------- FPV-дрон

    private static void fpv(DrawContext c, MinecraftClient mc, Scene s, double t) {
        double D = s.dur / 1000.0;
        double flight = D * 0.72;
        java.util.Random rnd = new java.util.Random(s.seed);
        double ang = rnd.nextDouble() * Math.PI * 2;
        double sx = s.x + Math.cos(ang) * 26, sz = s.z + Math.sin(ang) * 26, sy = s.y + 12;
        double tx = s.x, ty = s.y + 1.0, tz = s.z;
        double u = Math.min(1.0, t / flight);
        double e = Math.pow(u, 1.55);
        double wob = (1 - u) * 0.9;
        double px = lerp(sx, tx, e) + Math.sin(u * 11) * wob * Math.cos(ang + 1.57);
        double pz = lerp(sz, tz, e) + Math.sin(u * 11) * wob * Math.sin(ang + 1.57);
        double py = lerp(sy, ty, e) + Math.sin(u * 9 + 1) * wob * 0.5;
        double u2 = Math.min(1.0, (t + 0.05) / flight);
        double e2 = Math.pow(u2, 1.55), wob2 = (1 - u2) * 0.9;
        double qx = lerp(sx, tx, e2) + Math.sin(u2 * 11) * wob2 * Math.cos(ang + 1.57);
        double qz = lerp(sz, tz, e2) + Math.sin(u2 * 11) * wob2 * Math.sin(ang + 1.57);
        double qy = lerp(sy, ty, e2) + Math.sin(u2 * 9 + 1) * wob2 * 0.5;
        double dx = qx - px, dy = qy - py, dz = qz - pz;
        double yaw = Math.atan2(dx, dz);
        double pitch = -Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 0.6 + 0.35;
        double roll = Math.sin(t * 5) * 0.1;
        if (t < flight && System.currentTimeMillis() - lastBuzz > 300) {
            lastBuzz = System.currentTimeMillis();
            if (mc.world != null) mc.world.playSoundClient(px, py, pz, SoundEvents.ENTITY_BEE_LOOP, SoundCategory.NEUTRAL, 0.9f, 1.7f, false);
        }
        if (t < flight) {
            if (Cfg.D.killCam) { osd(c, t, flight); return; }
            Mesh m = new Mesh();
            double dd = Math.sqrt((px - Projector.camX()) * (px - Projector.camX()) + (py - Projector.camY()) * (py - Projector.camY()) + (pz - Projector.camZ()) * (pz - Projector.camZ()));
            double S = Math.max(2.4, Math.min(9.0, dd * 0.11));
            Frame f = new Frame(px, py, pz, yaw, pitch);
            Frame fx = new Frame(px, py, pz, yaw + Math.PI / 4, pitch);
            m.box(fx, 0, 0, 0, .23 * S, .007 * S, .011 * S, 0, 0, 0, 0, 0x1C1C20);          // рама X
            m.box(fx, 0, 0, 0, .011 * S, .007 * S, .23 * S, 0, 0, 0, 0, 0x1C1C20);
            m.box(f, 0, .012 * S, 0, .06 * S, .014 * S, .1 * S, 0, 0, 0, 0, 0x26262B);       // платы
            m.box(f, 0, .055 * S, .0, .05 * S, .032 * S, .1 * S, 0, 0, 0, 0, 0x2D6FF0);      // батарея
            m.box(f, 0, .056 * S, .0, .053 * S, .034 * S, .013 * S, 0, 0, 0, 0, 0x555B61);   // ремешок
            m.box(f, -.06 * S, .09 * S, -.1 * S, .004 * S, .05 * S, .004 * S, 0, 0, 0, 0, 0x2A2A2A);   // антенна
            m.box(f, -.06 * S, .145 * S, -.1 * S, .011 * S, .011 * S, .011 * S, 0, 0, 0, 0, 0x3A3A3A);
            m.box(f, 0, -.065 * S, .02 * S, .042 * S, .042 * S, .105 * S, 0, 0, 0, 0, 0xA8691F);     // боеприпас
            m.box(f, 0, -.065 * S, .14 * S, .032 * S, .032 * S, .035 * S, 0, 0, 0, 0, 0xA8691F);
            m.box(f, 0, -.065 * S, .185 * S, .024 * S, .024 * S, .018 * S, 0, 0, 0, 0, 0xC9CED3);   // металлический наконечник
            m.box(f, 0, -.065 * S, -.115 * S, .022 * S, .022 * S, .025 * S, 0, 0, 0, 0, 0x8A5518);
            for (int i = 0; i < 4; i++) {
                double sgx = (i & 1) == 0 ? -1 : 1, sgz = (i & 2) == 0 ? -1 : 1;
                double ax = sgx * .16 * S, az = sgz * .16 * S;
                m.box(f, ax, .012 * S, az, .022 * S, .02 * S, .022 * S, 0, 0, 0, 0, 0x151518);   // мотор
                Frame pr = new Frame(0, 0, 0, yaw + t * 90 * (i % 2 == 0 ? 1 : -1), pitch);
                double[] tip = f.w(ax, .038 * S, az);
                pr.ox = tip[0]; pr.oy = tip[1]; pr.oz = tip[2];
                m.box(pr, 0, 0, 0, .13 * S, .003 * S, .011 * S, 0, 0, 0, 0, 0x202024);          // винт
            }
            m.draw(c);
            // хвост-след и свет светодиода
            float[] P = new float[3];
            for (int j = 1; j <= 8; j++) {
                double tt = Math.max(0, t - j * 0.04);
                double uu = Math.min(1.0, tt / flight), ee = Math.pow(uu, 1.55), ww = (1 - uu) * 0.9;
                double ex = lerp(sx, tx, ee) + Math.sin(uu * 11) * ww * Math.cos(ang + 1.57);
                double ez = lerp(sz, tz, ee) + Math.sin(uu * 11) * ww * Math.sin(ang + 1.57);
                double ey = lerp(sy, ty, ee) + Math.sin(uu * 9 + 1) * ww * 0.5;
                if (Projector.project(ex, ey, ez, P)) {
                    float ppb = TargetEsp.pxPerBlock(ex, ey, ez);
                    TargetEsp.spr(c, "glow", P[0], P[1], ppb * 0.6f * (1f - j / 9f), 0, Gfx.withAlpha(0xFF6A3D, (int) (140 * (1f - j / 9f))));
                }
            }
            if (Projector.project(px, py, pz, P) && (int) (t * 8) % 2 == 0) {
                float ppb = TargetEsp.pxPerBlock(px, py, pz);
                TargetEsp.spr(c, "glow", P[0], P[1], ppb * 1.0f, 0, Gfx.withAlpha(0xFF2D2D, 200));
            }
        } else {
            double et = t - flight;
            if (!boomed || et < 0.05) {
                if (et >= 0 && !s.equals(null)) explode(mc, s, tx, ty, tz);
            }
            explosion2d(c, tx, ty, tz, et, s.seed);
        }
        if (t >= flight + 1.4) boomed = false;
    }

    /** Экранный интерфейс дрона (вид от первого лица). */
    private static void osd(DrawContext c, double t, double flight) {
        int w = c.getScaledWindowWidth(), h = c.getScaledWindowHeight();
        int col = 0xFFFF3B30;
        c.fill(0, 0, w, 14, 0x99000000);
        c.fill(0, h - 14, w, h, 0x99000000);
        if ((int) (t * 2) % 2 == 0) Gfx.round(c, 10, 4, 6, 6, 3, col);
        Gfx.text(c, "FPV  REC", 22, 3, Gfx.TEXT);
        Gfx.text(c, String.format("ALT %.0f м", Math.max(0, 12 * (1 - t / flight))), w - 70, 3, Gfx.TEXT);
        int cx = w / 2, cy = h / 2;
        c.fill(cx - 8, cy, cx - 2, cy + 1, 0xCCFFFFFF);
        c.fill(cx + 2, cy, cx + 8, cy + 1, 0xCCFFFFFF);
        c.fill(cx, cy - 8, cx + 1, cy - 2, 0xCCFFFFFF);
        c.fill(cx, cy + 2, cx + 1, cy + 8, 0xCCFFFFFF);
    }

    private static final java.util.Set<Long> EXPLODED = new java.util.HashSet<>();

    private static void explode(MinecraftClient mc, Scene s, double x, double y, double z) {
        if (!EXPLODED.add(s.start)) return;
        if (EXPLODED.size() > 40) EXPLODED.clear();
        if (mc.world == null) return;
        var r = mc.world.random;
        mc.world.addParticleClient(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 0, 0, 0);
        for (int i = 0; i < 40; i++)
            mc.world.addParticleClient(ParticleTypes.FLAME, x, y, z, (r.nextDouble() - .5) * .5, (r.nextDouble() - .3) * .4, (r.nextDouble() - .5) * .5);
        for (int i = 0; i < 24; i++)
            mc.world.addParticleClient(ParticleTypes.LARGE_SMOKE, x, y, z, (r.nextDouble() - .5) * .3, r.nextDouble() * .25, (r.nextDouble() - .5) * .3);
        mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.BLOCKS, 1.6f, 0.9f, false);
    }

    private static void explosion2d(DrawContext c, double x, double y, double z, double et, long seed) {
        if (et > 1.3) return;
        float[] P = new float[3];
        if (!Projector.project(x, y, z, P)) return;
        float ppb = TargetEsp.pxPerBlock(x, y, z);
        float f = (float) (et / 1.3);
        float a = 1f - f;
        TargetEsp.spr(c, "glow", P[0], P[1], ppb * (2f + 7f * (float) Math.sqrt(f)), 0, Gfx.withAlpha(0xFF8A1F, (int) (230 * a)));
        TargetEsp.spr(c, "glow", P[0], P[1], ppb * (1f + 3.5f * (float) Math.sqrt(f)), 0, Gfx.withAlpha(0xFFE08A, (int) (255 * a)));
        TargetEsp.spr(c, "circle", P[0], P[1], ppb * (1.5f + 9f * f), 0, Gfx.withAlpha(0xFFB04A, (int) (200 * a)));
        java.util.Random rnd = new java.util.Random(seed);
        for (int i = 0; i < 18; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2, el = (rnd.nextDouble() - .2) * 1.2, sp = 2 + rnd.nextDouble() * 5;
            double d = sp * Math.sqrt(et);
            double ex = x + Math.cos(ang) * d, ez = z + Math.sin(ang) * d, ey = y + el * d - et * et * 3.0;
            if (!Projector.project(ex, ey, ez, P)) continue;
            float pp = TargetEsp.pxPerBlock(ex, ey, ez);
            TargetEsp.spr(c, "glow", P[0], P[1], pp * 0.35f * a, 0, Gfx.withAlpha(0xFFC060, (int) (255 * a)));
        }
        if (et < 0.25) c.fill(0, 0, c.getScaledWindowWidth(), c.getScaledWindowHeight(), Gfx.withAlpha(0xFFFFFF, (int) (150 * (1f - et / 0.25))));
    }
}
