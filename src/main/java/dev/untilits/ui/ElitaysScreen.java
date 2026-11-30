package dev.untilits.ui;

import dev.untilits.Aim;
import dev.untilits.Cfg;
import dev.untilits.Features;
import dev.untilits.Gfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Меню untilits: чёрный Liquid Glass, категории слева, поиск, карточки функций, правая панель.
 * Все анимации считаются от реального времени (exp-сглаживание), не от FPS.
 */
public final class ElitaysScreen extends UiScreen {
    private static final String[] CATS = {"Все", "Визуалы", "Бой", "HUD", "Мир", "Оптимизация"};
    private static int cat = 0;

    private static final class Card {
        final String id, title, desc, cat;
        final List<Item> opts = new ArrayList<>();
        float hover, sw;          // анимации: подсветка и положение переключателя
        int x, y, w, h;
        Card(String id, String title, String desc, String cat) { this.id = id; this.title = title; this.desc = desc; this.cat = cat; }
        Card add(Item i) { opts.add(i); return this; }
        boolean on() { return Features.ALL.get(id).get().getAsBoolean(); }
        void toggle() { Features.F f = Features.ALL.get(id); f.set().accept(!f.get().getAsBoolean()); }
    }

    private final List<Card> cards = new ArrayList<>();
    private final TextBox search = new TextBox("Поиск по модулям…", 24, null);
    private final Map<String, Float> catAnim = new HashMap<>();
    private long lastNs = System.nanoTime();
    private float open, switchA = 1f, scroll, scrollT, pillY = -1;
    private float dt;
    private int cx0, cy0, cw, ch;           // область карточек
    private int infoX, infoW;
    private int contentH;
    private Item activeDrag;

    public ElitaysScreen() { super("untilits"); build(); }

    // ============================================================ карточки

    private static Item sl(String l, int a, int b, int s, String u, java.util.function.IntSupplier g, java.util.function.IntConsumer st) { return new Slider(l, a, b, s, u, g, st); }
    private static Item tg(String l, java.util.function.BooleanSupplier g, java.util.function.Consumer<Boolean> st) { return new Toggle(l, g, st); }

