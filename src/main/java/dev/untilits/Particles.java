package dev.untilits;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Партиклы: удар, тотем, бросок, движение, бездействие. Рисуются спрайтами по проекции, не больше 400 штук. */
public final class Particles {
    public static final String[] TYPES = {"Bloom", "Star", "Heart", "Dollar", "Snow", "Sprinkle", "Random"};
    private static final class P { double x, y, z, vx, vy, vz; float life, max, size, rot, rotV, spin; int type, col; boolean totem, phys; double floor; }
    private static final List<P> LIST = new ArrayList<>();
    private static final Random R = new Random();
    private static final Set<Integer> SEEN = new HashSet<>();
    private static int idleTicks;
    private static final float[] O = new float[3];

    private Particles() { }

    private static int clientCol() { return Cfg.D.accent | 0xFF000000; }

    private static int baseCol() {
        Cfg.Data d = Cfg.D;
        if (d.pColorMode == 0) return clientCol();
        return Gfx.hsv((d.pHue + R.nextInt(30) - 15) / 360f, 0.7f, 1f) | 0xFF000000;
    }

    private static P make(double x, double y, double z, boolean totem) {
        Cfg.Data d = Cfg.D;
        P p = new P();
        p.x = x; p.y = y; p.z = z;
        p.type = d.pType == 6 ? R.nextInt(6) : d.pType;
        p.rot = R.nextFloat() * 6.28f;
        p.rotV = d.pRot ? (R.nextFloat() - 0.5f) * 6f : 0f;
        p.spin = R.nextFloat() * 6.28f;
        p.totem = totem;
        float sp = (totem ? d.tSpeed : d.pSpeed) / 100f;
        double a = R.nextDouble() * Math.PI * 2;
        double h = (0.6 + R.nextDouble() * 1.4) * sp;
        p.vx = Math.cos(a) * h * 0.9; p.vz = Math.sin(a) * h * 0.9;
        double yf = d.pYf / 100.0;
        p.vy = (0.4 + R.nextDouble() * 1.8 * (0.3 + yf)) * sp;
        float sz = (totem ? d.tSize : d.pSize) / 100f;
        p.size = (0.07f + R.nextFloat() * 0.07f) * sz;
        p.max = p.life = (totem ? 0.8f * d.tLife / 100f : 0.9f) * (0.7f + R.nextFloat() * 0.6f);
        if (totem) {
            p.col = d.tCol == 0 ? (R.nextBoolean() ? 0xFF3FD84F : 0xFFE8D84A) : d.tCol == 1 ? clientCol() : Gfx.hsv((d.tHue + R.nextInt(30) - 15) / 360f, 0.7f, 1f) | 0xFF000000;
            p.phys = d.tPhys;
            p.floor = y - 1.0;
        } else p.col = baseCol();
        return p;
    }

    private static void disc(DrawContext c, float x, float y, float r, int col) { Gfx.disc(c, Math.round(x), Math.round(y), Math.max(1, Math.round(r)), col); }

    private static void add(P p) { if (LIST.size() < 400) LIST.add(p); }

    public static void onAttack(Entity e) {
        if (!Cfg.D.partOn || !Cfg.D.pAtk) return;
        for (int i = 0; i < Cfg.D.pCntAtk; i++) add(make(e.getX(), e.getY() + e.getHeight() * 0.6, e.getZ(), false));
    }

    public static void onTotem(Entity e) {
        if (!Cfg.D.partOn || !Cfg.D.pTotem) return;
        for (int i = 0; i < Cfg.D.tCnt; i++) add(make(e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ(), true));
    }

