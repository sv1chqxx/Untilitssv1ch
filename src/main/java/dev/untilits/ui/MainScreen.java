package dev.untilits.ui;

import dev.untilits.Binds;
import dev.untilits.Aim;
import dev.untilits.CombatFx;
import dev.untilits.Cfg;
import dev.untilits.Unhook;
import dev.untilits.Features;
import dev.untilits.Gfx;
import dev.untilits.Notif;
import dev.untilits.ModSwitch;
import dev.untilits.Particles;
import dev.untilits.NoRender;
import dev.untilits.TargetEsp;
import dev.untilits.VisualFx;
import dev.untilits.Waypoints;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Обычное меню (P). Три вкладки (Функции / Визуал / Оптимизация) из «плашек».
 * ЛКМ по плашке — вкл/выкл, ПКМ — настройки сбоку, СКМ — привязка клавиши.
 */
public final class MainScreen extends UiScreen {
    private static final String[] TABS = {"Функции", "Визуал", "Оптимизация", "Моды"};
    private static final String[] CORNERS = {"Лево-верх", "Право-верх", "Лево-низ", "Право-низ"};
    private static final int PW = 212;       // ширина боковой панели настроек
    private static int tab = 0;

    private record PanelDef(String key, String title, Supplier<List<Item>> build) { }
    private static PanelDef panel;           // открытая панель настроек (переживает пересоздание экрана)

    private final List<Plate> plates = new ArrayList<>();
    private List<Item> pItems = new ArrayList<>();
    private int scrollMain, scrollP;
    private float panelA, openA;
    private float tabT = 1f, selY = -1f;
    private int shownTab = -1;
    private long lastNs = System.nanoTime();
    private static float frameDt = 0.016f;
    private int dw = PW;
    private boolean overlay;

    private final TextBox wpName = new TextBox("Название метки", 22, this::wpEnter);
    private final TextBox wpX = new TextBox("X", 10, null), wpY = new TextBox("Y", 10, null), wpZ = new TextBox("Z", 10, null);

    public MainScreen() { super("Untilits"); }

    /** Открыть сразу вкладку «Моды» (аварийный вход, когда сам мод выключен). */
    public static void openModsTab() { tab = 3; }

    @Override
    protected void init() {
        layoutPanel(Math.min(500, width - 16), Math.min(340, height - 16));
        buildPlates();
        rebuildPanel();
        panelA = panel != null ? 1f : 0f;
        relayout();
    }

    @Override protected boolean showBindHint() { return false; }

    // ======================================================= плашки

    private final class Plate extends Item {
        final String label, id;
        final BooleanSupplier get;
        final Consumer<Boolean> set;
        final PanelDef def;

        Plate(String label, String id, BooleanSupplier get, Consumer<Boolean> set, PanelDef def) {
            this.label = label; this.id = id; this.get = get; this.set = set; this.def = def; h = 26;
        }

        boolean hit(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

        float sw = -1f, hv;

        void draw(DrawContext c, int mx, int my) {
            boolean on = get.getAsBoolean(), hov = hit(mx, my);
            if (sw < 0f) sw = on ? 1f : 0f;
            float k = Math.min(1f, frameDt * 14f);
            sw += ((on ? 1f : 0f) - sw) * k;
            hv += ((hov ? 1f : 0f) - hv) * k;
            boolean open = def != null && panel != null && panel.key().equals(def.key());
            int acc = Cfg.D.accent;
            int bg = on ? Gfx.withAlpha(acc, 44 + (int) (38 * hv)) : (((int) (0x10 + 0x18 * hv) << 24) | 0xFFFFFF);
            Gfx.round(c, x, y, w, h, 5, bg);
            if (open) Gfx.ring(c, x, y, w, h, 5, 0xAAFFFFFF);
            boolean binding = id != null && id.equals(bindingId);
            String t = binding ? "Нажми клавишу…" : label;
            int reserve = 44 + (def != null ? 10 : 0);
            while (t.length() > 3 && Gfx.tw(t) > w - reserve) t = t.substring(0, t.length() - 1);
            Gfx.text(c, t, x + 9, y + (h - 8) / 2, binding ? Gfx.withAlpha(acc, 255) : (on ? 0xFFFFFFFF : Gfx.lerp(0xA8A8B4, 0xFFFFFF, hv) | 0xFF000000));
            // переключатель-«таблетка»
            int px2 = x + w - 28, py2 = y + h / 2 - 5;
            int track = Gfx.lerp(0x3A3A46, acc & 0xFFFFFF, sw) | 0xFF000000;
            Gfx.round(c, px2, py2, 20, 10, 5, track);
            Gfx.disc(c, px2 + 5 + Math.round(10 * sw), py2 + 5, 4, 0xFFFFFFFF);
            if (def != null) Gfx.ring(c, px2 - 14, y + h / 2 - 3, 6, 6, 3, open ? 0xFFFFFFFF : 0x77FFFFFF);
            Integer key = id == null ? null : Cfg.D.binds.get(id);
            if (key != null && !binding) {
                String kn = Binds.keyName(key);
                Gfx.text(c, kn, x + w - reserve + 4 - Gfx.tw(kn) + (def != null ? 0 : 10), y + (h - 8) / 2, Gfx.withAlpha(acc, 230));
            }
        }
    }

    private Plate plate(String label, String id, PanelDef def) {
        Features.F f = Features.ALL.get(id);
        return new Plate(label, id, f.get(), f.set(), def);
    }

    private Plate plate(String label, BooleanSupplier get, Consumer<Boolean> set, PanelDef def) {
        return new Plate(label, null, get, set, def);
    }

    private Plate nr(String label, int bit) { return plate(label, () -> NoRender.nr(bit), v -> NoRender.setNr(bit, v), null); }

    private Plate opt(String label, int bit) { return plate(label, () -> NoRender.opt(bit), v -> NoRender.setOpt(bit, v), null); }

    private Plate hk(int i) {
        return new Plate("Text Hotkey " + (i + 1), "hk" + (i + 1), () -> false, v -> { }, def("hk", "Text Hotkeys", this::pHotkeys));
    }