    private void build() {
        Cfg.Data d = Cfg.D;
        // --- Визуалы
        cards.add(new Card("esp", "PlayerESP", "Отображение игроков через стены", "Визуалы")
                .add(sl("Дальность", 16, 512, 16, "", () -> d.espRange, v -> d.espRange = v))
                .add(tg("Контур-glow", () -> d.espGlow, v -> d.espGlow = v)));
        cards.add(new Card("names", "NameTags", "Ники, здоровье и предметы над игроками", "Визуалы")
                .add(sl("Дальность", 16, 512, 16, "", () -> d.nameRange, v -> d.nameRange = v))
                .add(tg("Здоровье", () -> d.nameHp, v -> d.nameHp = v)));
        cards.add(new Card("tracers", "Tracers", "Линии к игрокам", "Визуалы")
                .add(sl("Дальность", 16, 512, 16, "", () -> d.tracerRange, v -> d.tracerRange = v)));
        cards.add(new Card("tgtEsp", "Target ESP", "Маркер на цели", "Визуалы")
                .add(sl("Размер", 40, 250, 10, "%", () -> d.tgtSize, v -> d.tgtSize = v))
                .add(tg("Вспышка при ударе", () -> d.tgtFlash, v -> d.tgtFlash = v)));
        cards.add(new Card("hbOn", "Hitbox ESP", "Хитбоксы игроков", "Визуалы")
                .add(tg("Мобы", () -> d.hbMobs, v -> d.hbMobs = v)));
        cards.add(new Card("chestEsp", "Chest ESP", "Сундуки сквозь блоки", "Визуалы")
                .add(sl("Дальность", 8, 128, 8, "", () -> d.chestRange, v -> d.chestRange = v)));
        cards.add(new Card("jumpCircles", "Jump Circles", "Круги при прыжке", "Визуалы")
                .add(sl("Размер", 50, 220, 10, "%", () -> d.jcSize, v -> d.jcSize = v)));
        cards.add(new Card("killFx", "Kill Effects", "Эффекты при убийстве", "Визуалы"));
        cards.add(new Card("hitFx", "Hit Particles", "Частицы при ударе", "Визуалы"));
        cards.add(new Card("hitmarker", "Hitmarker", "Маркер попадания", "Визуалы"));
        cards.add(new Card("fullbright", "Fullbright", "Полная яркость мира", "Визуалы"));
        cards.add(new Card("itemPhys", "Item Physics", "Физика выпавших предметов", "Визуалы"));
        cards.add(new Card("damageNumbers", "Цифры урона", "Всплывающий урон", "Визуалы")
                .add(sl("Размер", 50, 250, 10, "%", () -> d.dmgScale, v -> d.dmgScale = v)));
        cards.add(new Card("blood", "Кровь", "Брызги при попадании", "Визуалы")
                .add(sl("Количество", 25, 300, 25, "%", () -> d.bloodAmount, v -> d.bloodAmount = v)));
        // --- Бой
        cards.add(new Card("aimOn", "AimAssist", "Помощь в наведении", "Бой")
                .add(sl("Дистанция", 1, 6, 1, "", () -> d.aimDist, v -> d.aimDist = v))
                .add(sl("FOV", 10, 180, 10, "°", () -> d.aimFov, v -> d.aimFov = v))
                .add(sl("Сила", 10, 100, 10, "%", () -> d.aimStrength, v -> d.aimStrength = v)));
        cards.add(new Card("trigOn", "TriggerBot", "Автоклик по цели под прицелом", "Бой")
                .add(sl("Дистанция", 1, 6, 1, "", () -> d.trigDist, v -> d.trigDist = v))
                .add(tg("Только криты", () -> d.trigCrit, v -> d.trigCrit = v)));
        cards.add(new Card("kaOn", "KillAura", "Автоудар по целям в зоне", "Бой")
                .add(sl("Дальность", 2, 3, 1, "", () -> d.kaRange, v -> d.kaRange = v))
                .add(sl("FOV", 30, 360, 15, "°", () -> d.kaFov, v -> d.kaFov = v))
                .add(sl("Скорость доводки", 1, 8, 1, "", () -> d.kaSpeed, v -> d.kaSpeed = v))
                .add(new Cycle("Режим", () -> Aim.KA_MODES[d.kaMode], () -> d.kaMode = (d.kaMode + 1) % Aim.KA_MODES.length)));
        cards.add(new Card("neuroAura", "NeuroAura", "Предсказание движения цели", "Бой"));
        cards.add(new Card("cdOn", "Cooldowns", "Кулдауны предметов", "Бой"));
        // --- HUD
        cards.add(new Card("fps", "FPS", "Счётчик кадров", "HUD"));
        cards.add(new Card("cps", "CPS", "Клики в секунду", "HUD"));
        cards.add(new Card("ping", "Пинг", "Задержка до сервера", "HUD"));
        cards.add(new Card("coords", "Координаты", "XYZ на экране", "HUD")
                .add(new Cycle("Положение", () -> new String[]{"Лево-верх", "Право-верх", "Лево-низ", "Право-низ"}[d.hudCorner], () -> d.hudCorner = (d.hudCorner + 1) % 4)));
        cards.add(new Card("keys", "Клавиши", "Показ нажатых клавиш", "HUD"));
        cards.add(new Card("armor", "Броня", "Броня на HUD", "HUD"));
        cards.add(new Card("potionHud", "Potion HUD", "Активные эффекты", "HUD"));
        cards.add(new Card("sysHud", "System HUD", "Нагрузка и память", "HUD"));
        cards.add(new Card("bpsHud", "Скорость (BPS)", "Блоков в секунду", "HUD"));
        cards.add(new Card("clockHud", "Часы", "Время на экране", "HUD"));
        cards.add(new Card("comboHud", "Счётчик комбо", "Серия ударов", "HUD"));
        cards.add(new Card("distHud", "Дистанция до цели", "Расстояние до цели", "HUD"));
        cards.add(new Card("notif", "Уведомления", "Всплывающие сообщения", "HUD"));
        cards.add(new Card("kbHud", "Таблица кейбиндов", "Список привязанных клавиш", "HUD"));
        // --- Мир
        cards.add(new Card("ambOn", "Ambience", "Время суток и погода", "Мир")
                .add(sl("Время суток", 0, 24000, 500, "", () -> d.ambTime, v -> d.ambTime = v))
                .add(tg("Зафиксировать время", () -> d.ambTimeLock, v -> d.ambTimeLock = v)));
        cards.add(new Card("zoomOn", "Zoom", "Приближение (клавиша C)", "Мир")
                .add(sl("Сила", 2, 12, 1, "x", () -> d.zoomFactor, v -> d.zoomFactor = v)));
        cards.add(new Card("flOn", "FreeLook", "Осмотр без поворота (Left Alt)", "Мир"));
        cards.add(new Card("freecam", "FreeCam", "Свободная камера", "Мир")
                .add(sl("Скорость", 1, 20, 1, "", () -> d.freecamSpeed, v -> d.freecamSpeed = v)));
        cards.add(new Card("wpEnabled", "Метки", "Waypoints", "Мир"));
        cards.add(new Card("srchOn", "Block Search", "Подсветка блоков", "Мир")
                .add(sl("Радиус", 4, 64, 4, "", () -> d.srchRange, v -> d.srchRange = v)));
        cards.add(new Card("shulkerPrev", "Shulker Preview", "Содержимое шалкера в подсказке", "Мир"));
        cards.add(new Card("predict", "Predictions", "Траектории снарядов", "Мир"));
        // --- Оптимизация
        cards.add(new Card("memOpt", "Memory Optimizer", "Очистка памяти", "Оптимизация"));
        cards.add(new Card("zeroTcp", "TCP NoDelay", "Меньше сетевая задержка", "Оптимизация"));
        cards.add(new Card("zeroJump", "Без задержки прыжка", "Мгновенный повторный прыжок", "Оптимизация"));
        cards.add(new Card("zeroSnap", "SnapTap (SOCD)", "Разрешение конфликта клавиш", "Оптимизация"));
        for (Card c : cards) c.sw = c.on() ? 1f : 0f;
    }

