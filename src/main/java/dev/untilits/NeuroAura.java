package dev.untilits;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Small online neural predictor used by NeuroAura. It learns the relationship between
 * recent target velocity and the next observed velocity, then predicts a short movement
 * horizon. It does not modify packets, attack timing, or server-side state.
 */
final class NeuroAura {
    private static final int INPUTS = 4;
    private static final int HIDDEN = 8;
    private static final int OUTPUTS = 3;
    private static final float RATE = 0.018f;
    private final float[][] w1 = new float[HIDDEN][INPUTS];
    private final float[] b1 = new float[HIDDEN];
    private final float[][] w2 = new float[OUTPUTS][HIDDEN];
    private final float[] b2 = new float[OUTPUTS];
    private float[] previousInput;
    private int targetId = Integer.MIN_VALUE;
    private int samples;

    NeuroAura() {
        int seed = 0x51A7;
        for (int h = 0; h < HIDDEN; h++) {
            for (int i = 0; i < INPUTS; i++) {
                seed = seed * 1664525 + 1013904223;
                w1[h][i] = (((seed >>> 8) & 0xFFFF) / 65535.0f - 0.5f) * 0.16f;
            }
            for (int o = 0; o < OUTPUTS; o++) {
                seed = seed * 1664525 + 1013904223;
                w2[o][h] = (((seed >>> 8) & 0xFFFF) / 65535.0f - 0.5f) * 0.16f;
            }
        }
    }

    void reset() { previousInput = null; targetId = Integer.MIN_VALUE; samples = 0; }

    void observe(LivingEntity target) {
        if (target == null) { reset(); return; }
        if (target.getId() != targetId) { reset(); targetId = target.getId(); }
        Vec3d v = target.getVelocity();
        float[] current = input(v, target.isOnGround() ? 0.0f : 1.0f);
        if (previousInput != null) train(previousInput, new float[]{clamp(v.x), clamp(v.y), clamp(v.z)});
        previousInput = current;
        samples++;
    }

    Vec3d predictPoint(LivingEntity target) {
        if (target == null) return Vec3d.ZERO;
        Vec3d velocity = target.getVelocity();
        if (target.getId() != targetId || samples < 2) return target.getBoundingBox().getCenter().add(velocity.multiply(1.15));
        float[] predicted = forward(input(velocity, target.isOnGround() ? 0.0f : 1.0f));
        double horizon = target.isOnGround() ? 1.25 : 1.55;
        return target.getBoundingBox().getCenter().add(
                MathHelper.clamp(predicted[0], -1.5f, 1.5f) * horizon,
                MathHelper.clamp(predicted[1], -1.0f, 1.0f) * horizon,
                MathHelper.clamp(predicted[2], -1.5f, 1.5f) * horizon);
    }

    private static float[] input(Vec3d v, float airborne) {
        return new float[]{clamp(v.x), clamp(v.y), clamp(v.z), airborne};
    }

    private float[] forward(float[] in) {
        float[] hidden = new float[HIDDEN];
        for (int h = 0; h < HIDDEN; h++) {
            float sum = b1[h];
            for (int i = 0; i < INPUTS; i++) sum += w1[h][i] * in[i];
            hidden[h] = (float) Math.tanh(sum);
        }
        float[] out = new float[OUTPUTS];
        for (int o = 0; o < OUTPUTS; o++) {
            float sum = b2[o];
            for (int h = 0; h < HIDDEN; h++) sum += w2[o][h] * hidden[h];
            out[o] = (float) Math.tanh(sum) * 1.5f;
        }
        return out;
    }

    private void train(float[] in, float[] expected) {
        float[] hidden = new float[HIDDEN];
        for (int h = 0; h < HIDDEN; h++) {
            float sum = b1[h];
            for (int i = 0; i < INPUTS; i++) sum += w1[h][i] * in[i];
            hidden[h] = (float) Math.tanh(sum);
        }
        float[] out = forward(in);
        float[] deltaOut = new float[OUTPUTS];
        for (int o = 0; o < OUTPUTS; o++) {
            float raw = out[o] / 1.5f;
            deltaOut[o] = (expected[o] - out[o]) * (1.0f - raw * raw);
        }
        float[] deltaHidden = new float[HIDDEN];
        for (int h = 0; h < HIDDEN; h++) {
            float back = 0;
            for (int o = 0; o < OUTPUTS; o++) back += deltaOut[o] * w2[o][h];
            deltaHidden[h] = back * (1.0f - hidden[h] * hidden[h]);
        }
        for (int o = 0; o < OUTPUTS; o++) {
            for (int h = 0; h < HIDDEN; h++) w2[o][h] += RATE * deltaOut[o] * hidden[h];
            b2[o] += RATE * deltaOut[o];
        }
        for (int h = 0; h < HIDDEN; h++) {
            for (int i = 0; i < INPUTS; i++) w1[h][i] += RATE * deltaHidden[h] * in[i];
            b1[h] += RATE * deltaHidden[h];
        }
    }

    private static float clamp(double value) { return (float) MathHelper.clamp(value, -1.5, 1.5); }
}
