using System.Collections.ObjectModel;
using System.IO;
using System.Net.Http;
using System.Text;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.Wpf;

namespace UntilitsLauncher;

public sealed class ChatMsg
{
    public string Text { get; set; }
    public bool User { get; set; }
    public Brush Bg => User ? new SolidColorBrush(Color.FromArgb(0x55, 0x1E, 0x9B, 0xFF)) : new SolidColorBrush(Color.FromArgb(0x22, 255, 255, 255));
    public HorizontalAlignment Align => User ? HorizontalAlignment.Right : HorizontalAlignment.Left;
    public Thickness Pad => User ? new Thickness(60, 0, 0, 8) : new Thickness(0, 0, 60, 8);
}

public partial class MainWindow
{
    static readonly HttpClient http = new() { Timeout = TimeSpan.FromSeconds(120) };
    readonly ObservableCollection<ChatMsg> chat = new();
    readonly List<(string role, string text)> history = new();
    CoreWebView2Environment wvEnv;
    WebView2 doomWv, gdzWv, atlasWv, gameWv;
    string tool;
    bool aiInit;
    string gdzSubject = "algebra";

    // ---------- меню ----------
    void Dots_Click(object sender, RoutedEventArgs e)
    {
        ToolsPopup.IsOpen = !ToolsPopup.IsOpen;
        if (ToolsPopup.IsOpen) Animations.PopIn(ToolsMenu, MenuScale);
    }

    void Tool_Click(object sender, RoutedEventArgs e)
    {
        ToolsPopup.IsOpen = false;
        OpenTool((string)((FrameworkElement)sender).Tag);
    }

    void OpenTool(string t)
    {
        tool = t;
        foreach (var g in new FrameworkElement[] { DoomHost, LightView, AiView, GdzView, AtlasHost, TheoryView, GameHost }) g.Visibility = Visibility.Collapsed;
        Overlay.Visibility = Visibility.Visible;
        Animations.Fade(Overlay, 250);
        switch (t)
        {
            case "Doom": OvTitle.Text = "Doom"; DoomHost.Visibility = Visibility.Visible; _ = StartDoom(); break;
            case "Light": OvTitle.Text = "Фонарик"; LightView.Visibility = Visibility.Visible; LightStart(); break;
            case "Ai": OvTitle.Text = "ИИ помощник"; AiView.Visibility = Visibility.Visible; InitAi(); break;
            case "Atlas": OvTitle.Text = "Атлас 7 класс"; AtlasHost.Visibility = Visibility.Visible; _ = StartAtlas(); break;
            case "Theory": OvTitle.Text = "Теоремы · 7 класс"; TheoryView.Visibility = Visibility.Visible; InitTheory(); break;
            case "Game": OvTitle.Text = "Зацепер"; GameHost.Visibility = Visibility.Visible; _ = StartGame(); break;
            case "Gdz": OvTitle.Text = "ГДЗ · reshutka.ru"; GdzView.Visibility = Visibility.Visible; _ = StartGdz(); break;
        }
    }

    void OverlayClose_Click(object sender, RoutedEventArgs e) => CloseOverlay();

    void CloseOverlay()
    {
        Overlay.Visibility = Visibility.Collapsed;
        // остановить звук Doom
        try { if (doomWv?.CoreWebView2 != null) doomWv.CoreWebView2.Navigate("about:blank"); } catch { }
        try { if (gdzWv?.CoreWebView2 != null && tool != "Gdz") gdzWv.CoreWebView2.Navigate("about:blank"); } catch { }
        try { if (atlasWv?.CoreWebView2 != null) atlasWv.CoreWebView2.Navigate("about:blank"); } catch { }
        try { if (gameWv?.CoreWebView2 != null) gameWv.CoreWebView2.Navigate("about:blank"); } catch { }
        LightStop();
        tool = null;
    }

