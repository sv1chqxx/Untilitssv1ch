package dev.untilits.ui;

import dev.untilits.Aim;
import dev.untilits.CombatFx;
import dev.untilits.Cfg;
import dev.untilits.Features;
import dev.untilits.Gfx;
import dev.untilits.NoRender;
import dev.untilits.TargetEsp;
import dev.untilits.VisualFx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Меню untilits: сайдбар, сетка плиток с полосой ENABLED/DISABLED, шестерёнка с настройками модуля.
 * Все анимации считаются от реального времени.
 */
public final class ElitaysScreen extends UiScreen {
    private static final String[] CATS = {"Все", "HUD", "Управление", "Графика", "Бой", "Мир", "Оптимизация"};
    private static int cat = 0, page = 0;       // page: 0 моды, 1 настройки

    private static final class Mod {
        final String name, cat; final int icon; final BooleanSupplier get; final Consumer<Boolean> set; final boolean soon; final String id;
        final List<Item> opts = new ArrayList<>();
        float sw, hover; int x, y, w, h;
        Mod(String id, String name, String cat, int icon, BooleanSupplier get, Consumer<Boolean> set, boolean soon) {
            this.id = id; this.name = name; this.cat = cat; this.icon = icon; this.get = get; this.set = set; this.soon = soon;
        }
        Mod add(Item i) { opts.add(i); return this; }
        boolean on() { return !soon && get.getAsBoolean(); }
    }

    private final List<Mod> mods = new ArrayList<>();
    private final TextBox search = new TextBox("Поиск…", 24, null);
    private final Map<String, Float> hov = new HashMap<>();
    private long lastNs = System.nanoTime();
    private float open, switchA = 1f, scroll, scrollT, pillY = -1, popA;
    private float dt;
    private Mod popup;
    private int gx, gy, gw, gh, contentH;
    private Item activeDrag;
    private final List<Item> pageItems = new ArrayList<>();

    public ElitaysScreen() { super("untilits"); build(); }

    // ============================================================ модули

    private static Item sl(String l, int a, int b, int s, String u, IntSupplier g, IntConsumer st) { return new Slider(l, a, b, s, u, g, st); }
    private static Item tg(String l, BooleanSupplier g, Consumer<Boolean> st) { return new Toggle(l, g, st); }

    private Mod f(String id, String name, String cat, int icon) {
        Features.F ft = Features.ALL.get(id);
        Mod m = new Mod(id, name, cat, icon, ft.get(), ft.set(), false);
        mods.add(m);
        return m;
    }
    private Mod soon(String name, String cat, int icon) { Mod m = new Mod(name, name, cat, icon, () -> false, v -> { }, true); mods.add(m); return m; }
    private Mod custom(String id, String name, String cat, int icon, BooleanSupplier g, Consumer<Boolean> s) { Mod m = new Mod(id, name, cat, icon, g, s, false); mods.add(m); return m; }

