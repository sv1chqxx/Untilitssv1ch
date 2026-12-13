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
    WebView2 doomWv, gdzWv;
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
        foreach (var g in new FrameworkElement[] { DoomHost, LightView, AiView, GdzView }) g.Visibility = Visibility.Collapsed;
        Overlay.Visibility = Visibility.Visible;
        Animations.Fade(Overlay, 250);
        switch (t)
        {
            case "Doom": OvTitle.Text = "Doom"; DoomHost.Visibility = Visibility.Visible; _ = StartDoom(); break;
            case "Light": OvTitle.Text = "Фонарик"; LightView.Visibility = Visibility.Visible; Light_Move(null, null); break;
            case "Ai": OvTitle.Text = "ИИ помощник"; AiView.Visibility = Visibility.Visible; InitAi(); break;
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

    // ---------- фонарик ----------
    void Light_Move(object sender, MouseEventArgs e)
    {
        var p = e != null ? e.GetPosition(LightView) : new Point(LightView.ActualWidth / 2, LightView.ActualHeight / 2);
        var br = new RadialGradientBrush
        {
            MappingMode = BrushMappingMode.Absolute,
            Center = p, GradientOrigin = p, RadiusX = 230, RadiusY = 230
        };
        br.GradientStops.Add(new GradientStop(Color.FromArgb(0x00, 255, 244, 214), 0));
        br.GradientStops.Add(new GradientStop(Color.FromArgb(0x30, 0, 0, 0), 0.35));
        br.GradientStops.Add(new GradientStop(Color.FromArgb(0xF7, 0, 0, 0), 1));
        LightMask.Fill = br;
    }

    // ---------- ИИ помощник ----------
    void InitAi()
    {
        if (aiInit) return;
        aiInit = true;
        AiList.ItemsSource = chat;
        AiKeyBox.Password = S.AiKey ?? "";
        chat.Add(new ChatMsg { Text = "Привет. Вставь свой ключ API Anthropic сверху и пиши вопрос. Ключ хранится только на твоём компьютере.", User = false });
    }

    void AiKey_Changed(object sender, RoutedEventArgs e)
    {
        if (!aiInit) return;
        S.AiKey = AiKeyBox.Password.Trim();
        S.Save();
    }

    void AiInput_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) AiSend_Click(sender, e);
    }

    async void AiSend_Click(object sender, RoutedEventArgs e)
    {
        var text = AiInput.Text.Trim();
        if (text.Length == 0) return;
        if (string.IsNullOrWhiteSpace(S.AiKey))
        {
            chat.Add(new ChatMsg { Text = "Сначала вставь ключ API.", User = false });
            return;
        }
        AiInput.Clear();
        AiSend.IsEnabled = false;
        chat.Add(new ChatMsg { Text = text, User = true });
        history.Add(("user", text));
        AiScroll.ScrollToEnd();
        try
        {
            var msgs = new JsonArray();
            foreach (var (role, t) in history) msgs.Add(new JsonObject { ["role"] = role, ["content"] = t });
            var body = new JsonObject
            {
                ["model"] = string.IsNullOrWhiteSpace(S.AiModel) ? "claude-sonnet-5-5" : S.AiModel,
                ["max_tokens"] = 1024,
                ["system"] = "Ты помощник внутри игрового лаунчера. Отвечай коротко и по делу, на языке пользователя.",
                ["messages"] = msgs
            };
            var req = new HttpRequestMessage(HttpMethod.Post, "https://api.anthropic.com/v1/messages")
            {
                Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json")
            };
            req.Headers.Add("x-api-key", S.AiKey);
            req.Headers.Add("anthropic-version", "2023-06-01");
            var resp = await http.SendAsync(req);
            var raw = await resp.Content.ReadAsStringAsync();
            var j = JsonNode.Parse(raw);
            if (!resp.IsSuccessStatusCode)
            {
                var m = (string)j?["error"]?["message"] ?? raw;
                chat.Add(new ChatMsg { Text = $"Ошибка {(int)resp.StatusCode}: {m}", User = false });
                history.RemoveAt(history.Count - 1);
            }
            else
            {
                var sb = new StringBuilder();
                foreach (var c in j["content"].AsArray())
                    if ((string)c["type"] == "text") sb.Append((string)c["text"]);
                var ans = sb.ToString();
                history.Add(("assistant", ans));
                chat.Add(new ChatMsg { Text = ans, User = false });
            }
        }
        catch (Exception ex)
        {
            chat.Add(new ChatMsg { Text = "Ошибка запроса: " + ex.Message, User = false });
            history.RemoveAt(history.Count - 1);
        }
        AiSend.IsEnabled = true;
        AiScroll.ScrollToEnd();
    }
}