    // ============================================================ раскладка

    @Override
    protected void init() {
        layoutPanel(Math.min(740, width - 16), Math.min(440, height - 16));
        open = Math.min(open, 0.0f);
        infoW = 150;
        cx0 = px + 148; cy0 = py + 44;
        infoX = px + pw - infoW - 12;
        cw = infoX - 10 - cx0;
        ch = py + ph - 30 - cy0;
    }

    private boolean visible(Card c) {
        if (cat != 0 && !CATS[cat].equals(c.cat)) return false;
        String q = search.text.trim().toLowerCase();
        return q.isEmpty() || c.title.toLowerCase().contains(q) || c.desc.toLowerCase().contains(q);
    }

    private void layoutCards() {
        int colW = (cw - 10) / 2;
        int[] colY = {0, 0};
        for (Card c : cards) {
            if (!visible(c)) { c.w = 0; continue; }
            int col = colY[0] <= colY[1] ? 0 : 1;
            c.w = colW;
            c.h = 46;
            for (Item it : c.opts) c.h += it.h + 3;
            c.h += c.opts.isEmpty() ? 0 : 6;
            c.x = cx0 + col * (colW + 10);
            c.y = colY[col];
            colY[col] += c.h + 10;
        }
        contentH = Math.max(colY[0], colY[1]);
    }

