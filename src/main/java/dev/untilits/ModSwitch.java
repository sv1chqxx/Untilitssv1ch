package dev.untilits;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Вкладка «Моды»: включение/выключение jar'ов в папке mods и самого мода untilits (флаг-файл). */
public final class ModSwitch {
    public record Entry(Path path, boolean enabled, String title) { }

    private ModSwitch() { }

    private static Path modsDir() { return FabricLoader.getInstance().getGameDir().resolve("mods"); }
    private static Path flag() { return FabricLoader.getInstance().getConfigDir().resolve("untilits-off.flag"); }

    public static boolean isOff() {
        try { return Files.exists(flag()); } catch (Throwable t) { return false; }
    }

    public static void setOff(boolean off) {
        try {
            Path f = flag();
            if (off) { Files.createDirectories(f.getParent()); Files.writeString(f, "untilits disabled"); }
            else Files.deleteIfExists(f);
        } catch (IOException e) { Notif.push("Не удалось записать флаг: " + e.getMessage(), false); }
    }

    /** jar самого мода — его в общем списке не показываем. */
    private static String ownFileName() {
        try {
            var c = FabricLoader.getInstance().getModContainer("untilits");
            if (c.isPresent()) for (Path p : c.get().getOrigin().getPaths()) return p.getFileName().toString();
        } catch (Throwable ignored) { }
        return "";
    }

    public static List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        Path dir = modsDir();
        if (!Files.isDirectory(dir)) return out;
        String own = ownFileName();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> {
                String n = p.getFileName().toString();
                return (n.endsWith(".jar") || n.endsWith(".jar.disabled")) && !n.equals(own);
            }).sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase())).forEach(p -> {
                String n = p.getFileName().toString();
                boolean en = n.endsWith(".jar");
                String t = n.replace(".jar.disabled", "").replace(".jar", "");
                out.add(new Entry(p, en, t));
            });
        } catch (IOException ignored) { }
        return out;
    }

    public static void toggle(Entry e, boolean enable) {
        try {
            String n = e.path().getFileName().toString();
            String nn = enable ? n.replace(".jar.disabled", ".jar") : (n.endsWith(".jar") ? n + ".disabled" : n);
            Files.move(e.path(), e.path().resolveSibling(nn));
            Notif.push(e.title() + (enable ? ": включён (после перезапуска)" : ": выключен (после перезапуска)"), enable);
        } catch (Throwable t) {
            Notif.push("Файл занят системой — выключи мод через лаунчер", false);
        }
    }
}