    private void build() {
        Cfg.Data d = Cfg.D;
        String[] corners = {"Лево-верх", "Право-верх", "Лево-низ", "Право-низ"};
        // ---- HUD
        soon("Media Player", "HUD", 11);
        custom("sb", "Scoreboard", "HUD", 12, () -> !NoRender.nr(NoRender.SCOREBOARD), v -> NoRender.setNr(NoRender.SCOREBOARD, !v));
        custom("bb", "Boss Bar", "HUD", 1, () -> !NoRender.nr(NoRender.BOSSBAR), v -> NoRender.setNr(NoRender.BOSSBAR, !v));
        f("fps", "FPS", "HUD", 8).add(new Cycle("Положение", () -> corners[d.hudCorner], () -> d.hudCorner = (d.hudCorner + 1) % 4));
        f("coords", "Coordinates", "HUD", 3);
        f("cps", "CPS", "HUD", 0);
        f("reachHud", "Reach Display", "HUD", 13);
        f("ping", "Ping", "HUD", 1);
        f("clockHud", "Clock", "HUD", 8);
        f("potionHud", "Potion Effects", "HUD", 14);
        f("armor", "Armor Status", "HUD", 9);
        f("keys", "Keystrokes", "HUD", 12);
        f("hungerBar", "Hunger Bar", "HUD", 0);
        f("crossOn", "Crosshair", "HUD", 6).add(sl("Размер", 25, 200, 25, "%", () -> d.crossSize, v -> d.crossSize = v)).add(sl("Зазор", 0, 10, 1, "", () -> d.crossGap, v -> d.crossGap = v));
        f("shulkerPrev", "Shulker Preview", "HUD", 12);
        f("wpEnabled", "Waypoints", "HUD", 3).add(tg("Метка смерти", () -> d.wpDeath, v -> d.wpDeath = v));
        soon("Text Hotkeys", "HUD", 2);
        f("sysHud", "System HUD", "HUD", 2);
        f("bpsHud", "Скорость (BPS)", "HUD", 1);
        f("comboHud", "Счётчик комбо", "HUD", 0);
        f("distHud", "Дистанция до цели", "HUD", 13);
        f("notif", "Уведомления", "HUD", 2);
        f("kbHud", "Таблица кейбиндов", "HUD", 12);
        f("damageNumbers", "Цифры урона", "HUD", 10).add(sl("Размер", 50, 250, 10, "%", () -> d.dmgScale, v -> d.dmgScale = v));
        // ---- Управление
        f("toggleSprint", "Toggle Sprint", "Управление", 10);
        f("flOn", "Freelook", "Управление", 15);
        f("zoomOn", "Zoom", "Управление", 4).add(sl("Сила", 2, 12, 1, "x", () -> d.zoomFactor, v -> d.zoomFactor = v));
        soon("GUI Scale", "Управление", 12);
        soon("Identity Changer", "Управление", 0);
        f("freecam", "FreeCam", "Управление", 4).add(sl("Скорость", 1, 20, 1, "", () -> d.freecamSpeed, v -> d.freecamSpeed = v));
        f("zeroSnap", "SnapTap (SOCD)", "Управление", 6);
        // ---- Графика
        custom("nr", "No Render", "Графика", 4, () -> d.nrMask != 0, v -> { if (!v) d.nrMask = 0; })
                .add(tg("Без титров", () -> NoRender.nr(NoRender.TITLES), v -> NoRender.setNr(NoRender.TITLES, v)))
                .add(tg("Без виньетки", () -> NoRender.nr(NoRender.VIGNETTE), v -> NoRender.setNr(NoRender.VIGNETTE, v)))
                .add(tg("Без огня на экране", () -> NoRender.nr(NoRender.FIRE), v -> NoRender.setNr(NoRender.FIRE, v)))
                .add(tg("Без воды на экране", () -> NoRender.nr(NoRender.WATER), v -> NoRender.setNr(NoRender.WATER, v)))
                .add(tg("Без погоды", () -> NoRender.nr(NoRender.WEATHER), v -> NoRender.setNr(NoRender.WEATHER, v)));
        f("fullbright", "Lighting", "Графика", 5);
        soon("Color Saturation", "Графика", 0);
        soon("Motion Blur", "Графика", 11);
        soon("Screen Stretch", "Графика", 13);
        soon("Hurt Cam", "Графика", 2);
        soon("Custom Sky", "Графика", 0);
        f("ambOn", "Weather Changer", "Графика", 14).add(new Cycle("Погода", () -> VisualFx.WEATHER[d.ambWeather], () -> d.ambWeather = (d.ambWeather + 1) % 4));
        f("ambOn", "Time Changer", "Графика", 8).add(sl("Время суток", 0, 24000, 500, "", () -> d.ambTime, v -> d.ambTime = v)).add(tg("Зафиксировать время", () -> d.ambTimeLock, v -> d.ambTimeLock = v));
        soon("Fog Customizer", "Графика", 14);
        soon("Custom Glint", "Графика", 5);
        f("itemPhys", "Item Physics", "Графика", 7);
        // ---- Бой
        f("killFx", "Kill Effect", "Бой", 14).add(new Cycle("Эффект", () -> VisualFx.KILL[d.killMode], () -> d.killMode = (d.killMode + 1) % VisualFx.KILL.length));
        f("hitFx", "Hit Color", "Бой", 0).add(new Cycle("Вид", () -> CombatFx.HIT_MODES[d.hitMode], () -> d.hitMode = (d.hitMode + 1) % 4));
        f("hbOn", "Hitbox", "Бой", 7).add(tg("Мобы", () -> d.hbMobs, v -> d.hbMobs = v));
        soon("Block Outline", "Бой", 7);
        soon("View Model", "Бой", 10);
        soon("Swing Animation", "Бой", 10);
        soon("2D Items", "Бой", 12);
        soon("Item Resize", "Бой", 7);
        f("hitmarker", "Hitmarker", "Бой", 6);
        f("aimOn", "AimAssist", "Бой", 6)
                .add(sl("Дистанция", 1, 6, 1, "", () -> d.aimDist, v -> d.aimDist = v))
                .add(sl("FOV", 10, 180, 10, "°", () -> d.aimFov, v -> d.aimFov = v))
                .add(sl("Сила", 10, 100, 10, "%", () -> d.aimStrength, v -> d.aimStrength = v));
        f("trigOn", "TriggerBot", "Бой", 10)
                .add(sl("Дистанция", 1, 6, 1, "", () -> d.trigDist, v -> d.trigDist = v))
                .add(tg("Только криты", () -> d.trigCrit, v -> d.trigCrit = v));
        f("kaOn", "KillAura", "Бой", 10)
                .add(sl("Дальность", 2, 3, 1, "", () -> d.kaRange, v -> d.kaRange = v))
                .add(sl("FOV", 30, 360, 15, "°", () -> d.kaFov, v -> d.kaFov = v))
                .add(sl("Скорость доводки", 1, 8, 1, "", () -> d.kaSpeed, v -> d.kaSpeed = v))
                .add(new Cycle("Режим", () -> Aim.KA_MODES[d.kaMode], () -> d.kaMode = (d.kaMode + 1) % Aim.KA_MODES.length));
        f("neuroAura", "NeuroAura", "Бой", 11);
        f("cdOn", "Cooldowns", "Бой", 8);
        f("blood", "Кровь", "Бой", 0).add(sl("Количество", 25, 300, 25, "%", () -> d.bloodAmount, v -> d.bloodAmount = v));
        // ---- Мир
        f("esp", "PlayerESP", "Мир", 4).add(sl("Дальность", 16, 512, 16, "", () -> d.espRange, v -> d.espRange = v)).add(tg("Контур-glow", () -> d.espGlow, v -> d.espGlow = v));
        f("names", "NameTags", "Мир", 2).add(sl("Дальность", 16, 512, 16, "", () -> d.nameRange, v -> d.nameRange = v)).add(tg("Здоровье", () -> d.nameHp, v -> d.nameHp = v));
        f("tracers", "Tracers", "Мир", 13).add(sl("Дальность", 16, 512, 16, "", () -> d.tracerRange, v -> d.tracerRange = v));
        f("tgtEsp", "Target ESP", "Мир", 6).add(sl("Размер", 40, 250, 10, "%", () -> d.tgtSize, v -> d.tgtSize = v)).add(tg("Вспышка при ударе", () -> d.tgtFlash, v -> d.tgtFlash = v))
                .add(new Cycle("Режим", () -> TargetEsp.MODES[d.tgtMode], () -> d.tgtMode = (d.tgtMode + 1) % TargetEsp.MODES.length));
        f("chestEsp", "Chest ESP", "Мир", 7).add(sl("Дальность", 8, 128, 8, "", () -> d.chestRange, v -> d.chestRange = v));
        f("jumpCircles", "Jump Circles", "Мир", 0).add(sl("Размер", 50, 220, 10, "%", () -> d.jcSize, v -> d.jcSize = v));
        f("srchOn", "Block Search", "Мир", 4).add(sl("Радиус", 4, 32, 4, "", () -> d.srchRange, v -> d.srchRange = v));
        f("predict", "Predictions", "Мир", 13);
        // ---- Оптимизация
        f("memOpt", "Memory Optimizer", "Оптимизация", 2);
        f("zeroTcp", "TCP NoDelay", "Оптимизация", 10);
        f("zeroJump", "Без задержки прыжка", "Оптимизация", 10);
        f("fastExp", "FastEXP", "Оптимизация", 14);
        for (Mod m : mods) m.sw = m.on() ? 1f : 0f;

        pageItems.add(new Swatches("Цвет акцента", new int[]{0xFFFFFF, 0xF49AE8, 0x7FB8FF, 0x7BE3A0, 0xFFC86B}, () -> Cfg.D.accent, v -> Cfg.D.accent = 0xFF000000 | v));
        pageItems.add(sl("Прозрачность стекла", 30, 98, 2, "%", () -> Cfg.D.glassPct, v -> Cfg.D.glassPct = v));
        pageItems.add(new Cycle("Положение HUD", () -> corners[Cfg.D.hudCorner], () -> Cfg.D.hudCorner = (Cfg.D.hudCorner + 1) % 4));
        pageItems.add(new Button("Классическое меню (все панели настроек)", () -> MinecraftClient.getInstance().setScreen(new MainScreen())));
    }