    private int maxScroll() { return Math.max(0, contentH - ch); }

    private static float ease(float t) { t = Math.max(0f, Math.min(1f, t)); return 1f - (float) Math.pow(1f - t, 3); }

    private float approach(float cur, float tgt, float k) { return cur + (tgt - cur) * (1f - (float) Math.exp(-dt * k)); }

    // ============================================================ рендер

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        long now = System.nanoTime();
        dt = Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        open = Math.min(1f, open + dt * 3.2f);
        float e = ease(open);
        switchA = Math.min(1f, switchA + dt * 5f);
        scrollT = Math.max(0, Math.min(maxScroll(), scrollT));
        scroll = approach(scroll, scrollT, 16f);

        // затемнение фона, плавно
        c.fill(0, 0, width, height, ((int) (0x78 * e) << 24) | 0x020204);

        float s = 0.93f + 0.07f * e;
        float ty = (1f - e) * 14f;
        float pcx = px + pw / 2f, pcy = py + ph / 2f;
        int[] m = inv(mx, my, pcx, pcy, s, ty);
        int imx = m[0], imy = m[1];

        c.getMatrices().pushMatrix();
        c.getMatrices().translate(pcx, pcy + ty);
        c.getMatrices().scale(s, s);
        c.getMatrices().translate(-pcx, -pcy);

        panel(c);
        layoutCards();
        sidebar(c, imx, imy);
        topBar(c, imx, imy);
        drawCards(c, imx, imy, e);
        info(c, imx, imy);
        footer(c);