    // ---------- WebView2 ----------
    async Task<WebView2> MakeWebView(Grid host)
    {
        try
        {
            wvEnv ??= await CoreWebView2Environment.CreateAsync(null,
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "UntilitsLauncher", "wv2"));
            var wv = new WebView2 { DefaultBackgroundColor = System.Drawing.Color.Black };
            host.Children.Clear();
            host.Children.Add(wv);
            await wv.EnsureCoreWebView2Async(wvEnv);
            return wv;
        }
        catch (Exception ex)
        {
            host.Children.Clear();
            host.Children.Add(new TextBlock
            {
                Text = "Не удалось запустить встроенный браузер (WebView2).\n" +
                       "Установи «Microsoft Edge WebView2 Runtime» с сайта microsoft.com (на Windows 10/11 он обычно уже есть) и открой раздел снова.\n\n" + ex.Message,
                Foreground = (Brush)FindResource("Muted"), TextWrapping = TextWrapping.Wrap, FontSize = 14,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = Center()
            });
            return null;
        }
    }
    static VerticalAlignment Center() => VerticalAlignment.Center;

    async Task StartDoom()
    {
        if (doomWv?.CoreWebView2 == null) doomWv = await MakeWebView(DoomHost);
        if (doomWv?.CoreWebView2 != null && tool == "Doom") doomWv.CoreWebView2.Navigate("https://dos.zone/doom-dec-1993/");
    }

    // ---------- ГДЗ ----------
    static readonly Dictionary<string, string> Gdz = new()
    {
        ["algebra7"] = "https://reshutka.ru/7-klass/algebra/", ["algebra8"] = "https://reshutka.ru/8klass/algebra/", ["algebra9"] = "https://reshutka.ru/9klass/algebra/",
        ["geom7"] = "https://reshutka.ru/7-klass/geometriya/", ["geom8"] = "https://reshutka.ru/8klass/geometriya/", ["geom9"] = "https://reshutka.ru/9klass/geometriya/",
        ["rus5"] = "https://reshutka.ru/5-klass/russkiy/", ["rus6"] = "https://reshutka.ru/6class/russkiy-yazyik/", ["rus7"] = "https://reshutka.ru/7-klass/russkiy/",
        ["rus8"] = "https://reshutka.ru/8klass/russkiy/", ["rus9"] = "https://reshutka.ru/9klass/russkiy/",
    };
    static readonly Dictionary<string, string> ClassPage = new()
    {
        ["5"] = "https://reshutka.ru/5-klass/", ["6"] = "https://reshutka.ru/6class/", ["7"] = "https://reshutka.ru/7-klass/", ["8"] = "https://reshutka.ru/8klass/",
        ["9"] = "https://reshutka.ru/9klass/", ["10"] = "https://reshutka.ru/10klass/", ["11"] = "https://reshutka.ru/11klass/",
    };

    string GdzUrl()
    {
        var cls = (GdzClass.SelectedItem as ComboBoxItem)?.Content?.ToString() ?? "7";
        if (Gdz.TryGetValue(gdzSubject + cls, out var u)) return u;
        return ClassPage.TryGetValue(cls, out var c) ? c : "https://reshutka.ru/";
    }

    async Task StartGdz()
    {
        if (gdzWv?.CoreWebView2 == null) gdzWv = await MakeWebView(GdzHost);
        GdzGo();
    }

    void GdzGo()
    {
        if (gdzWv?.CoreWebView2 != null) gdzWv.CoreWebView2.Navigate(GdzUrl());
    }

    void Gdz_Subject_Click(object sender, RoutedEventArgs e)
    {
        gdzSubject = (string)((FrameworkElement)sender).Tag;
        GdzGo();
    }

    void Gdz_Class_Changed(object sender, SelectionChangedEventArgs e)
    {
        if (gdzWv?.CoreWebView2 != null) GdzGo();
    }

    // ---------- атлас ----------
    async Task StartAtlas()
    {
        if (atlasWv?.CoreWebView2 == null) atlasWv = await MakeWebView(AtlasHost);
        if (atlasWv?.CoreWebView2 != null && tool == "Atlas")
            atlasWv.CoreWebView2.Navigate("https://yandex.ru/search/?text=" + Uri.EscapeDataString("атлас 7 класс география читать онлайн"));
    }

    // ---------- игра ----------
    async Task StartGame()
    {
        gameWv = await MakeWebView(GameHost);
        if (gameWv?.CoreWebView2 == null || tool != "Game") return;
        string html;
        using (var st = typeof(MainWindow).Assembly.GetManifestResourceStream("zatsep.html"))
        using (var rd = new StreamReader(st, Encoding.UTF8)) html = rd.ReadToEnd();
        gameWv.CoreWebView2.NavigationCompleted += async (_, _) =>
        {
            try { gameWv.Focus(); await gameWv.CoreWebView2.ExecuteScriptAsync("window.focus();document.getElementById('c')&&document.getElementById('c').focus()"); } catch { }
        };
        gameWv.CoreWebView2.NavigateToString(html);
        gameWv.Focus();
    }

    // ---------- теоремы ----------
    static readonly (string sec, string title, string text)[] Theory =
    {
        ("Геометрия 7 класс", "Смежные углы", "Сумма смежных углов равна 180°.\nСмежные углы имеют общую сторону, а две другие стороны — дополнительные лучи одной прямой."),
        ("Геометрия 7 класс", "Вертикальные углы", "Вертикальные углы равны.\nЕсли две прямые пересекаются, то образуются две пары равных вертикальных углов."),
        ("Геометрия 7 класс", "Первый признак равенства треугольников", "Если две стороны и угол между ними одного треугольника равны соответственно двум сторонам и углу между ними другого, то треугольники равны (по двум сторонам и углу между ними)."),
        ("Геометрия 7 класс", "Второй признак равенства треугольников", "Если сторона и два прилежащих к ней угла одного треугольника равны соответственно стороне и двум прилежащим к ней углам другого, то треугольники равны (по стороне и двум прилежащим углам)."),
        ("Геометрия 7 класс", "Третий признак равенства треугольников", "Если три стороны одного треугольника равны соответственно трём сторонам другого, то треугольники равны (по трём сторонам)."),
        ("Геометрия 7 класс", "Свойства равнобедренного треугольника", "В равнобедренном треугольнике углы при основании равны.\nОбратно: если два угла треугольника равны, то он равнобедренный."),
        ("Геометрия 7 класс", "Медиана, биссектриса и высота равнобедренного треугольника", "В равнобедренном треугольнике биссектриса, проведённая к основанию, является медианой и высотой."),
        ("Геометрия 7 класс", "Признаки параллельности прямых", "Две прямые параллельны, если при пересечении их секущей:\n1) накрест лежащие углы равны;\n2) соответственные углы равны;\n3) сумма односторонних углов равна 180°."),
        ("Геометрия 7 класс", "Свойства углов при параллельных прямых", "Если две параллельные прямые пересечены секущей, то:\n1) накрест лежащие углы равны;\n2) соответственные углы равны;\n3) сумма односторонних углов равна 180°."),
        ("Геометрия 7 класс", "Сумма углов треугольника", "Сумма углов треугольника равна 180°."),
        ("Геометрия 7 класс", "Внешний угол треугольника", "Внешний угол треугольника равен сумме двух внутренних углов, не смежных с ним.\nСледствие: он больше каждого из этих внутренних углов."),
        ("Геометрия 7 класс", "Неравенство треугольника", "Каждая сторона треугольника меньше суммы двух других его сторон: AB < AC + CB."),
        ("Геометрия 7 класс", "Соотношения между сторонами и углами треугольника", "В треугольнике против большей стороны лежит больший угол, и наоборот: против большего угла лежит большая сторона."),
        ("Геометрия 7 класс", "Свойства прямоугольного треугольника", "1) Сумма двух острых углов равна 90°.\n2) Катет, лежащий против угла 30°, равен половине гипотенузы.\n3) Если катет равен половине гипотенузы, то противолежащий ему угол равен 30°."),
        ("Геометрия 7 класс", "Признаки равенства прямоугольных треугольников", "Прямоугольные треугольники равны:\n1) по двум катетам;\n2) по катету и прилежащему острому углу;\n3) по гипотенузе и острому углу;\n4) по гипотенузе и катету."),
        ("Геометрия 7 класс", "Перпендикуляр и наклонная", "Перпендикуляр, проведённый из точки к прямой, меньше любой наклонной, проведённой из той же точки к этой прямой."),
        ("Алгебра 7 класс", "Квадрат суммы и квадрат разности", "(a + b)² = a² + 2ab + b²\n(a − b)² = a² − 2ab + b²"),
        ("Алгебра 7 класс", "Разность квадратов", "a² − b² = (a − b)(a + b)"),
        ("Алгебра 7 класс", "Куб суммы и куб разности", "(a + b)³ = a³ + 3a²b + 3ab² + b³\n(a − b)³ = a³ − 3a²b + 3ab² − b³"),
        ("Алгебра 7 класс", "Сумма и разность кубов", "a³ + b³ = (a + b)(a² − ab + b²)\na³ − b³ = (a − b)(a² + ab + b²)"),
        ("Алгебра 7 класс", "Свойства степеней с натуральным показателем", "aᵐ · aⁿ = aᵐ⁺ⁿ\naᵐ : aⁿ = aᵐ⁻ⁿ (a ≠ 0, m > n)\n(aᵐ)ⁿ = aᵐⁿ\n(ab)ⁿ = aⁿbⁿ\n(a/b)ⁿ = aⁿ/bⁿ (b ≠ 0)\na⁰ = 1 (a ≠ 0)"),
        ("Алгебра 7 класс", "Линейная функция y = kx + b", "Графиком является прямая.\nk — угловой коэффициент: при k > 0 функция возрастает, при k < 0 убывает, при k = 0 график параллелен оси Ox.\nb — ордината точки пересечения с осью Oy.\nПрямые y = k₁x + b₁ и y = k₂x + b₂ параллельны при k₁ = k₂, b₁ ≠ b₂."),
        ("Алгебра 7 класс", "Системы уравнений: способ подстановки", "1) Выразить одну переменную через другую из одного уравнения.\n2) Подставить выражение в другое уравнение.\n3) Решить полученное уравнение с одной переменной.\n4) Найти вторую переменную и записать ответ."),
        ("Алгебра 7 класс", "Системы уравнений: способ сложения", "1) Умножить уравнения на числа так, чтобы коэффициенты при одной из переменных стали противоположными.\n2) Сложить уравнения почленно.\n3) Решить уравнение с одной переменной.\n4) Подставить найденное значение и найти вторую переменную."),
        ("Алгебра 7 класс", "Одночлены и многочлены", "Одночлен — произведение чисел, переменных и их степеней.\nМногочлен — сумма одночленов.\nСтепень многочлена — наибольшая из степеней входящих в него одночленов (после приведения подобных).\nСложение и вычитание: раскрыть скобки и привести подобные слагаемые.\nУмножение многочлена на многочлен: каждый член первого умножить на каждый член второго и сложить результаты."),
        ("Алгебра 7 класс", "Разложение на множители", "Способы:\n1) вынесение общего множителя за скобки: ab + ac = a(b + c);\n2) способ группировки: ax + ay + bx + by = (a + b)(x + y);\n3) формулы сокращённого умножения (разность квадратов, квадрат суммы и разности, сумма и разность кубов)."),
    };

    bool theoryInit;

    void InitTheory()
    {
        if (!theoryInit) { theoryInit = true; BuildTheoryList(""); }
        TheorySearch.Focus();
    }

    void TheorySearch_Changed(object sender, TextChangedEventArgs e)
    {
        if (theoryInit) BuildTheoryList(TheorySearch.Text.Trim());
    }

    void BuildTheoryList(string q)
    {
        TheoryList.Children.Clear();
        string cur = null;
        foreach (var t in Theory)
        {
            if (q.Length > 0 && t.title.IndexOf(q, StringComparison.OrdinalIgnoreCase) < 0 && t.text.IndexOf(q, StringComparison.OrdinalIgnoreCase) < 0) continue;
            if (cur != t.sec)
            {
                cur = t.sec;
                TheoryList.Children.Add(new TextBlock { Text = t.sec.ToUpperInvariant(), Style = (Style)FindResource("Label"), Margin = new Thickness(6, 10, 0, 6) });
            }
            var item = t;
            var b = new Button { Style = (Style)FindResource("Ghost"), HorizontalContentAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 0, 0, 4), Padding = new Thickness(10, 8, 10, 8) };
            b.Content = new TextBlock { Text = t.title, TextWrapping = TextWrapping.Wrap, TextAlignment = TextAlignment.Left };
            b.Click += (_, _) => { TheoryTitle.Text = item.title; TheoryText.Text = item.text; };
            TheoryList.Children.Add(b);
        }
        if (TheoryTitle.Text.Length == 0) { TheoryTitle.Text = "Выбери тему слева"; TheoryText.Text = ""; }
    }

    // ---------- фонарик ----------
    bool lightOn;
    double lightR = 0, lightW = 0, lightA = 0;
    bool lightHooked;

    void LightStart()
    {
        lightOn = false; lightA = 0; LightBtn.Content = "Включить";
        if (!lightHooked) { CompositionTarget.Rendering += LightFrame; lightHooked = true; }
        LightFrame(null, null);
    }

    void LightStop()
    {
        if (lightHooked) { CompositionTarget.Rendering -= LightFrame; lightHooked = false; }
    }

    void LightToggle_Click(object sender, RoutedEventArgs e)
    {
        lightOn = !lightOn;
        LightBtn.Content = lightOn ? "Выключить" : "Включить";
    }

    void LightFrame(object sender, EventArgs e)
    {
        if (LightView.Visibility != Visibility.Visible) return;
        double tr = LightRange.Value, tw = tr * (0.35 + LightSpread.Value / 100.0 * 1.4);
        double ta = lightOn ? 1 : 0;
        lightR += (tr - lightR) * 0.15; lightW += (tw - lightW) * 0.15; lightA += (ta - lightA) * 0.12;
        double cx = LightView.ActualWidth / 2, cy = Math.Max(0, LightView.ActualHeight / 2 - 30);
        var br = new RadialGradientBrush
        {
            MappingMode = BrushMappingMode.Absolute,
            Center = new Point(cx, cy), GradientOrigin = new Point(cx, cy), RadiusX = Math.Max(1, lightW), RadiusY = Math.Max(1, lightR)
        };
        byte a0 = (byte)(0x10 + 0xEF * (1 - lightA));
        br.GradientStops.Add(new GradientStop(Color.FromArgb((byte)(0xFF * (1 - lightA)), 255, 244, 214), 0));
        br.GradientStops.Add(new GradientStop(Color.FromArgb((byte)(0x40 + 0xBF * (1 - lightA)), 0, 0, 0), 0.45));
        br.GradientStops.Add(new GradientStop(Color.FromArgb(0xFA, 0, 0, 0), 1));
        LightMask.Fill = br;
    }

    // ---------- ИИ помощник (бесплатный публичный сервис Pollinations, без ключа) ----------
    void InitAi()
    {
        if (aiInit) return;
        aiInit = true;
        AiList.ItemsSource = chat;
        chat.Add(new ChatMsg { Text = "Привет. Спрашивай про учёбу или Minecraft.", User = false });
    }

    void AiInput_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) AiSend_Click(sender, e);
    }

    async void AiSend_Click(object sender, RoutedEventArgs e)
    {
        var text = AiInput.Text.Trim();
        if (text.Length == 0) return;
        AiInput.Clear();
        AiSend.IsEnabled = false;
        chat.Add(new ChatMsg { Text = text, User = true });
        history.Add(("user", text));
        AiScroll.ScrollToEnd();
        try
        {
            var msgs = new JsonArray { new JsonObject { ["role"] = "system", ["content"] = "Ты полезный помощник внутри игрового лаунчера. Помогаешь со школьными предметами и Minecraft. Отвечай коротко и по делу на языке пользователя." } };
            foreach (var (role, t) in history.TakeLast(16)) msgs.Add(new JsonObject { ["role"] = role, ["content"] = t });
            var body = new JsonObject { ["model"] = "openai", ["messages"] = msgs };
            var req = new HttpRequestMessage(HttpMethod.Post, "https://text.pollinations.ai/openai")
            {
                Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json")
            };
            var resp = await http.SendAsync(req);
            var raw = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode) throw new Exception($"сервис ответил {(int)resp.StatusCode}");
            var ans = (string)JsonNode.Parse(raw)?["choices"]?[0]?["message"]?["content"];
            if (string.IsNullOrWhiteSpace(ans)) throw new Exception("пустой ответ");
            history.Add(("assistant", ans));
            chat.Add(new ChatMsg { Text = ans, User = false });
        }
        catch (Exception ex)
        {
            chat.Add(new ChatMsg { Text = "Не удалось получить ответ: " + ex.Message + ". Сервис бесплатный и бывает недоступен, попробуй позже.", User = false });
            history.RemoveAt(history.Count - 1);
        }
        AiSend.IsEnabled = true;
        AiScroll.ScrollToEnd();
    }
}