    // ============================================================ раскладка

    @Override
    protected void init() {
        layoutPanel(Math.min(760, width - 16), Math.min(430, height - 16));
        open = 0f;
        gx = px + 168; gy = py + 70;
        gw = pw - 168 - 14; gh = ph - 70 - 12;
    }

    private boolean visible(Mod m) {
        if (cat != 0 && !CATS[cat].equals(m.cat)) return false;
        String q = search.text.trim().toLowerCase();
        return q.isEmpty() || m.name.toLowerCase().contains(q);
    }

    private void layoutGrid() {
        int cols = 3, gap = 10, tw = (gw - gap * (cols - 1) - 6) / cols, th = 96, n = 0;
        for (Mod m : mods) {
            if (!visible(m)) { m.w = 0; continue; }
            m.w = tw; m.h = th;
            m.x = gx + (n % cols) * (tw + gap);
            m.y = (n / cols) * (th + gap);
            n++;
        }
        contentH = ((n + cols - 1) / cols) * (th + gap);
    }

    private int maxScroll() { return Math.max(0, contentH - gh); }
    private static float ease(float t) { t = Math.max(0f, Math.min(1f, t)); return 1f - (float) Math.pow(1f - t, 3); }
    private float approach(float cur, float tgt, float k) { return cur + (tgt - cur) * (1f - (float) Math.exp(-dt * k)); }
    private int[] inv(int mx, int my) {
        float e = ease(open), s = 0.93f + 0.07f * e, ty = (1f - e) * 14f, pcx = px + pw / 2f, pcy = py + ph / 2f;
        return new int[]{(int) (pcx + (mx - pcx) / s), (int) (pcy + (my - pcy - ty) / s)};
    }