        c.getMatrices().popMatrix();
    }

    private int[] inv(int mx, int my, float pcx, float pcy, float s, float ty) {
        return new int[]{(int) (pcx + (mx - pcx) / s), (int) (pcy + (my - pcy - ty) / s)};
    }

    private void panel(DrawContext c) {
        Gfx.round(c, px - 2, py - 1, pw + 4, ph + 5, 18, 0x22000000, 0x44000000);
        Gfx.round(c, px, py, pw, ph, 16, 0xF2101014, 0xF2050507);
        Gfx.round(c, px + 3, py + 2, pw - 6, ph / 3, 14, 0x16FFFFFF, 0x00FFFFFF);
        Gfx.ring(c, px, py, pw, ph, 16, 0x55FFFFFF);
        c.fill(px + 140, py + 12, px + 141, py + ph - 36, 0x14FFFFFF);
    }

    private void sidebar(DrawContext c, int mx, int my) {
        // логотип
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(px + 22, py + 14);
        c.getMatrices().scale(1.7f, 1.7f);
        Gfx.shadow(c, "untilits", 0, 0, 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        // выбор категории: плавная «таблетка»
        int ix = px + 10, iw = 122, top = py + 56, ih = 26, gap = 5;
        float targetY = top + cat * (ih + gap);
        if (pillY < 0) pillY = targetY;
        pillY = approach(pillY, targetY, 18f);
        Gfx.round(c, ix, (int) pillY, iw, ih, 10, 0x30FFFFFF, 0x16FFFFFF);
        Gfx.ring(c, ix, (int) pillY, iw, ih, 10, 0xAAFFFFFF);
        for (int i = 0; i < CATS.length; i++) {
            int y = top + i * (ih + gap);
            boolean hov = mx >= ix && mx < ix + iw && my >= y && my < y + ih;
            float a = catAnim.getOrDefault(CATS[i], 0f);
            a = approach(a, hov ? 1f : 0f, 14f);
            catAnim.put(CATS[i], a);
            if (a > 0.02f && i != cat) Gfx.round(c, ix, y, iw, ih, 10, ((int) (0x1C * a) << 24) | 0xFFFFFF);
            int col = i == cat ? 0xFFFFFFFF : Gfx.lerp(0x8A8A94, 0xFFFFFF, a);
            Gfx.text(c, CATS[i], ix + 14, y + (ih - 8) / 2, 0xFF000000 | col);
        }
        // профиль
        int py2 = py + ph - 62;
        Gfx.round(c, ix, py2, iw, 34, 10, 0x14FFFFFF);
        Gfx.ring(c, ix, py2, iw, 34, 10, 0x30FFFFFF);
        Gfx.disc(c, ix + 17, py2 + 17, 9, 0x33FFFFFF);
        Gfx.text(c, "u", ix + 15, py2 + 13, 0xFFFFFFFF);
        Gfx.text(c, "untilits", ix + 32, py2 + 8, 0xFFFFFFFF);
        Gfx.text(c, "v2.7.6", ix + 32, py2 + 19, 0xFF8A8A94);
        boolean gh = mx >= ix + iw - 22 && mx < ix + iw - 4 && my >= py2 + 8 && my < py2 + 26;
        Gfx.ring(c, ix + iw - 20, py2 + 11, 12, 12, 6, gh ? 0xFFFFFFFF : 0x88FFFFFF);
        Gfx.disc(c, ix + iw - 14, py2 + 17, 2, gh ? 0xFFFFFFFF : 0x88FFFFFF);
    }

    private void topBar(DrawContext c, int mx, int my) {
        search.x = cx0 + 6; search.y = py + 12; search.w = cw - 40; search.h = 22;
        search.draw(c, mx, my);
        int cxs = px + pw - 34;
        boolean h = mx >= cxs && mx < cxs + 22 && my >= py + 12 && my < py + 34;
        Gfx.round(c, cxs, py + 12, 22, 22, 11, h ? 0x40FFFFFF : 0x18FFFFFF);
        Gfx.ring(c, cxs, py + 12, 22, 22, 11, h ? 0xFFFFFFFF : 0x55FFFFFF);
        Gfx.text(c, "x", cxs + 9, py + 19, 0xFFFFFFFF);
    }

    private void drawCards(DrawContext c, int mx, int my, float openE) {
        int vy0 = cy0, vy1 = cy0 + ch;
        c.enableScissor(cx0 - 2, vy0 - 2, cx0 + cw + 2, vy1 + 2);
        int idx = 0;
        for (Card k : cards) {
            if (k.w == 0) continue;
            // каскадное появление при смене вкладки и открытии
            float t = ease((switchA * 1.35f - idx * 0.045f));
            idx++;
            float off = (1f - t) * 14f;
            int y = k.y - (int) scroll + cy0 + (int) off;
            if (y + k.h < vy0 - 10 || y > vy1 + 10) continue;
            boolean hov = mx >= k.x && mx < k.x + k.w && my >= y && my < y + k.h && my >= vy0 && my < vy1;
            k.hover = approach(k.hover, hov ? 1f : 0f, 12f);
            k.sw = approach(k.sw, k.on() ? 1f : 0f, 14f);
            int a = (int) (255 * t);
            Gfx.round(c, k.x, y, k.w, k.h, 12, ((int) ((0x14 + 0x14 * k.hover) * t) << 24) | 0xFFFFFF);
            Gfx.ring(c, k.x, y, k.w, k.h, 12, (((int) ((0x34 + 0x70 * k.hover + 0x50 * k.sw) * t)) << 24) | 0xFFFFFF);
            Gfx.text(c, k.title, k.x + 12, y + 9, (Math.max(40, a) << 24) | 0xFFFFFF);
            Gfx.text(c, k.desc, k.x + 12, y + 22, (Math.max(40, (int) (a * 0.62f)) << 24) | 0x9A9AA6);
            // переключатель
            int sx = k.x + k.w - 40, sy = y + 10;
            int track = Gfx.lerp(0x3A3A44, 0xE6E6EC, k.sw);
            Gfx.round(c, sx, sy, 28, 14, 7, 0xFF000000 | track);
            Gfx.ring(c, sx, sy, 28, 14, 7, 0x55FFFFFF);
            int kx = sx + 7 + (int) (14 * k.sw);
            Gfx.disc(c, kx, sy + 7, 5, 0xFF000000 | Gfx.lerp(0xC8C8D0, 0x0B0B0E, k.sw));
            if (k.on()) Gfx.round(c, sx - 2, sy - 2, 32, 18, 9, 0x10FFFFFF);
            // настройки
            int oy = y + 42;
            for (Item it : k.opts) {
                it.x = k.x + 12; it.w = k.w - 24; it.y = oy;
                it.draw(c, mx, my);
                oy += it.h + 3;
            }
        }
        c.disableScissor();
        // полоса прокрутки
        if (maxScroll() > 0) {
            int bh = Math.max(20, ch * ch / contentH);
            int by = vy0 + (int) ((ch - bh) * (scroll / maxScroll()));
            Gfx.round(c, cx0 + cw + 1, by, 3, bh, 1, 0x66FFFFFF);
        }
    }

    private void info(DrawContext c, int mx, int my) {
        Cfg.Data d = Cfg.D;
        int on = 0;
        for (Card k : cards) if (k.on()) on++;
        int x = infoX, w = infoW, y = cy0 - 32;
        // информация
        Gfx.round(c, x, y, w, 96, 12, 0x14FFFFFF);
        Gfx.ring(c, x, y, w, 96, 12, 0x34FFFFFF);
        Gfx.text(c, "Информация", x + 12, y + 10, 0xFFFFFFFF);
        c.fill(x + 12, y + 24, x + w - 12, y + 25, 0x18FFFFFF);
        Gfx.text(c, "Активно модулей:", x + 12, y + 33, 0xFF8A8A94);
        String a = String.valueOf(on); Gfx.text(c, a, x + w - 12 - Gfx.tw(a), y + 33, 0xFFFFFFFF);
        Gfx.text(c, "Всего модулей:", x + 12, y + 47, 0xFF8A8A94);
        String b = String.valueOf(cards.size()); Gfx.text(c, b, x + w - 12 - Gfx.tw(b), y + 47, 0xFFFFFFFF);
        Gfx.text(c, "untilits — твой", x + 12, y + 66, 0xFFB8B8C2);
        Gfx.text(c, "клиент для Minecraft", x + 12, y + 77, 0xFFB8B8C2);
        // быстрые настройки
        int y2 = y + 104;
        Gfx.round(c, x, y2, w, 132, 12, 0x14FFFFFF);
        Gfx.ring(c, x, y2, w, 132, 12, 0x34FFFFFF);
        Gfx.text(c, "Быстрые настройки", x + 12, y2 + 10, 0xFFFFFFFF);
        quick[0] = new Cycle("HUD", () -> new String[]{"Лево-верх", "Право-верх", "Лево-низ", "Право-низ"}[d.hudCorner], () -> d.hudCorner = (d.hudCorner + 1) % 4);
        quick[1] = new Swatches("Акцент", new int[]{0xFFFFFF, 0xF49AE8, 0x7FB8FF, 0x7BE3A0}, () -> d.accent, v -> d.accent = 0xFF000000 | v);
        quick[2] = new Slider("Прозрачность", 30, 98, 2, "%", () -> d.glassPct, v -> d.glassPct = v);
        int qy = y2 + 28;
        for (Item it : quick) { it.x = x + 12; it.w = w - 24; it.y = qy; it.draw(c, mx, my); qy += it.h + 6; }
        // классическое меню
        int y3 = y2 + 140;
        boolean h = mx >= x && mx < x + w && my >= y3 && my < y3 + 32;
        Gfx.round(c, x, y3, w, 32, 12, h ? 0x28FFFFFF : 0x14FFFFFF);
        Gfx.ring(c, x, y3, w, 32, 12, h ? 0xAAFFFFFF : 0x34FFFFFF);
        Gfx.text(c, "Классическое меню", x + 12, y3 + 12, 0xFFFFFFFF);
    }

    private final Item[] quick = new Item[3];

    private void footer(DrawContext c) {
        int y = py + ph - 17;
        c.fill(px + 148, y - 6, px + pw - 12, y - 5, 0x12FFFFFF);
        Gfx.text(c, "Minecraft 1.21.11", px + 150, y, 0xFF8A8A94);
        Gfx.text(c, "Fabric", px + 270, y, 0xFF8A8A94);
        Gfx.text(c, "untilits", px + 330, y, 0xFFFFFFFF);
        Gfx.text(c, "P / Esc — закрыть", px + pw - 12 - Gfx.tw("P / Esc — закрыть"), y, 0xFF55555E);
    }

    // ============================================================ ввод

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        float s = 0.93f + 0.07f * ease(open);
        int[] m = inv((int) click.x(), (int) click.y(), px + pw / 2f, py + ph / 2f, s, (1f - ease(open)) * 14f);
        int mx = m[0], my = m[1], btn = click.button();
        bindingId = null;
        TextBox.focused = null;
        // закрыть
        int cxs = px + pw - 34;
        if (mx >= cxs && mx < cxs + 22 && my >= py + 12 && my < py + 34) { close(); return true; }
        if (search.hit(mx, my)) { search.click(mx, my); return true; }
        // категории
        int ix = px + 10, iw = 122, top = py + 56, ih = 26, gap = 5;
        for (int i = 0; i < CATS.length; i++) {
            int y = top + i * (ih + gap);
            if (mx >= ix && mx < ix + iw && my >= y && my < y + ih) {
                if (cat != i) { cat = i; switchA = 0f; scrollT = 0; scroll = 0; }
                return true;
            }
        }
        // шестерёнка/профиль и классическое меню
        int py2 = py + ph - 62;
        if (mx >= ix + iw - 22 && mx < ix + iw - 4 && my >= py2 + 8 && my < py2 + 26) { MinecraftClient.getInstance().setScreen(new MainScreen()); return true; }
        int y3 = cy0 - 32 + 104 + 140;
        if (mx >= infoX && mx < infoX + infoW && my >= y3 && my < y3 + 32) { MinecraftClient.getInstance().setScreen(new MainScreen()); return true; }
        // быстрые настройки
        for (Item it : quick) {
            if (it != null && it.hit(mx, my) && btn == 0) { if (it.click(mx, my)) activeDrag = it; Cfg.save(); return true; }
        }
        // карточки
        if (my >= cy0 && my < cy0 + ch) {
            for (Card k : cards) {
                if (k.w == 0) continue;
                int y = k.y - (int) scroll + cy0;
                if (mx < k.x || mx >= k.x + k.w || my < y || my >= y + k.h) continue;
                if (btn == 2) { bindingId = k.id; return true; }
                if (btn == 0) {
                    for (Item it : k.opts) {
                        if (it.hit(mx, my)) { if (it.click(mx, my)) activeDrag = it; Cfg.save(); return true; }
                    }
                    k.toggle(); Cfg.save();
                }
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (activeDrag != null) {
            float s = 0.93f + 0.07f * ease(open);
            int[] m = inv((int) click.x(), (int) click.y(), px + pw / 2f, py + ph / 2f, s, (1f - ease(open)) * 14f);
            activeDrag.drag(m[0]);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (activeDrag != null) { activeDrag = null; Cfg.save(); return true; }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hx, double vy) {
        scrollT = Math.max(0, Math.min(maxScroll(), scrollT - (float) vy * 46f));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (bindingId == null && TextBox.focused == null && input.key() == GLFW.GLFW_KEY_P) { close(); return true; }
        return super.keyPressed(input);
    }

    @Override protected boolean showBindHint() { return false; }
}
