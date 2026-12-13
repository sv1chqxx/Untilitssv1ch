package dev.untilits;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;

/** AimAssist (помогает при движении мыши) и TriggerBot (удар при наведении, с рандомной задержкой). */
public final class Aim {
    public static final String[] KA_MODES = {"Легит", "Полу-рейдж", "Рейдж", "Своё"};
    public static final String[] KA_PRIO = {"Дистанция", "Здоровье", "Угол"};
    private static LivingEntity kaTarget;
    private static LivingEntity target;
    private static float lastYaw, lastPitch;
    private static boolean haveLast;
    private static int kaLastAttackTick = Integer.MIN_VALUE / 2;
    private static final NeuroAura NEURO = new NeuroAura();

    private Aim() { }

    private static boolean ok(MinecraftClient mc, LivingEntity e, boolean players, boolean mobs) {
        if (e == mc.player || e.isDead() || !e.isAlive() || e instanceof ArmorStandEntity) return false;
        if (e instanceof PlayerEntity p) return !p.isSpectator() && !Cfg.D.friends.contains(p.getName().getString()) && players;
        return mobs;
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.currentScreen != null) {
            target = null;
            kaTarget = null;
            NEURO.reset();
            haveLast = false;
            return;
        }
        Cfg.Data d = Cfg.D;
        if (d.aimOn) {
            double rsq = (double) d.aimDist * d.aimDist;
            if (target == null || !ok(mc, target, d.aimPlayers, d.aimMobs) || mc.player.squaredDistanceTo(target) > rsq) {
                target = mc.world.getEntitiesByClass(LivingEntity.class, mc.player.getBoundingBox().expand(d.aimDist), e -> ok(mc, e, d.aimPlayers, d.aimMobs))
                        .stream().filter(e -> mc.player.squaredDistanceTo(e) <= rsq && mc.player.canSee(e))
                        .min(Comparator.comparingDouble(e -> fovTo(mc, e.getBoundingBox().getCenter()))).orElse(null);
            }
        } else target = null;
        if (d.kaOn) killaura(mc);
        else {
            kaTarget = null;
            kaLastAttackTick = Integer.MIN_VALUE / 2;
            NEURO.reset();
        }
        if (d.trigOn) trigger(mc);
    }

    /** Пресеты оставлены для совместимости со старыми конфигами; недоступные серверу режимы не включаются. */
    public static void applyKaPreset() {
        Cfg.Data d = Cfg.D;
        switch (d.kaMode) {
            case 0 -> { d.kaRange = 3; d.kaFov = 90; d.kaWalls = false; }
            case 1 -> { d.kaRange = 3; d.kaFov = 180; d.kaWalls = false; }
            case 2 -> { d.kaRange = 3; d.kaFov = 360; d.kaWalls = false; }
            default -> { }
        }
    }

    private static boolean kaValid(MinecraftClient mc, LivingEntity e) {
        Cfg.Data d = Cfg.D;
        if (e == mc.player || e.isDead() || !e.isAlive() || e instanceof ArmorStandEntity) return false;
        if (e instanceof PlayerEntity p) return d.kaPlayers && !p.isSpectator() && !d.friends.contains(p.getName().getString());
        if (e instanceof net.minecraft.entity.mob.Monster) return d.kaHostile;
        if (e instanceof net.minecraft.entity.passive.AnimalEntity) return d.kaAnimals;
        return false;
    }

    private static boolean kaCandidate(MinecraftClient mc, LivingEntity e, double rangeSq) {
        Cfg.Data d = Cfg.D;
        if (e == null || !kaValid(mc, e)) return false;
        if (boxDistSq(mc.player.getEyePos(), e.getBoundingBox()) > rangeSq) return false;
        // Никаких атак сквозь блоки: цель должна быть видна из позиции игрока.
        if (!mc.player.canSee(e)) return false;
        return d.kaFov >= 360 || fovTo(mc, e.getBoundingBox().getCenter()) <= d.kaFov / 2.0;
    }

    /** KillAura keeps a target lock until it becomes invalid, preventing tick-by-tick target hopping. */
    private static void killaura(MinecraftClient mc) {
        Cfg.Data d = Cfg.D;
        double range = Math.max(2.0, Math.min(3.0, d.kaRange));
        double rangeSq = range * range;

        if (!kaCandidate(mc, kaTarget, rangeSq)) {
            kaTarget = mc.world.getEntitiesByClass(
                            LivingEntity.class,
                            mc.player.getBoundingBox().expand(range),
                            e -> kaCandidate(mc, e, rangeSq))
                    .stream()
                    .min(Comparator.comparingDouble(e -> boxDistSq(mc.player.getEyePos(), e.getBoundingBox())))
                    .orElse(null);
            NEURO.reset();
        }
        if (kaTarget == null) {
            NEURO.reset();
            return;
        }

        if (d.kaNeuro) NEURO.observe(kaTarget);
        else NEURO.reset();

        // Наведение выполняется один раз за игровой тик с ограниченным угловым шагом.
        rotateToTarget(mc, kaTarget);

        if (shielded(kaTarget)) return;
        if (d.kaCritOnly && !canCriticalHit(mc)) return;
        if (!aimed(mc, kaTarget, range + 0.05)) return;
        if (mc.player.getAttackCooldownProgress(0.5f) < 0.92f) return;

        // Локальный таймер не даёт zeroAttack обойти лимит частоты KillAura.
        double attackSpeed = mc.player.getAttributeValue(EntityAttributes.ATTACK_SPEED);
        int cooldownTicks = Math.max(1, (int) Math.ceil(20.0 / Math.max(0.1, attackSpeed)));
        if (mc.player.age - kaLastAttackTick < cooldownTicks) return;

        mc.interactionManager.attackEntity(mc.player, kaTarget);
        mc.player.swingHand(Hand.MAIN_HAND);
        kaLastAttackTick = mc.player.age;
    }

    private static boolean canCriticalHit(MinecraftClient mc) {
        return !mc.player.isOnGround() && mc.player.fallDistance > 0.0f
                && !mc.player.isClimbing() && !mc.player.isTouchingWater() && !mc.player.hasVehicle();
    }

    /** Visible, smoothed camera rotation. It deliberately does not spoof hidden packet rotations. */
    private static void rotateToTarget(MinecraftClient mc, LivingEntity entity) {
        if (!Cfg.D.kaRotate || Freecam.active) return;
        Vec3d center = entity.getBoundingBox().getCenter();
        Vec3d point = center;
        if (Cfg.D.kaNeuro) {
            Vec3d predicted = NEURO.predictPoint(entity);
            Vec3d lead = predicted.subtract(center);
            double len = lead.length();
            if (len > 0.45) lead = lead.multiply(0.45 / len);
            point = center.add(lead.multiply(0.35));
        }
        float[] desired = angles(mc.player.getEyePos(), point);
        float maxStep = MathHelper.clamp(Cfg.D.kaSpeed, 1, 8);
        float yawDelta = MathHelper.wrapDegrees(desired[0] - mc.player.getYaw());
        float pitchDelta = desired[1] - mc.player.getPitch();
        mc.player.setYaw(mc.player.getYaw() + MathHelper.clamp(yawDelta, -maxStep, maxStep));
        mc.player.setPitch(MathHelper.clamp(mc.player.getPitch() + MathHelper.clamp(pitchDelta, -maxStep, maxStep), -90.0f, 90.0f));
    }

    /** Ближайшая к текущему прицелу точка хитбокса: ассист помогает попасть в ту часть тела, куда игрок уже целится. */
    private static Vec3d aimPoint(MinecraftClient mc, LivingEntity e) {
        net.minecraft.util.math.Box b = e.getBoundingBox();
        Vec3d eye = mc.player.getEyePos(), look = mc.player.getRotationVector();
        Vec3d ctr = b.getCenter();
        double t = Math.max(0, ctr.subtract(eye).dotProduct(look));
        Vec3d q = eye.add(look.multiply(t));
        double mx = b.getLengthX() * 0.1, my = b.getLengthY() * 0.08, mz = b.getLengthZ() * 0.1;
        return new Vec3d(MathHelper.clamp(q.x, b.minX + mx, b.maxX - mx), MathHelper.clamp(q.y, b.minY + my, b.maxY - my), MathHelper.clamp(q.z, b.minZ + mz, b.maxZ - mz));
    }

    private static boolean aimed(MinecraftClient mc, LivingEntity e, double range) {
        Vec3d eye = mc.player.getEyePos();
        return e.getBoundingBox().expand(0.02).raycast(eye, eye.add(mc.player.getRotationVector().multiply(range))).isPresent();
    }

    private static double boxDistSq(Vec3d p, net.minecraft.util.math.Box b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX), dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY), dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean shielded(LivingEntity e) { return Cfg.D.skipShield && e.isBlocking(); }

    private static double fovTo(MinecraftClient mc, Vec3d p) {
        float[] a = angles(mc.player.getEyePos(), p);
        return Math.hypot(MathHelper.wrapDegrees(a[0] - mc.player.getYaw()), a[1] - mc.player.getPitch());
    }

    private static float[] angles(Vec3d from, Vec3d to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        return new float[]{(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(-Math.atan2(dy, h))};
    }

    /** Каждый кадр: то, на сколько игрок повернул мышь, усиливается в сторону цели. Сам аим цель не наводит. */
    public static void frame(MinecraftClient mc) {
        if (mc.player == null) { haveLast = false; return; }
        Cfg.Data d = Cfg.D;
        float yaw = mc.player.getYaw(), pitch = mc.player.getPitch();
        if (d.aimOn && !d.kaOn && target != null && haveLast && mc.currentScreen == null && !Freecam.active) {
            float dy = MathHelper.wrapDegrees(yaw - lastYaw), dp = pitch - lastPitch;
            if (Math.abs(dy) > 0.02f || Math.abs(dp) > 0.02f) {
                float[] a = angles(mc.player.getEyePos(), aimPoint(mc, target));
                float yd = MathHelper.wrapDegrees(a[0] - yaw), pd = a[1] - pitch;
                if (Math.hypot(yd, pd) <= d.aimFov) {
                    float k = d.aimStrength / 100f;
                    // усиление движения мыши в сторону цели + лёгкое подтягивание к точке; без движения мыши ничего не происходит
                    float ey = (dy * yd > 0) ? dy * (0.8f + 1.6f * k) : -dy * 0.35f * k;
                    if (dy * yd > 0) ey = Math.signum(yd) * Math.min(Math.abs(ey), Math.abs(yd));
                    ey += yd * 0.24f * Math.min(k, 1.5f);
                    mc.player.setYaw(yaw + ey);
                    if (d.aimVert) {
                        float ep = (dp * pd > 0) ? dp * (0.6f + 1.2f * k) : -dp * 0.2f * k;
                        if (dp * pd > 0) ep = Math.signum(pd) * Math.min(Math.abs(ep), Math.abs(pd));
                        ep += pd * 0.18f * Math.min(k, 1.5f);
                        mc.player.setPitch(MathHelper.clamp(pitch + ep, -90f, 90f));
                    }
                }
            }
        }
        lastYaw = mc.player.getYaw();
        lastPitch = mc.player.getPitch();
        haveLast = true;
    }

    private static void trigger(MinecraftClient mc) {
        Cfg.Data d = Cfg.D;
        if (!(mc.crosshairTarget instanceof EntityHitResult hit) || hit.getType() != HitResult.Type.ENTITY) return;
        Entity e = hit.getEntity();
        if (!(e instanceof LivingEntity le) || !ok(mc, le, d.trigPlayers, d.trigMobs)) return;
        boolean axe = mc.player.getMainHandStack().getItem() instanceof net.minecraft.item.AxeItem;
        // режим 2: топором бьём по щиту, чтобы его выбить; в остальных режимах щит пропускается
        if (le.isBlocking() && !(d.trigMode == 2 && axe)) { if (shielded(le)) return; }
        if (mc.player.squaredDistanceTo(e) > (double) d.trigDist * d.trigDist) return;
        if (d.trigMode == 3 && !mc.player.isSprinting()) return; // режим «Спринт-удар»: бьёт только на бегу (больше отбрасывание)
        if ((d.trigCrit || d.trigMode == 1) && !(mc.player.fallDistance > 0 && !mc.player.isOnGround() && !mc.player.isClimbing() && !mc.player.isTouchingWater())) return;
        // Standard vanilla cooldown only. No randomized timing or anti-cheat evasion logic.
        if (mc.player.getAttackCooldownProgress(0.5f) < 0.92f) return;
        mc.interactionManager.attackEntity(mc.player, e);
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
