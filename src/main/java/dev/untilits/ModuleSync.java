package dev.untilits;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Синхронизация с лаунчером: config/untilits-modules.json (id модуля лаунчера -> вкл/выкл). */
public final class ModuleSync {
    /** id лаунчера -> id функции в Features. */
    private static final Map<String, String> MAP = new LinkedHashMap<>();
    static {
        MAP.put("FPS", "fps"); MAP.put("Coordinates", "coords"); MAP.put("CPS", "cps"); MAP.put("ReachDisplay", "reachHud");
        MAP.put("Ping", "ping"); MAP.put("Clock", "clockHud"); MAP.put("PotionEffects", "potionHud"); MAP.put("ArmorStatus", "armor");
        MAP.put("Keystrokes", "keys"); MAP.put("HungerBar", "hungerBar"); MAP.put("Crosshair", "crossOn"); MAP.put("ShulkerPreview", "shulkerPrev");
        MAP.put("Waypoints", "wpEnabled"); MAP.put("ToggleSneakSprint", "toggleSprint"); MAP.put("Freelook", "flOn"); MAP.put("Zoom", "zoomOn");
        MAP.put("Lighting", "fullbright"); MAP.put("WeatherChanger", "ambOn"); MAP.put("TimeChanger", "ambOn"); MAP.put("KillEffect", "killFx");
        MAP.put("HitColor", "hitFx"); MAP.put("Hitbox", "hbOn"); MAP.put("ItemPhysics", "itemPhys");
    }

    private ModuleSync() { }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("untilits-modules.json"); }

    public static void apply() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : o.entrySet()) {
                if (!e.getValue().isJsonPrimitive()) continue;
                boolean v = e.getValue().getAsBoolean();
                String k = e.getKey();
                if (k.equals("Scoreboard")) NoRender.setNr(NoRender.SCOREBOARD, !v);
                else if (k.equals("BossBar")) NoRender.setNr(NoRender.BOSSBAR, !v);
                else {
                    String id = MAP.get(k);
                    Features.F ft = id == null ? null : Features.ALL.get(id);
                    if (ft != null) ft.set().accept(v);
                }
            }
        } catch (Throwable ignored) { }
    }

    public static void write() {
        try {
            JsonObject o = new JsonObject();
            for (var e : MAP.entrySet()) {
                Features.F ft = Features.ALL.get(e.getValue());
                if (ft != null) o.addProperty(e.getKey(), ft.get().getAsBoolean());
            }
            o.addProperty("Scoreboard", !NoRender.nr(NoRender.SCOREBOARD));
            o.addProperty("BossBar", !NoRender.nr(NoRender.BOSSBAR));
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, o.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) { }
    }
}