    private void buildPlates() {
        plates.clear();
        Cfg.Data d = Cfg.D;
        switch (tab) {
            case 0 -> {
                PanelDef hud = def("hud", "HUD", this::pHud);
                plates.add(plate("FPS", "fps", hud));
                plates.add(plate("CPS", "cps", hud));
                plates.add(plate("Пинг", "ping", hud));
                plates.add(plate("Координаты", "coords", hud));
                plates.add(plate("Клавиши", "keys", hud));
                plates.add(plate("Броня (HUD)", "armor", hud));
                plates.add(plate("Potion HUD", "potionHud", null));
                plates.add(plate("Скорость (BPS)", "bpsHud", null));
                plates.add(plate("Часы", "clockHud", null));
                plates.add(plate("Дистанция до цели", "distHud", null));
                plates.add(plate("Счётчик комбо", "comboHud", null));
                plates.add(plate("Reach Display", "reachHud", null));
                plates.add(plate("Hunger Bar", "hungerBar", null));
                plates.add(plate("Predictions", "predict", def("predict", "Predictions", this::pPredict)));
                plates.add(plate("Прочность брони", "armorOver", def("armor", "Прочность брони", this::pArmor)));
                plates.add(plate("Метки", "wpEnabled", def("wp", "Метки", this::pWp)));
                plates.add(plate("Уведомления", "notif", null));
                plates.add(plate("Cooldowns", "cdOn", def("cd", "Cooldowns", this::pCd)));
                plates.add(plate("Shulker Preview", "shulkerPrev", null));
                plates.add(plate("Zoom", "zoomOn", def("zoom", "Zoom", this::pZoom)));
                plates.add(plate("FreeLook", "flOn", null));
                plates.add(plate("Toggle Sprint", "toggleSprint", null));
                plates.add(plate("Shift после удара", "shiftOn", def("shift", "Shift после удара", this::pShift)));
                plates.add(plate("Auto-Way Event", "awOn", def("aw", "Auto-Way Event", this::pAw)));
                plates.add(plate("Fake Player", "fakeOn", null));
                plates.add(plate("GUI Scale", () -> MinecraftClient.getInstance().options.getGuiScale().getValue() > 0, v -> { MinecraftClient mc = MinecraftClient.getInstance(); mc.options.getGuiScale().setValue(v ? 3 : 0); mc.onResolutionChanged(); }, def("gui", "GUI Scale", this::pGuiScale)));
                for (int i = 0; i < 4; i++) plates.add(hk(i));
            }
            case 1 -> {
                plates.add(plate("Target ESP", "tgtEsp", def("tgt", "Target ESP", this::pTgt)));
                plates.add(plate("Карточка цели", "tgtInfo", null));
                plates.add(plate("Ambience", "ambOn", def("amb", "Ambience", this::pAmb)));
                plates.add(plate("Kill Effects", "killFx", def("kill", "Kill Effects", this::pKill)));
                plates.add(plate("Jump Circles", "jumpCircles", def("jc", "Jump Circles", this::pJc)));
                plates.add(plate("Hit Particles", "hitFx", def("hitfx", "Hit Particles", this::pHitFx)));
                plates.add(plate("Hitmarker", "hitmarker", def("hitm", "Hitmarker", this::pHitm)));
                plates.add(plate("Цифры урона", "damageNumbers", def("dmg", "Цифры урона", this::pDmg)));
                plates.add(plate("Кровь", "blood", def("blood", "Кровь", this::pBlood)));
                plates.add(plate("Fullbright", "fullbright", null));
                plates.add(plate("Item Physics", "itemPhys", null));
                plates.add(plate("Crosshair", "crossOn", def("cross", "Crosshair", this::pCross)));
                plates.add(plate("Block Outline", "blockOutline", def("outline", "Block Outline", this::pOutline)));
                plates.add(plate("Hurt Cam", "hurtCam", null));
                plates.add(plate("Swing Animation", "swingOn", def("swing", "Swing Animation", this::pSwing)));
                plates.add(plate("Партиклы", "partOn", def("part", "Партиклы", this::pPart)));
                plates.add(plate("Позы руки / View Model", "vmOn", def("vm", "Позы руки / View Model", this::pVm)));
                plates.add(plate("Item Resize", "itemResize", def("itemsz", "Item Resize", this::pItemSize)));
                plates.add(plate("Fog Customizer", "fogOn", def("fog", "Fog Customizer", this::pFog)));
                plates.add(plate("Custom Sky", "skyOn", def("sky", "Custom Sky", this::pSky)));
                plates.add(plate("Screen Stretch", "stretchOn", def("stretch", "Screen Stretch", this::pStretch)));
            }
            case 2 -> {
                plates.add(nr("Без скорборда", NoRender.SCOREBOARD));
                plates.add(nr("Без боссбара", NoRender.BOSSBAR));
                plates.add(nr("Без титров", NoRender.TITLES));
                plates.add(nr("Без виньетки", NoRender.VIGNETTE));
                plates.add(nr("Без портала", NoRender.PORTAL));
                plates.add(nr("Без анимации тотема", NoRender.TOTEM));
                plates.add(nr("Без огня на экране", NoRender.FIRE));
                plates.add(nr("Без воды на экране", NoRender.WATER));
                plates.add(nr("Без дождя и снега", NoRender.WEATHER));
                plates.add(nr("Без дыма", NoRender.SMOKE));
                plates.add(nr("Без частиц ломания", NoRender.BREAK));
                plates.add(nr("Без стрел в игроках", NoRender.ARROWS));
                plates.add(nr("Без свечения игроков", NoRender.PGLOW));
                plates.add(opt("Скрыть предметы", NoRender.O_ITEMS));
                plates.add(opt("Скрыть опыт", NoRender.O_XP));
                plates.add(opt("Скрыть стойки", NoRender.O_STANDS));
                plates.add(opt("Скрыть рамки", NoRender.O_FRAMES));
                plates.add(opt("Скрыть далёкие снаряды", NoRender.O_PROJ));
                plates.add(plate("Дальность сущностей", () -> d.optDist > 0, v -> d.optDist = v ? 64 : 0, def("dist", "Дальность сущностей", this::pDist)));
                plates.add(opt("Simplified Leaves", NoRender.O_LEAVES));
                plates.add(opt("Без блеска зачарований", NoRender.O_GLINT));
                plates.add(plate("Memory Optimizer", "memOpt", null));
                plates.add(plate("FastEXP", "fastExp", null));
            }
            default -> {
                plates.add(plate("Untilits (этот мод)", () -> !ModSwitch.isOff(), v -> ModSwitch.setOff(!v), def("self", "Untilits", this::pSelf)));
                for (ModSwitch.Entry e : ModSwitch.list()) {
                    plates.add(plate(e.title(), e::enabled, v -> { ModSwitch.toggle(e, v); buildPlates(); },
                            def("mod:" + e.title(), e.title(), () -> {
                                List<Item> l = new ArrayList<>();
                                l.add(new Hint(e.enabled() ? "Включён" : "Выключен"));
                                l.add(new Hint("Изменение применяется после перезапуска игры"));
                                return l;
                            })));
                }
            }
        }
        scrollMain = Cfg.clamp(scrollMain, 0, maxScrollMain());
    }