    public static void tick(MinecraftClient mc) {
        Cfg.Data d = Cfg.D;
        float dt = 0.05f;
        for (int i = LIST.size() - 1; i >= 0; i--) {
            P p = LIST.get(i);
            p.life -= dt;
            if (p.life <= 0) { LIST.remove(i); continue; }
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
            p.rot += p.rotV * dt;
            if (p.totem && p.phys) {
                p.vy -= 6.0 * dt;
                if (p.y < p.floor) { p.y = p.floor; p.vy = -p.vy * 0.45; p.vx *= 0.7; p.vz *= 0.7; }
            } else {
                p.vy *= 0.97; p.vx *= 0.97; p.vz *= 0.97;
                if (p.type == 4) p.vy -= 0.4 * dt;
            }
        }
        if (!d.partOn || mc.player == null || mc.world == null) { SEEN.clear(); return; }
        double sp = mc.player.getVelocity().horizontalLength();
        if (d.pMove && sp > 0.08) add(make(mc.player.getX(), mc.player.getY() + 0.1, mc.player.getZ(), false));
        idleTicks = sp < 0.01 && mc.player.isOnGround() ? idleTicks + 1 : 0;
        if (d.pIdle && idleTicks > 30 && idleTicks % 4 == 0) {
            for (int i = 0; i < d.pCntIdle; i++) {
                double a = R.nextDouble() * Math.PI * 2, r = R.nextDouble() * d.pIdleR;
                add(make(mc.player.getX() + Math.cos(a) * r, mc.player.getY() + R.nextDouble() * 2, mc.player.getZ() + Math.sin(a) * r, false));
            }
        }
        if (d.pThrow && mc.player.age % 2 == 0) {
            for (Entity e : mc.world.getEntities()) {
                if (e instanceof ProjectileEntity pe && pe.getOwner() == mc.player && SEEN.add(e.getId()))
                    for (int i = 0; i < d.pCntThrow; i++) add(make(e.getX(), e.getY(), e.getZ(), false));
            }
            if (SEEN.size() > 200) SEEN.clear();
        }
    }

    public static void render(DrawContext c, MinecraftClient mc) {
        if (LIST.isEmpty() || mc.world == null) return;
        Cfg.Data d = Cfg.D;
        var mx = c.getMatrices();
        for (P p : LIST) {
            if (!Projector.project(p.x, p.y, p.z, O)) continue;
            float ppb = TargetEsp.pxPerBlock(p.x, p.y, p.z);
            float px = Math.max(2f, Math.min(26f, ppb * p.size * 2.2f));
            float a = Math.min(1f, p.life / p.max * 1.6f);
            int col = Gfx.withAlpha(p.col, (int) (a * 255));
            mx.pushMatrix();
            mx.translate(O[0], O[1]);
            float rot = p.rot;
            float w = p.totem && d.t3d ? (float) Math.abs(Math.cos(p.spin + (p.max - p.life) * 5f)) : 1f;
            mx.rotate(rot);
            mx.scale(Math.max(0.15f, w), 1f);
            float h = px / 2f;
            boolean glow = d.pGlow;
            if (glow) c.fill((int) -h - 2, (int) -h - 2, (int) h + 2, (int) h + 2, Gfx.withAlpha(p.col, (int) (a * 45)));
            switch (p.type) {
                case 0 -> { disc(c, 0, 0, h, col); if (glow) disc(c, 0, 0, h * 1.8f, Gfx.withAlpha(p.col, (int) (a * 50))); }
                case 1 -> { mx.pushMatrix(); mx.rotate(0.785f); c.fill((int) -h, (int) -h, (int) h, (int) h, col); mx.popMatrix(); c.fill((int) -h * 2, -1, (int) h * 2, 1, col); c.fill(-1, (int) -h * 2, 1, (int) h * 2, col); }
                case 2 -> { disc(c, -h * 0.5f, -h * 0.3f, h * 0.6f, col); disc(c, h * 0.5f, -h * 0.3f, h * 0.6f, col); mx.pushMatrix(); mx.translate(0, h * 0.1f); mx.rotate(0.785f); c.fill((int) -h * 3 / 4, (int) -h * 3 / 4, (int) h * 3 / 4, (int) h * 3 / 4, col); mx.popMatrix(); }
                case 3 -> { mx.pushMatrix(); mx.scale(Math.max(0.6f, px / 8f), Math.max(0.6f, px / 8f)); Gfx.text(c, "$", -2, -4, col); mx.popMatrix(); }
                case 4 -> disc(c, 0, 0, Math.max(1.5f, h * 0.7f), col);
                default -> c.fill((int) -h * 2, -1, (int) h * 2, 1 + (int) (h / 3), col);
            }
            mx.popMatrix();
        }
    }
}
