package dev.untilits;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shift после удара, Auto-Way Event, Fake Player (только на клиенте, пакеты не отправляются). */
public final class Utility {
    private static long shiftAt, shiftEnd;
    private static boolean shiftByUs;
    private static final List<Object[]> EVENTS = new ArrayList<>();   // {Cfg.WP, expiryMs}
    private static final Pattern COORD = Pattern.compile("(-?\\d{1,6})\\D{1,4}(-?\\d{1,3})\\D{1,4}(-?\\d{1,6})");
    private static OtherClientPlayerEntity fake;
    private static final java.util.Set<Integer> HIDDEN = new java.util.HashSet<>();
    public static boolean hidden(int id) { return HIDDEN.contains(id); }

    private Utility() { }

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((msg, overlay) -> {
            if (overlay) return;
            try { onChat(msg.getString()); } catch (Throwable ignored) { }
        });
    }

    public static void noteAttack() {
        if (!Cfg.D.shiftOn) return;
        long n = System.currentTimeMillis();
        shiftAt = n + Cfg.D.shiftDelay;
        shiftEnd = shiftAt + Cfg.D.shiftHold;
    }

    private static void onChat(String text) {
        Cfg.Data d = Cfg.D;
        if (!d.awOn) return;
        String low = text.toLowerCase(Locale.ROOT);
        if (!(low.contains("ивент") || low.contains("эвент") || low.contains("event"))) return;
        if (d.awSkipPortable && (low.contains("перенос") || low.contains("portable"))) return;
        Matcher m = COORD.matcher(text);
        if (!m.find()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        int x = Integer.parseInt(m.group(1)), y = Integer.parseInt(m.group(2)), z = Integer.parseInt(m.group(3));
        for (Cfg.WP w : Waypoints.list()) if (w.name.equals("Event") && w.x == x && w.z == z) return;
        Cfg.WP w = Waypoints.add(mc, "Event", new BlockPos(x, y, z));
        w.color = 0xFFB454;
        Cfg.save();
        EVENTS.add(new Object[]{w, System.currentTimeMillis() + d.awMinutes * 60_000L});
        Notif.push("Event: метка " + x + " " + y + " " + z, true);
    }

    public static void tick(MinecraftClient mc) {
        long n = System.currentTimeMillis();
        // авто-удаление меток событий
        if (!EVENTS.isEmpty()) {
            boolean ch = false;
            for (int i = EVENTS.size() - 1; i >= 0; i--) {
                if (n >= (Long) EVENTS.get(i)[1]) { Waypoints.list().remove((Cfg.WP) EVENTS.get(i)[0]); EVENTS.remove(i); ch = true; }
            }
            if (ch) Cfg.save();
        }
        // shift после удара
        if (mc.player != null && mc.options != null) {
            boolean want = Cfg.D.shiftOn && n >= shiftAt && n < shiftEnd;
            if (want) { mc.options.sneakKey.setPressed(true); shiftByUs = true; }
            else if (shiftByUs) { mc.options.sneakKey.setPressed(false); shiftByUs = false; }
        }
        fakeTick(mc);
        // игроки за стеной: считаем раз в тик, а не в каждом кадре
        HIDDEN.clear();
        if (Cfg.D.espHidden && mc.world != null && mc.player != null) {
            double r2 = (double) Cfg.D.espRange * Cfg.D.espRange;
            for (net.minecraft.entity.player.PlayerEntity pl : mc.world.getPlayers()) {
                if (pl == mc.player || pl == fake || pl.squaredDistanceTo(mc.player) > r2) continue;
                if (!mc.player.canSee(pl)) HIDDEN.add(pl.getId());
            }
        }
    }

    private static void fakeTick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) { fake = null; return; }
        if (Cfg.D.fakeOn) {
            if (fake == null || fake.isRemoved() || fake.getEntityWorld() != mc.world) {
                try {
                    GameProfile gp = new GameProfile(UUID.randomUUID(), mc.player.getName().getString());
                    fake = new OtherClientPlayerEntity(mc.world, gp);
                    fake.setId(-777000);
                    fake.refreshPositionAndAngles(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYaw(), mc.player.getPitch());
                    fake.setHeadYaw(mc.player.getHeadYaw());
                    fake.setBodyYaw(mc.player.getBodyYaw());
                    for (EquipmentSlot sl : EquipmentSlot.values()) fake.equipStack(sl, mc.player.getEquippedStack(sl).copy());
                    mc.world.addEntity(fake);
                } catch (Throwable t) { fake = null; Cfg.D.fakeOn = false; }
            }
        } else if (fake != null) {
            try { mc.world.removeEntity(fake.getId(), Entity.RemovalReason.DISCARDED); } catch (Throwable ignored) { }
            fake = null;
        }
    }
}