    // ============================================================ рендер

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        long now = System.nanoTime();
        dt = Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        open = Math.min(1f, open + dt * 3.2f);
        float e = ease(open);
        switchA = Math.min(1f, switchA + dt * 4.5f);
        popA = approach(popA, popup != null ? 1f : 0f, 16f);
        scrollT = Math.max(0, Math.min(maxScroll(), scrollT));
        scroll = approach(scroll, scrollT, 16f);

        c.fill(0, 0, width, height, ((int) (0x78 * e) << 24) | 0x020204);
        float s = 0.93f + 0.07f * e, ty = (1f - e) * 14f, pcx = px + pw / 2f, pcy = py + ph / 2f;
        int[] m = inv(mx, my);
        int imx = popup != null ? -9999 : m[0], imy = popup != null ? -9999 : m[1];

        c.getMatrices().pushMatrix();
        c.getMatrices().translate(pcx, pcy + ty);
        c.getMatrices().scale(s, s);
        c.getMatrices().translate(-pcx, -pcy);

        panel(c);
        sidebar(c, imx, imy);
        if (page == 0) {
            modsHeader(c, imx, imy);
            layoutGrid();
            grid(c, imx, imy);
        } else settingsPage(c, imx, imy);
        if (popA > 0.02f && popup != null || popA > 0.02f) popup(c, m[0], m[1]);
        c.getMatrices().popMatrix();
    }

    private void panel(DrawContext c) {
        Gfx.round(c, px - 2, py - 1, pw + 4, ph + 5, 16, 0x22000000, 0x44000000);
        Gfx.round(c, px, py, pw, ph, 14, 0xF40E0E12, 0xF4050507);
        Gfx.round(c, px + 3, py + 2, pw - 6, ph / 4, 12, 0x14FFFFFF, 0x00FFFFFF);
        Gfx.ring(c, px, py, pw, ph, 14, 0x55FFFFFF);
        c.fill(px + 156, py + 12, px + 157, py + ph - 12, 0x14FFFFFF);
    }

    private void label(DrawContext c, String t, int x, int y) { Gfx.text(c, t, x, y, 0xFF8A8A94); }

    private void sidebar(DrawContext c, int mx, int my) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(px + 18, py + 14);
        c.getMatrices().scale(1.6f, 1.6f);
        Gfx.shadow(c, "UNTILITS", 0, 0, 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        int ix = px + 10, iw = 138, ih = 24;
        label(c, "HUD", ix + 8, py + 48);
        item(c, ix, py + 60, iw, ih, "Классическое меню", false, mx, my, "cls");
        label(c, "MENU", ix + 8, py + 96);
        float target = py + 108 + page * (ih + 4);
        if (pillY < 0) pillY = target;
        pillY = approach(pillY, target, 18f);
        Gfx.round(c, ix, (int) pillY, iw, ih, 9, 0x40FFFFFF, 0x1CFFFFFF);
        Gfx.ring(c, ix, (int) pillY, iw, ih, 9, 0x99FFFFFF);
        item(c, ix, py + 108, iw, ih, "Моды", page == 0, mx, my, "p0");
        item(c, ix, py + 108 + ih + 4, iw, ih, "Настройки", page == 1, mx, my, "p1");
        // профиль
        String nick = MinecraftClient.getInstance().getSession() != null ? MinecraftClient.getInstance().getSession().getUsername() : "Player";
        int y = py + ph - 52;
        c.fill(ix, y - 8, ix + iw, y - 7, 0x16FFFFFF);
        Gfx.round(c, ix + 2, y, 32, 32, 6, 0x33FFFFFF);
        Gfx.text(c, nick.isEmpty() ? "?" : nick.substring(0, 1).toUpperCase(), ix + 15, y + 12, 0xFFFFFFFF);
        Gfx.text(c, nick, ix + 42, y + 6, 0xFFFFFFFF);
        Gfx.text(c, "Fabric 1.21.11", ix + 42, y + 18, 0xFF8A8A94);
    }

    private void item(DrawContext c, int x, int y, int w, int h, String t, boolean sel, int mx, int my, String key) {
        boolean hv = mx >= x && mx < x + w && my >= y && my < y + h;
        float a = approach(hov.getOrDefault(key, 0f), hv ? 1f : 0f, 14f);
        hov.put(key, a);
        if (!sel && a > 0.02f) Gfx.round(c, x, y, w, h, 9, ((int) (0x1C * a) << 24) | 0xFFFFFF);
        Gfx.text(c, t, x + 12, y + (h - 8) / 2, sel ? 0xFFFFFFFF : 0xFF000000 | Gfx.lerp(0x9A9AA6, 0xFFFFFF, a));
    }

    private void modsHeader(DrawContext c, int mx, int my) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(gx, py + 16);
        c.getMatrices().scale(1.4f, 1.4f);
        Gfx.shadow(c, "Моды", 0, 0, 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        search.x = px + pw - 14 - 30 - 150; search.y = py + 12; search.w = 150; search.h = 22;
        search.draw(c, mx, my);
        closeBtn(c, mx, my);
        // чипы категорий
        int x = gx, y = py + 42;
        for (int i = 0; i < CATS.length; i++) {
            int w = Gfx.tw(CATS[i]) + 16;
            boolean sel = i == cat, hv = mx >= x && mx < x + w && my >= y && my < y + 18;
            Gfx.round(c, x, y, w, 18, 9, sel ? 0x44FFFFFF : (hv ? 0x26FFFFFF : 0x14FFFFFF));
            Gfx.ring(c, x, y, w, 18, 9, sel ? 0xBBFFFFFF : 0x2AFFFFFF);
            Gfx.text(c, CATS[i], x + 8, y + 5, sel ? 0xFFFFFFFF : 0xFFB0B0BA);
            x += w + 5;
        }
    }

    private void closeBtn(DrawContext c, int mx, int my) {
        int x = px + pw - 14 - 22, y = py + 12;
        boolean h = mx >= x && mx < x + 22 && my >= y && my < y + 22;
        Gfx.round(c, x, y, 22, 22, 7, h ? 0x40FFFFFF : 0x18FFFFFF);
        Gfx.ring(c, x, y, 22, 22, 7, h ? 0xFFFFFFFF : 0x55FFFFFF);
        Gfx.text(c, "x", x + 9, y + 7, 0xFFFFFFFF);
    }

    private void grid(DrawContext c, int mx, int my) {
        c.enableScissor(gx - 3, gy - 2, gx + gw + 3, gy + gh + 2);
        int idx = 0;
        for (Mod k : mods) {
            if (k.w == 0) continue;
            float t = ease(switchA * 1.4f - idx * 0.025f);
            idx++;
            int y = gy + k.y - (int) scroll + (int) ((1f - t) * 12f);
            if (y + k.h < gy - 4 || y > gy + gh + 4) continue;
            boolean hv = mx >= k.x && mx < k.x + k.w && my >= y && my < y + k.h && my >= gy && my < gy + gh;
            k.hover = approach(k.hover, hv ? 1f : 0f, 12f);
            k.sw = approach(k.sw, k.on() ? 1f : 0f, 12f);
            drawTile(c, k, y, t, mx, my);
        }
        c.disableScissor();
        if (maxScroll() > 0) {
            int bh = Math.max(20, gh * gh / contentH);
            int by = gy + (int) ((gh - bh) * (scroll / maxScroll()));
            Gfx.round(c, gx + gw + 2, by, 3, bh, 1, 0x77FFFFFF);
        }
    }

    private void drawTile(DrawContext c, Mod k, int y, float t, int mx, int my) {
        int a = (int) (255 * t);
        Gfx.round(c, k.x, y, k.w, k.h, 10, (((int) ((0xC0 + 0x20 * k.hover) * t)) << 24) | 0x0B0B0F);
        Gfx.ring(c, k.x, y, k.w, k.h, 10, (((int) ((0x38 + 0x70 * k.hover) * t)) << 24) | 0xFFFFFF);
        icon(c, k.icon, k.x + k.w / 2, y + 28, k.soon ? 0x66FFFFFF : 0xFFFFFFFF);
        String n = k.name;
        while (n.length() > 3 && Gfx.tw(n) > k.w - 10) n = n.substring(0, n.length() - 1);
        Gfx.text(c, n, k.x + (k.w - Gfx.tw(n)) / 2, y + 52, (Math.max(60, a) << 24) | (k.soon ? 0x9A9AA6 : 0xFFFFFF));
        int bh = 20, by = y + k.h - bh;
        int top, bot;
        String label;
        if (k.soon) { top = 0x3A3A44; bot = 0x2A2A32; label = "СКОРО"; }
        else {
            top = Gfx.lerp(0xE5455F, 0x45E074, k.sw); bot = Gfx.lerp(0xC93450, 0x2FB955, k.sw);
            label = k.sw > 0.5f ? "ENABLED" : "DISABLED";
        }
        // нижняя полоса с закруглением только снизу
        Gfx.round(c, k.x + 1, by - 6, k.w - 2, bh + 5, 9, 0xFF000000 | top, 0xFF000000 | bot);
        c.fill(k.x + 1, by - 8, k.x + k.w - 1, by + 2, 0xFF0B0B0F);   // срезаем верх (получается плоский верх полосы)
        Gfx.text(c, label, k.x + (k.w - Gfx.tw(label)) / 2, by + 6, 0xFFFFFFFF);
        // шестерёнка
        if (!k.opts.isEmpty()) {
            int gxp = k.x + k.w - 16, gyp = y + 7;
            boolean gh2 = mx >= gxp - 3 && mx < gxp + 12 && my >= y + 3 && my < y + 20;
            int col = gh2 ? 0xFFFFFFFF : 0x99FFFFFF;
            Gfx.ring(c, gxp, gyp, 9, 9, 4, col);
            Gfx.disc(c, gxp + 4, gyp + 4, 1, col);
        }
    }

    /** Простые иконки из примитивов (без пикселей из текстур). */
    private void icon(DrawContext c, int kind, int cx, int cy, int col) {
        switch (kind) {
            case 0 -> { Gfx.ring(c, cx - 11, cy - 11, 22, 22, 11, col); Gfx.disc(c, cx, cy, 3, col); }
            case 1 -> { for (int i = 0; i < 4; i++) c.fill(cx - 10 + i * 6, cy + 10 - (4 + i * 4), cx - 7 + i * 6, cy + 10, col); }
            case 2 -> { Gfx.ring(c, cx - 11, cy - 10, 22, 20, 5, col); c.fill(cx - 6, cy - 3, cx + 6, cy - 2, col); c.fill(cx - 6, cy + 2, cx + 3, cy + 3, col); }
            case 3 -> { Gfx.ring(c, cx - 8, cy - 11, 16, 16, 8, col); Gfx.disc(c, cx, cy - 3, 3, col); c.fill(cx - 1, cy + 5, cx + 1, cy + 11, col); }
            case 4 -> { Gfx.ring(c, cx - 12, cy - 7, 24, 14, 7, col); Gfx.disc(c, cx, cy, 4, col); }
            case 5 -> { Gfx.disc(c, cx, cy, 6, col); for (int i = 0; i < 8; i++) { double an = i * Math.PI / 4; int rx = cx + (int) Math.round(Math.cos(an) * 11), ry = cy + (int) Math.round(Math.sin(an) * 11); c.fill(rx - 1, ry - 1, rx + 1, ry + 1, col); } }
            case 6 -> { Gfx.ring(c, cx - 10, cy - 10, 20, 20, 10, col); c.fill(cx - 13, cy, cx - 5, cy + 1, col); c.fill(cx + 5, cy, cx + 13, cy + 1, col); c.fill(cx, cy - 13, cx + 1, cy - 5, col); c.fill(cx, cy + 5, cx + 1, cy + 13, col); }
            case 7 -> { Gfx.ring(c, cx - 10, cy - 6, 16, 16, 3, col); Gfx.ring(c, cx - 5, cy - 11, 16, 16, 3, col); }
            case 8 -> { Gfx.ring(c, cx - 11, cy - 11, 22, 22, 11, col); c.fill(cx, cy - 7, cx + 1, cy + 1, col); c.fill(cx, cy, cx + 6, cy + 1, col); }
            case 9 -> { Gfx.ring(c, cx - 9, cy - 11, 18, 22, 8, col); }
            case 10 -> { c.fill(cx + 1, cy - 11, cx + 4, cy - 1, col); c.fill(cx - 4, cy - 2, cx + 3, cy + 1, col); c.fill(cx - 4, cy, cx - 1, cy + 11, col); }
            case 11 -> { int[] hs = {6, 12, 18, 10, 14, 6}; for (int i = 0; i < hs.length; i++) Gfx.round(c, cx - 12 + i * 4, cy - hs[i] / 2, 3, hs[i], 1, col); }
            case 12 -> { for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) Gfx.round(c, cx - 11 + i * 8, cy - 11 + j * 8, 6, 6, 2, col); }
            case 13 -> { c.fill(cx - 11, cy, cx + 11, cy + 1, col); c.fill(cx - 11, cy - 3, cx - 10, cy + 4, col); c.fill(cx + 10, cy - 3, cx + 11, cy + 4, col); }
            default -> { Gfx.disc(c, cx, cy, 4, col); Gfx.ring(c, cx - 11, cy - 3, 22, 6, 3, col); Gfx.ring(c, cx - 3, cy - 11, 6, 22, 3, col); }
        }
    }

    private void settingsPage(DrawContext c, int mx, int my) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(gx, py + 16);
        c.getMatrices().scale(1.4f, 1.4f);
        Gfx.shadow(c, "Настройки", 0, 0, 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        closeBtn(c, mx, my);
        int y = py + 56;
        for (Item it : pageItems) {
            it.x = gx; it.w = Math.min(380, gw - 8); it.y = y;
            it.draw(c, mx, my);
            y += it.h + 8;
        }
    }

    private void popup(DrawContext c, int mx, int my) {
        c.fill(px, py, px + pw, py + ph, ((int) (0x90 * popA) << 24) | 0x000000);
        Mod m = popup;
        if (m == null) return;
        int w = 300, rows = 0;
        for (Item it : m.opts) rows += it.h + 6;
        int h = 52 + rows + 30;
        int x = px + (pw - w) / 2, y = py + (ph - h) / 2 + (int) ((1f - popA) * 14f);
        Gfx.round(c, x, y, w, h, 12, 0xFA121217, 0xFA08080B);
        Gfx.ring(c, x, y, w, h, 12, 0x88FFFFFF);
        Gfx.text(c, m.name, x + 14, y + 12, 0xFFFFFFFF);
        // переключатель модуля
        Toggle on = new Toggle("Включён", m.get, m.set, m.soon ? null : m.id);
        on.x = x + 14; on.w = w - 28; on.y = y + 30; on.h = 18;
        on.draw(c, mx, my);
        int yy = y + 54;
        for (Item it : m.opts) { it.x = x + 14; it.w = w - 28; it.y = yy; it.draw(c, mx, my); yy += it.h + 6; }
        popBox[0] = x; popBox[1] = y; popBox[2] = w; popBox[3] = h;
        popToggle = on;
    }

    private final int[] popBox = new int[4];
    private Toggle popToggle;

    // ============================================================ ввод

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        int[] m = inv((int) click.x(), (int) click.y());
        int mx = m[0], my = m[1], btn = click.button();
        bindingId = null;
        TextBox.focused = null;
        if (popup != null) {
            if (mx < popBox[0] || mx >= popBox[0] + popBox[2] || my < popBox[1] || my >= popBox[1] + popBox[3]) { popup = null; return true; }
            if (popToggle != null && popToggle.hit(mx, my) && btn == 0) { popToggle.click(mx, my); Cfg.save(); return true; }
            if (popToggle != null && popToggle.hit(mx, my) && btn == 2 && popup.id != null && !popup.soon) { bindingId = popup.id; return true; }
            for (Item it : popup.opts) if (it.hit(mx, my) && btn == 0) { if (it.click(mx, my)) activeDrag = it; Cfg.save(); return true; }
            return true;
        }
        int cxs = px + pw - 14 - 22;
        if (mx >= cxs && mx < cxs + 22 && my >= py + 12 && my < py + 34) { close(); return true; }
        int ix = px + 10, iw = 138, ih = 24;
        if (mx >= ix && mx < ix + iw) {
            if (my >= py + 60 && my < py + 60 + ih) { MinecraftClient.getInstance().setScreen(new MainScreen()); return true; }
            if (my >= py + 108 && my < py + 108 + ih) { if (page != 0) { page = 0; switchA = 0f; } return true; }
            if (my >= py + 108 + ih + 4 && my < py + 108 + 2 * ih + 4) { page = 1; return true; }
        }
        if (page == 1) {
            for (Item it : pageItems) if (it.hit(mx, my) && btn == 0) { if (it.click(mx, my)) activeDrag = it; Cfg.save(); return true; }
            return true;
        }
        if (search.hit(mx, my)) { search.click(mx, my); return true; }
        // чипы
        int x = gx, y = py + 42;
        for (int i = 0; i < CATS.length; i++) {
            int w = Gfx.tw(CATS[i]) + 16;
            if (mx >= x && mx < x + w && my >= y && my < y + 18) { if (cat != i) { cat = i; switchA = 0f; scrollT = 0; scroll = 0; } return true; }
            x += w + 5;
        }
        // плитки
        if (my >= gy && my < gy + gh) {
            for (Mod k : mods) {
                if (k.w == 0) continue;
                int ty = gy + k.y - (int) scroll;
                if (mx < k.x || mx >= k.x + k.w || my < ty || my >= ty + k.h) continue;
                if (btn == 2 && !k.soon) { bindingId = k.id; return true; }
                if (btn == 1 && !k.opts.isEmpty()) { popup = k; return true; }
                if (btn == 0) {
                    boolean gear = !k.opts.isEmpty() && mx >= k.x + k.w - 19 && my < ty + 20;
                    if (gear) popup = k;
                    else if (!k.soon) { k.set.accept(!k.get.getAsBoolean()); Cfg.save(); }
                }
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (activeDrag != null) { activeDrag.drag(inv((int) click.x(), (int) click.y())[0]); return true; }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (activeDrag != null) { activeDrag = null; Cfg.save(); return true; }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hx, double vy) {
        if (popup == null && page == 0) scrollT = Math.max(0, Math.min(maxScroll(), scrollT - (float) vy * 46f));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int k = input.key();
        if (bindingId == null && TextBox.focused == null) {
            if (k == GLFW.GLFW_KEY_ESCAPE && popup != null) { popup = null; return true; }
            if (k == GLFW.GLFW_KEY_P) { close(); return true; }
        }
        return super.keyPressed(input);
    }

    @Override protected boolean showBindHint() { return false; }
}