    private PanelDef def(String key, String title, Supplier<List<Item>> b) { return new PanelDef(key, title, b); }

    /** Панель для плашек без своих настроек: переключатель и подсказка про клавишу. */
    private PanelDef generic(Plate p) {
        return new PanelDef("g:" + p.label, p.label, () -> {
            List<Item> l = new ArrayList<>();
            l.add(p.id != null ? feat(p.id, p.label) : new Toggle(p.label, p.get, p.set));
            if (p.id != null) l.add(new Hint("СКМ по плашке — привязать клавишу"));
            else l.add(new Hint("У этой функции нет дополнительных настроек"));
            return l;
        });
    }

    private List<Item> pCross() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("crossOn", "Свой прицел"));
        l.add(new Slider("Размер", 25, 200, 25, "%", () -> d.crossSize, v -> d.crossSize = v));
        l.add(new Slider("Зазор", 0, 10, 1, " px", () -> d.crossGap, v -> d.crossGap = v));
        return l;
    }

    private List<Item> pGuiScale() {
        List<Item> l = new ArrayList<>();
        l.add(new Slider("GUI Scale (0 = авто)", 0, 6, 1, "", () -> MinecraftClient.getInstance().options.getGuiScale().getValue(), v -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.options.getGuiScale().getValue() != v) { mc.options.getGuiScale().setValue(v); mc.onResolutionChanged(); }
        }));
        l.add(new Hint("Применяется сразу"));
        return l;
    }

    private List<Item> pSelf() {
        List<Item> l = new ArrayList<>();
        l.add(new Toggle("Мод untilits включён", () -> !ModSwitch.isOff(), v -> ModSwitch.setOff(!v)));
        l.add(new Hint("Применяется после перезапуска игры."));
        l.add(new Hint("Выключенный мод не грузит функции и меню."));
        l.add(new Hint("Вернуть: лаунчер → «Запускать с модом»,"));
        l.add(new Hint("или Ctrl+Shift+P в игре (вкладка «Моды»)."));
        return l;
    }

    private List<Item> pHotkeys() {
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            final int n = i;
            TextBox tb = new TextBox("Текст или /команда " + (i + 1), 100, null);
            tb.text = Cfg.D.hkText[i];
            hkBoxes[i] = tb;
            l.add(tb);
            l.add(new Button("Сохранить текст " + (i + 1), () -> { Cfg.D.hkText[n] = hkBoxes[n].text; Cfg.save(); }));
        }
        l.add(new Hint("Клавиша: СКМ по плашке Text Hotkey N"));
        return l;
    }

    private final TextBox[] hkBoxes = new TextBox[4];

    private List<Item> pOutline() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("blockOutline", "Подсветка блока под прицелом"));
        l.add(new Slider("Оттенок", 0, 360, 10, "°", () -> d.outlineHue, v -> d.outlineHue = v));
        return l;
    }

    private List<Item> pShift() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("shiftOn", "Shift после удара"));
        l.add(new Slider("Задержка", 0, 500, 10, " мс", () -> d.shiftDelay, v -> d.shiftDelay = v));
        l.add(new Slider("Удержание", 20, 600, 10, " мс", () -> d.shiftHold, v -> d.shiftHold = v));
        return l;
    }

    private List<Item> pAw() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("awOn", "Метки событий из чата"));
        l.add(new Toggle("Пропускать переносные", () -> d.awSkipPortable, v -> d.awSkipPortable = v));
        l.add(new Slider("Удалять через", 1, 120, 1, " мин", () -> d.awMinutes, v -> d.awMinutes = v));
        return l;
    }

    private List<Item> pPart() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("partOn", "Партиклы"));
        l.add(new Toggle("При ударе", () -> d.pAtk, v -> d.pAtk = v));
        l.add(new Toggle("При броске", () -> d.pThrow, v -> d.pThrow = v));
        l.add(new Toggle("При движении", () -> d.pMove, v -> d.pMove = v));
        l.add(new Toggle("При бездействии", () -> d.pIdle, v -> d.pIdle = v));
        l.add(new Toggle("При тотеме", () -> d.pTotem, v -> d.pTotem = v));
        l.add(new Cycle("Тип", () -> Particles.TYPES[d.pType], () -> d.pType = (d.pType + 1) % Particles.TYPES.length));
        l.add(new Cycle("Цвет", () -> d.pColorMode == 0 ? "Клиент" : "Свой", () -> d.pColorMode = 1 - d.pColorMode));
        l.add(new Slider("Оттенок", 0, 360, 10, "°", () -> d.pHue, v -> d.pHue = v));
        l.add(new Slider("Скорость", 20, 300, 10, "%", () -> d.pSpeed, v -> d.pSpeed = v));
        l.add(new Slider("Размер", 30, 300, 10, "%", () -> d.pSize, v -> d.pSize = v));
        l.add(new Slider("Сильный Y-фактор", 0, 100, 5, "%", () -> d.pYf, v -> d.pYf = v));
        l.add(new Slider("Кол-во при ударе", 1, 40, 1, "", () -> d.pCntAtk, v -> d.pCntAtk = v));
        l.add(new Slider("Кол-во при броске", 1, 40, 1, "", () -> d.pCntThrow, v -> d.pCntThrow = v));
        l.add(new Slider("Кол-во при бездействии", 1, 10, 1, "", () -> d.pCntIdle, v -> d.pCntIdle = v));
        l.add(new Slider("Радиус бездействия", 1, 10, 1, " бл", () -> d.pIdleR, v -> d.pIdleR = v));
        l.add(new Toggle("Вращение", () -> d.pRot, v -> d.pRot = v));
        l.add(new Toggle("Свечение", () -> d.pGlow, v -> d.pGlow = v));
        l.add(new Cycle("Тотем: цвет", () -> new String[]{"Стандарт", "Клиент", "Свой"}[d.tCol], () -> d.tCol = (d.tCol + 1) % 3));
        l.add(new Slider("Тотем: оттенок", 0, 360, 10, "°", () -> d.tHue, v -> d.tHue = v));
        l.add(new Slider("Тотем: количество", 5, 120, 5, "", () -> d.tCnt, v -> d.tCnt = v));
        l.add(new Slider("Тотем: размер", 30, 300, 10, "%", () -> d.tSize, v -> d.tSize = v));
        l.add(new Slider("Тотем: скорость", 20, 300, 10, "%", () -> d.tSpeed, v -> d.tSpeed = v));
        l.add(new Slider("Тотем: время жизни", 30, 300, 10, "%", () -> d.tLife, v -> d.tLife = v));
        l.add(new Toggle("Тотем: физика и отскок", () -> d.tPhys, v -> d.tPhys = v));
        l.add(new Toggle("Тотем: 3D-вращение", () -> d.t3d, v -> d.t3d = v));
        return l;
    }

    private List<Item> pSwing() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("swingOn", "Скорость взмаха"));
        l.add(new Slider("Скорость", 25, 300, 25, "%", () -> d.swingSpeed, v -> d.swingSpeed = v));
        return l;
    }

    private List<Item> pVm() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(new Cycle("Поза руки", () -> new String[]{"Обычная", "Катана", "Блок мечом", "Низкая", "Высокая", "Боком", "Перевёрнутая"}[d.vmPose], () -> d.vmPose = (d.vmPose + 1) % 7));
        l.add(feat("vmOn", "Положение предмета в руке"));
        l.add(new Slider("Вправо / влево", -50, 50, 5, "", () -> d.vmX, v -> d.vmX = v));
        l.add(new Slider("Вверх / вниз", -50, 50, 5, "", () -> d.vmY, v -> d.vmY = v));
        l.add(new Slider("Вперёд / назад", -50, 50, 5, "", () -> d.vmZ, v -> d.vmZ = v));
        return l;
    }

    private List<Item> pItemSize() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("itemResize", "Размер предмета в руке"));
        l.add(new Slider("Размер", 20, 200, 10, "%", () -> d.itemScale, v -> d.itemScale = v));
        return l;
    }

    private List<Item> pFog() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("fogOn", "Туман"));
        l.add(new Slider("Дальность тумана", 20, 300, 10, "%", () -> d.fogPct, v -> d.fogPct = v));
        l.add(new Toggle("Свой цвет тумана", () -> d.fogTint, v -> d.fogTint = v));
        l.add(new Slider("Оттенок", 0, 360, 10, "°", () -> d.fogHue, v -> d.fogHue = v));
        return l;
    }

    private List<Item> pSky() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("skyOn", "Своё небо"));
        l.add(new Slider("Оттенок неба", 0, 360, 10, "°", () -> d.skyHue, v -> d.skyHue = v));
        l.add(new Toggle("Скрыть солнце, луну и звёзды", () -> d.skyHide, v -> d.skyHide = v));
        return l;
    }

    private List<Item> pStretch() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("stretchOn", "Растяжение экрана"));
        l.add(new Slider("Растяжение", 50, 200, 5, "%", () -> d.stretchPct, v -> d.stretchPct = v));
        return l;
    }

    // ======================================================= содержимое панелей настроек

    private List<Item> pNeuroAura() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(new Section("Neuro targeting"));
        l.add(new Hint("Адаптивный прогноз движения цели на основе обучаемой модели"));
        l.add(new Cycle("Режим", () -> Aim.KA_MODES[d.kaMode], () -> {
            d.kaMode = (d.kaMode + 1) % Aim.KA_MODES.length;
            Aim.applyKaPreset();
            rebuildPanel();
        }));
        l.add(new Slider("Дальность", 2, 6, 1, " блоков", () -> d.kaRange, v -> d.kaRange = v));
        l.add(new Slider("Угол обзора", 30, 360, 15, "°", () -> d.kaFov, v -> d.kaFov = v));
        l.add(new Cycle("Приоритет", () -> new String[]{"Дистанция", "Здоровье", "Угол"}[d.kaPrio], () -> d.kaPrio = (d.kaPrio + 1) % 3));
        l.add(new Section("Цели"));
        l.add(new Toggle("Игроки", () -> d.kaPlayers, v -> d.kaPlayers = v));
        l.add(new Toggle("Враждебные мобы", () -> d.kaHostile, v -> d.kaHostile = v));
        l.add(new Toggle("Животные", () -> d.kaAnimals, v -> d.kaAnimals = v));
        l.add(new Section("Поведение"));
        l.add(new Toggle("Удары через стены", () -> d.kaWalls, v -> d.kaWalls = v));
        l.add(new Toggle("Поворот к цели", () -> d.kaRotate, v -> d.kaRotate = v));
        l.add(new Toggle("Пропускать блокирующих щитом", () -> d.skipShield, v -> d.skipShield = v));
        return l;
    }

    private List<Item> pHud() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(new Section("Показывать"));
        l.add(feat("fps", "FPS"));
        l.add(feat("cps", "CPS"));
        l.add(feat("ping", "Пинг"));
        l.add(feat("coords", "Координаты"));
        l.add(feat("keys", "Клавиши (WASD / мышь)"));
        l.add(feat("armor", "Броня и прочность"));
        l.add(new Cycle("Положение HUD", () -> CORNERS[d.hudCorner], () -> d.hudCorner = (d.hudCorner + 1) % 4));
        return l;
    }

    private List<Item> pPredict() {
        List<Item> l = new ArrayList<>();
        l.add(feat("predict", "Траектории и точка падения"));
        l.add(feat("predictFlying", "Чужие жемчуга и стрелы"));
        return l;
    }

    private List<Item> pArmor() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("armorOver", "Прочность над игроками"));
        l.add(feat("armorWarn", "Предупреждение о поломке"));
        l.add(new Slider("Порог предупреждения", 5, 50, 5, "%", () -> d.armorWarnPct, v -> d.armorWarnPct = v));
        return l;
    }

    private List<Item> pDmg() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("damageNumbers", "Показывать цифры урона"));
        l.add(new Slider("Размер цифр", 50, 250, 10, "%", () -> d.dmgScale, v -> d.dmgScale = v));
        return l;
    }

    private List<Item> pBlood() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("blood", "Кровь при ударах"));
        l.add(new Slider("Количество", 25, 300, 25, "%", () -> d.bloodAmount, v -> d.bloodAmount = v));
        return l;
    }

    private List<Item> pTgt() {
        Cfg.Data d = Cfg.D;
        int m = d.tgtMode;
        List<Item> l = new ArrayList<>();
        l.add(feat("tgtEsp", "Включить Target ESP"));
        l.add(new Cycle("Режим", () -> TargetEsp.MODES[d.tgtMode], () -> { d.tgtMode = (d.tgtMode + 1) % TargetEsp.MODES.length; rebuildPanel(); }));
        if (m == 0) l.add(new Cycle("Скин маркера", () -> TargetEsp.SKINS[d.tgtSkin], () -> d.tgtSkin = (d.tgtSkin + 1) % TargetEsp.SKINS.length));
        l.add(new Slider("Размер", 40, 250, 10, "%", () -> d.tgtSize, v -> d.tgtSize = v));
        l.add(new Slider("Цвет (оттенок)", 0, 360, 10, "°", () -> d.tgtHue, v -> d.tgtHue = v));
        l.add(new Slider("Скорость", 30, 300, 10, "%", () -> d.tgtSpeed, v -> d.tgtSpeed = v));
        if (m != 0 && m != 5 && m != 10) l.add(new Slider("Количество", 1, 24, 1, "", () -> d.tgtCount, v -> d.tgtCount = v));
        l.add(new Toggle("Свечение", () -> d.tgtGlow, v -> d.tgtGlow = v));
        if (m == 9) l.add(new Toggle("Вспышка экрана", () -> d.tgtLFlash, v -> d.tgtLFlash = v));
        l.add(feat("tgtFlash", "Красная вспышка при ударе"));
        l.add(feat("tgtInfo", "Карточка цели (ник, HP)"));
        return l;
    }

    private List<Item> pAmb() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("ambOn", "Включить Ambience"));
        l.add(new Cycle("Погода", () -> VisualFx.WEATHER[d.ambWeather], () -> d.ambWeather = (d.ambWeather + 1) % 4));
        l.add(feat("ambTimeLock", "Зафиксировать время"));
        l.add(new Slider("Время суток", 0, 24000, 500, "", () -> d.ambTime, v -> d.ambTime = v));
        l.add(new Cycle("Тонировка", () -> VisualFx.TINT[d.ambTint], () -> d.ambTint = (d.ambTint + 1) % 8));
        l.add(feat("ambRain", "Дождь на экране"));
        l.add(new Slider("Плотность дождя", 20, 300, 20, "%", () -> d.rainDensity, v -> d.rainDensity = v));
        return l;
    }

    private List<Item> pJc() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("jumpCircles", "Включить Jump Circles"));
        l.add(new Cycle("Вид", () -> CombatFx.JC_MODES[d.jcMode], () -> d.jcMode = (d.jcMode + 1) % CombatFx.JC_MODES.length));
        l.add(new Cycle("Цвет", () -> CombatFx.JC_COLORS[d.jcColor], () -> d.jcColor = (d.jcColor + 1) % CombatFx.JC_COLORS.length));
        l.add(new Slider("Размер", 50, 220, 10, "%", () -> d.jcSize, v -> d.jcSize = v));
        return l;
    }

    private List<Item> pKill() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("killFx", "Включить Kill Effects"));
        l.add(new Cycle("Эффект", () -> VisualFx.KILL[d.killMode], () -> d.killMode = (d.killMode + 1) % VisualFx.KILL.length));
        l.add(new Toggle("FPV: камера от дрона", () -> d.killCam, v -> d.killCam = v));
        l.add(new Slider("Автобус, длит.", 6, 14, 1, " c", () -> d.killBusDur, v -> d.killBusDur = v));
        l.add(new Slider("FPV, длит.", 3, 8, 1, " c", () -> d.killFpvDur, v -> d.killFpvDur = v));
        l.add(new Hint("Срабатывает, если цель убита"));
        l.add(new Hint("(нужен включённый Target ESP)"));
        return l;
    }

    private List<Item> pHitFx() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("hitFx", "Частицы при ударе"));
        l.add(new Cycle("Вид", () -> CombatFx.HIT_MODES[d.hitMode], () -> d.hitMode = (d.hitMode + 1) % 4));
        return l;
    }

    private List<Item> pHitm() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("hitmarker", "Hitmarker"));
        l.add(new Cycle("Звук", () -> CombatFx.SOUNDS[d.hitSound], () -> d.hitSound = (d.hitSound + 1) % 5));
        return l;
    }

    private List<Item> pZoom() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("zoomOn", "Zoom (удерживай C)"));
        l.add(new Slider("Сила", 2, 12, 1, "x", () -> d.zoomFactor, v -> d.zoomFactor = v));
        return l;
    }

    private List<Item> pCd() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("cdOn", "Cooldowns (зелье лечения)"));
        l.add(new Slider("Размер", 50, 200, 10, "%", () -> d.cdScale, v -> d.cdScale = v));
        return l;
    }

    private List<Item> pDist() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(new Slider("Дальность (0 — всё)", 0, 256, 16, "", () -> d.optDist, v -> d.optDist = v));
        return l;
    }

    private List<Item> pTheme() {
        Cfg.Data d = Cfg.D;
        int[] acc = {0x5B8CFF, 0x45D0FF, 0x37E0A8, 0xB78CFF, 0xFF7AC8, 0xFF6B6B, 0xFFB454, 0xF2F4FA};
        int[] tint = {0x101A2E, 0x0B0E16, 0x1B1230, 0x0E2420, 0x2A1418, 0x2B2F3A};
        List<Item> l = new ArrayList<>();
        l.add(new Section("Акцент"));
        l.add(new Swatches("Цвета", acc, () -> d.accent, v -> d.accent = 0xFF000000 | v));
        l.add(new HueBar());
        l.add(new Section("Liquid Glass"));
        l.add(new Swatches("Тон стекла", tint, () -> d.glass, v -> d.glass = v));
        l.add(new Slider("Прозрачность", 30, 98, 2, "%", () -> d.glassPct, v -> d.glassPct = v));
        return l;
    }

    // ----- метки (waypoints)

    private void wpEnter() {
        if (!wpX.text.isBlank() && !wpY.text.isBlank() && !wpZ.text.isBlank()) addCoords(); else addHere();
    }

    private void wpAdded() { wpName.text = ""; rebuildPanel(); scrollP = 1 << 20; }

    private void addHere() {
        if (Waypoints.addHere(MinecraftClient.getInstance(), wpName.text) != null) wpAdded();
    }

    private void addLook() {
        if (Waypoints.addLook(MinecraftClient.getInstance(), wpName.text) != null) wpAdded();
        else Notif.push("Наведись на блок", false);
    }

    private void addCoords() {
        try {
            int x = (int) Math.floor(Double.parseDouble(wpX.text.trim().replace(',', '.')));
            int y = (int) Math.floor(Double.parseDouble(wpY.text.trim().replace(',', '.')));
            int z = (int) Math.floor(Double.parseDouble(wpZ.text.trim().replace(',', '.')));
            Waypoints.add(MinecraftClient.getInstance(), wpName.text, new BlockPos(x, y, z));
            wpAdded();
        } catch (NumberFormatException e) {
            Notif.push("Неверные координаты", false);
        }
    }

    private void fillMine() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        wpX.text = String.valueOf(mc.player.getBlockX());
        wpY.text = String.valueOf(mc.player.getBlockY());
        wpZ.text = String.valueOf(mc.player.getBlockZ());
    }

    private List<Item> pWp() {
        Cfg.Data d = Cfg.D;
        List<Item> l = new ArrayList<>();
        l.add(feat("wpEnabled", "Показывать метки"));
        l.add(feat("wpDeath", "Метка смерти"));
        l.add(new Slider("Дальность (0 — без лимита)", 0, 2000, 50, "", () -> d.wpMaxDist, v -> d.wpMaxDist = v));
        l.add(new Section("Новая метка"));
        l.add(wpName);
        l.add(wpX);
        l.add(wpY);
        l.add(wpZ);
        l.add(new ButtonRow("Взять мои", this::fillMine, "+ По координатам", this::addCoords));
        l.add(new ButtonRow("+ Здесь", this::addHere, "+ По взгляду", this::addLook));
        int n = Waypoints.list().size();
        l.add(new Section("Метки (" + n + ")"));
        for (Cfg.WP wp : new ArrayList<>(Waypoints.list())) l.add(new WpRow(wp));
        if (n == 0) l.add(new Hint("Пока пусто"));
        return l;
    }

    private final class WpRow extends Item {
        final Cfg.WP wp;
        WpRow(Cfg.WP wp) { this.wp = wp; h = 26; }

        void draw(DrawContext c, int mx, int my) {
            hover(c, mx, my);
            int col = 0xFF000000 | wp.color;
            Gfx.disc(c, x + 5, y + 8, 4, wp.visible ? col : Gfx.withAlpha(col, 70));
            String name = wp.name;
            while (name.length() > 3 && Gfx.tw(name) > w - 52) name = name.substring(0, name.length() - 1);
            Gfx.text(c, name, x + 14, y + 4, wp.visible ? Gfx.TEXT : Gfx.DIM);
            MinecraftClient mc = MinecraftClient.getInstance();
            String sub = wp.x + " " + wp.y + " " + wp.z;
            if (mc.player != null && wp.dim.equals(Waypoints.dim(mc)))
                sub += "  ·  " + Waypoints.distText(Math.sqrt(mc.player.getEntityPos().squaredDistanceTo(wp.x + .5, wp.y + .5, wp.z + .5)));
            else sub += "  ·  " + (wp.dim.endsWith("nether") ? "Незер" : wp.dim.endsWith("end") ? "Энд" : "др. мир");
            Gfx.text(c, sub, x + 14, y + 15, 0x66FFFFFF);
            int ex = x + w - 24;
            if (wp.visible) Gfx.round(c, ex, y + 4, 9, 6, 3, Gfx.withAlpha(Cfg.D.accent, 230));
            else Gfx.ring(c, ex, y + 4, 9, 6, 3, 0x66FFFFFF);
            Gfx.text(c, "x", x + w - 8, y + 4, 0xFFFF8A8A);
        }

        boolean click(int mx, int my) {
            if (mx < x + 11) {
                int i = 0;
                for (int k = 0; k < Waypoints.PALETTE.length; k++) if (Waypoints.PALETTE[k] == wp.color) i = k;
                wp.color = Waypoints.PALETTE[(i + 1) % Waypoints.PALETTE.length];
            } else if (mx >= x + w - 12) {
                Waypoints.list().remove(wp);
                rebuildPanel();
            } else if (mx >= x + w - 28) {
                wp.visible = !wp.visible;
            } else {
                wpName.text = wp.name;
                wpX.text = String.valueOf(wp.x);
                wpY.text = String.valueOf(wp.y);
                wpZ.text = String.valueOf(wp.z);
            }
            return false;
        }
    }

    private static final class Hint extends Item {
        final String t;
        Hint(String t) { this.t = t; h = 14; }
        void draw(DrawContext c, int mx, int my) { Gfx.text(c, t, x, y + 3, 0x66FFFFFF); }
    }

    private void rebuildPanel() {
        pItems = panel == null ? new ArrayList<>() : panel.build().get();
    }

    private void openPanel(PanelDef def) {
        if (panel != null && panel.key().equals(def.key())) { closePanel(); return; }
        panel = def;
        scrollP = 0;
        TextBox.focused = null;
        rebuildPanel();
    }

    private void closePanel() { panel = null; TextBox.focused = null; }

    // ======================================================= геометрия

    private static float ease(float a) { return 1f - (1f - a) * (1f - a) * (1f - a); }

    private int vy0() { return py + 52; }
    private int vy1() { return py + ph - 22; }
    private int contentX() { return px + 132; }
    private int cw() { return (pw - 148 - 3) / 2; }
    private int rows() { return (plates.size() + 1) / 2; }
    private int maxScrollMain() { return Math.max(0, rows() * 25 - (vy1() - vy0())); }

    private void layoutPlates() {
        int cw = cw();
        for (int i = 0; i < plates.size(); i++) {
            Plate p = plates.get(i);
            p.x = contentX() + (i % 2) * (cw + 3);
            p.y = vy0() + (i / 2) * 25 - scrollMain;
            p.w = cw;
            p.h = 24;
        }
    }

    private int contentH(List<Item> list) {
        int h = 40;
        for (Item it : list) h += it.h + 2;
        return h + 8;
    }

    private void relayout() {
        int gap = 6;
        boolean open = panel != null;
        dw = PW;
        overlay = false;
        if (open && pw + gap + dw > width - 8) {
            dw = width - 8 - pw - gap;
            if (dw < 150) { overlay = true; dw = pw; }
        }
        float e = ease(panelA);
        if (overlay) px = (width - pw) / 2;
        else px = Math.round((width - (pw + e * (dw + gap))) / 2f);
        layoutPlates();
    }

    private boolean overlayShown() { return overlay && panelA > 0.02f; }

    private int[] box() {
        if (overlay) return new int[]{px, py, pw, ph};
        int dh = Math.min(height - 12, Math.max(80, contentH(pItems)));
        int dy = Math.max(6, py + ph / 2 - dh / 2);
        if (dy + dh > height - 6) dy = height - 6 - dh;
        return new int[]{px + pw + 6, dy, dw, dh};
    }

    private int maxScrollP(int[] b) {
        return Math.max(0, contentH(pItems) - 40 - 8 - (b[3] - 36 - 8));
    }

    private void placePanel(int[] b, int scroll) {
        int y = b[1] + 32 - scroll;
        for (Item it : pItems) {
            it.x = b[0] + 12;
            it.w = b[2] - 24;
            it.y = y;
            y += it.h + 2;
        }
    }

    // ======================================================= рисование

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastNs) / 1e9f);
        lastNs = now;
        frameDt = dt;
        float target = panel != null ? 1f : 0f;
        panelA += (target - panelA) * Math.min(1f, dt * 10f);
        if (Math.abs(panelA - target) < 0.004f) panelA = target;
        relayout();

        openA = Math.min(1f, openA + dt * 3.4f);
        float oe = ease(openA);
        c.fill(0, 0, width, height, ((int) (0x70 * oe) << 24) | 0x020306);
        float sc = 0.95f + 0.05f * oe, cxp = width / 2f, cyp = height / 2f + (1f - oe) * 8f;
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(cxp, cyp);
        c.getMatrices().scale(sc, sc);
        c.getMatrices().translate(-width / 2f, -height / 2f);
        if (overlayShown() && panelA > 0.98f) c.fill(0, 0, width, height, 0x5A050810);
        else super.render(c, mx, my, delta);
        if (panelA > 0.01f && panel != null || panelA > 0.01f) drawPanel(c, mx, my);
        c.getMatrices().popMatrix();
    }

    private int tabX(int i) {
        return px + 12;
    }

    private int themeX() { String s = "Тема"; return px + pw - 16 - (Gfx.tw(s) + 18); }

    @Override
    protected void header(DrawContext c, int mx, int my) {
        int acc = Cfg.D.accent;
        Gfx.round(c, px + 16, py + 13, 8, 8, 4, acc);
        Gfx.shadow(c, "UNTILITS", px + 30, py + 11, 0xFFFFFFFF);
        Gfx.text(c, "MODULES", px + 30, py + 22, 0x66FFFFFF);

        // Отдельная навигационная колонка в стиле присланного Panel GUI.
        int sideX = px + 8, sideY = py + 46, sideW = 112, sideH = ph - 68;
        Gfx.round(c, sideX, sideY, sideW, sideH, 9, 0x17101018);
        if (shownTab != tab) { shownTab = tab; tabT = 0f; }
        tabT = Math.min(1f, tabT + frameDt * 3.2f);
        float wantY = sideY + 7 + tab * 29;
        if (selY < 0) selY = wantY;
        selY += (wantY - selY) * Math.min(1f, frameDt * 14f);
        Gfx.round(c, sideX + 6, Math.round(selY), sideW - 12, 23, 7, Gfx.withAlpha(acc, 68));
        Gfx.round(c, sideX + 6, Math.round(selY) + 5, 2, 13, 1, acc);
        for (int i = 0; i < TABS.length; i++) {
            int by = sideY + 7 + i * 29;
            boolean sel = i == tab;
            boolean hov = mx >= sideX + 6 && mx < sideX + sideW - 6 && my >= by && my < by + 25;
            if (!sel) Gfx.round(c, sideX + 6, by, sideW - 12, 23, 7, hov ? 0x20FFFFFF : 0x08000000);
            Gfx.text(c, TABS[i], sideX + 12, by + 8, sel ? 0xFFFFFFFF : Gfx.DIM);
        }

        // Тема вынесена в компактную кнопку шапки.
        int tx = themeX(), tw = Gfx.tw("Тема") + 18;
        boolean themeOpen = panel != null && panel.key().equals("theme");
        boolean th = mx >= tx && mx < tx + tw && my >= py + 8 && my < py + 24;
        Gfx.round(c, tx, py + 9, tw, 15, 7, themeOpen ? Gfx.withAlpha(acc, 210) : (th ? 0x2AFFFFFF : 0x16FFFFFF));
        Gfx.text(c, "Тема", tx + 9, py + 13, themeOpen ? 0xFFFFFFFF : Gfx.DIM);

        long enabled = plates.stream().filter(p -> p.get.getAsBoolean()).count();
        String count = enabled + " ACTIVE";
        Gfx.text(c, count, contentX(), py + 39, Gfx.withAlpha(acc, 235));

        c.enableScissor(contentX() - 3, vy0() - 2, px + pw - 5, vy1() + 2);
        int pi = 0;
        for (Plate p : plates) {
            if (p.y + p.h > vy0() - 2 && p.y < vy1() + 2) {
                float e = ease(Math.max(0f, Math.min(1f, tabT * 1.8f - pi * 0.06f)));
                float dx = (1f - e) * 14f;
                c.getMatrices().pushMatrix();
                c.getMatrices().translate(dx, 0f);
                p.draw(c, mx, my);
                c.getMatrices().popMatrix();
                pi++;
            }
        }
        c.disableScissor();
        int ms = maxScrollMain();
        if (ms > 0) {
            int trackH = vy1() - vy0();
            int thh = Math.max(14, trackH * trackH / (trackH + ms));
            int ty = vy0() + (trackH - thh) * scrollMain / ms;
            Gfx.round(c, px + pw - 9, ty, 3, thh, 1, 0x55FFFFFF);
        }
        String hint = bindingId != null ? "Нажми клавишу…  (Esc — отмена, Backspace — снять)" : "CLICK — TOGGLE     RIGHT CLICK — SETTINGS     MIDDLE — BIND";
        Gfx.text(c, hint, contentX(), py + ph - 14, bindingId != null ? Gfx.withAlpha(acc, 255) : 0x55FFFFFF);
        int cx = px + pw - 11, cy = py + ph - 11;
        boolean near = Math.abs(mx - cx) <= 6 && Math.abs(my - cy) <= 6;
        if (!Unhook.active) { Gfx.round(c, cx - 4, cy - 4, 8, 8, 2, near ? 0x66FFFFFF : 0x2CFFFFFF); Gfx.ring(c, cx - 4, cy - 4, 8, 8, 2, near ? 0xAAFFFFFF : 0x40FFFFFF); }
    }

    private void drawPanel(DrawContext c, int mx, int my) {
        PanelDef def = panel;
        if (def == null && pItems.isEmpty()) return;
        float anim = ease(panelA);
        int[] b = box();
        int off = overlay ? Math.round((1f - anim) * b[2]) : 0;
        int bx = b[0] + off;
        int[] bb = {bx, b[1], b[2], b[3]};
        Gfx.glass(c, bx, b[1], b[2], b[3], 12, true);
        Gfx.round(c, bx + 12, b[1] + 12, 6, 6, 3, Cfg.D.accent);
        String title = def != null ? def.title() : "";
        Gfx.shadow(c, title, bx + 24, b[1] + 11, 0xFFFFFFFF);
        int cx = bx + b[2] - 22, cy = b[1] + 8;
        boolean hov = mx >= cx && mx < cx + 14 && my >= cy && my < cy + 14;
        Gfx.round(c, cx, cy, 14, 14, 7, hov ? 0x44FFFFFF : 0x20FFFFFF);
        Gfx.text(c, "x", cx + 4, cy + 3, 0xFFFFFFFF);
        int ms = maxScrollP(b);
        scrollP = Cfg.clamp(scrollP, 0, ms);
        placePanel(bb, scrollP);
        c.enableScissor(Math.max(0, bx), b[1] + 30, Math.min(width, bx + b[2]), b[1] + b[3] - 4);
        for (Item it : pItems) if (it.y + it.h > b[1] + 28 && it.y < b[1] + b[3]) it.draw(c, mx, my);
        c.disableScissor();
        if (ms > 0) {
            int trackH = b[3] - 40;
            int th = Math.max(12, trackH * trackH / (trackH + ms));
            int ty = b[1] + 32 + (trackH - th) * scrollP / ms;
            Gfx.round(c, bx + b[2] - 5, ty, 2, th, 1, 0x55FFFFFF);
        }
    }

    // ======================================================= ввод

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        int mx = (int) click.x(), my = (int) click.y();
        int b = click.button();
        boolean ovl = overlayShown();
        boolean wasBinding = bindingId != null;
        bindingId = null;

        if (panel != null && panelA > 0.5f) {
            int[] bx = box();
            if (b == 0 && mx >= bx[0] + bx[2] - 22 && mx < bx[0] + bx[2] - 8 && my >= bx[1] + 8 && my < bx[1] + 22) { closePanel(); return true; }
            if (mx >= bx[0] && mx < bx[0] + bx[2] && my >= bx[1] && my < bx[1] + bx[3]) {
                TextBox.focused = null;
                if (my >= bx[1] + 30 && my < bx[1] + bx[3] - 4) {
                    placePanel(bx, scrollP);
                    clickItems(pItems, mx, my, b);
                }
                return true;
            }
        }
        if (ovl) return true;

        if (b == 0) {
            int tx = themeX(), tw = Gfx.tw("Тема") + 18;
            if (mx >= tx && mx < tx + tw && my >= py + 8 && my < py + 24) { openPanel(def("theme", "Тема", this::pTheme)); return true; }
            int sideX = px + 10, sideY = py + 48;
            if (mx >= sideX + 6 && mx < sideX + 132) {
                for (int i = 0; i < TABS.length; i++) {
                    int by = sideY + 7 + i * 29;
                    if (my >= by && my < by + 25) {
                        tab = i;
                        scrollMain = 0;
                        buildPlates();
                        return true;
                    }
                }
            }
            int cx = px + pw - 11, cy = py + ph - 11;
            if (!Unhook.active && Math.abs(mx - cx) <= 7 && Math.abs(my - cy) <= 7) { client.setScreen(new PasswordScreen()); return true; }
        }
        if (mx >= contentX() - 2 && my >= vy0() && my < vy1()) {
            for (Plate p : plates) {
                if (!p.hit(mx, my)) continue;
                TextBox.focused = null;
                if (b == 0) {
                    p.set.accept(!p.get.getAsBoolean());
                    Cfg.save();
                } else if (b == 1) {
                    openPanel(p.def != null ? p.def : generic(p));
                } else if (b == 2) {
                    if (p.id != null) bindingId = p.id;
                }
                return true;
            }
        }
        TextBox.focused = null;
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE && bindingId == null && TextBox.focused == null && panel != null) {
            closePanel();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hx, double vy) {
        int step = vy < 0 ? 22 : -22;
        if (panel != null) {
            int[] b = box();
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                scrollP = Cfg.clamp(scrollP + step, 0, maxScrollP(b));
                return true;
            }
        }
        if (!overlayShown() && my >= vy0() && my < vy1()) {
            scrollMain = Cfg.clamp(scrollMain + step, 0, maxScrollMain());
            return true;
        }
        return super.mouseScrolled(mx, my, hx, vy);
    }
}
