using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;

namespace UntilitsLauncher;

public partial class MainWindow : Window
{
    readonly Settings cfg = Settings.Load();
    bool busy;
    List<string> versions = new() { "1.21.11", "1.21.10", "1.21.8", "1.21.4", "1.20.1" };
    static readonly HttpClient http = MakeHttp();
    string GameDir => System.IO.Path.Combine(Settings.Root, "game");
    string ModsDir => System.IO.Path.Combine(GameDir, "mods");

    static HttpClient MakeHttp()
    {
        var h = new HttpClient { Timeout = TimeSpan.FromSeconds(30) };
        h.DefaultRequestHeaders.UserAgent.ParseAdd("elitays-launcher/1.0");
        return h;
    }

    static SolidColorBrush Br(string hex) => (SolidColorBrush)new BrushConverter().ConvertFromString(hex);

    public MainWindow()
    {
        InitializeComponent();
        Nick.Text = cfg.Nick;
        Ram.Value = Math.Clamp(cfg.RamGb, 2, 16);
        Opt.IsChecked = cfg.Optimized;
        Full.IsChecked = cfg.Fullscreen;
        CloseAfter.IsChecked = cfg.CloseAfter;
        ExtraJvm.Text = cfg.ExtraJvm;
        RamLabel.Text = $"Память: {(int)Ram.Value} ГБ";
        DrawStars();
        SetNav("home");
        UpdateSel();
        BuildVersionUi();
        Loaded += async (_, _) => { await LoadVersions(); await LoadLoader(); };
    }

    void DrawStars()
    {
        var r = new Random(7);
        for (int i = 0; i < 70; i++)
        {
            double s = r.NextDouble() < 0.12 ? 2.4 : 1.2;
            var e = new Ellipse { Width = s, Height = s, Fill = Brushes.White, Opacity = 0.15 + r.NextDouble() * 0.5 };
            Canvas.SetLeft(e, r.NextDouble() * 1180); Canvas.SetTop(e, r.NextDouble() * 720);
            Stars.Children.Add(e);
        }
    }

    void TitleBar_Down(object s, MouseButtonEventArgs e) { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); }
    void Min_Click(object s, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Close_Click(object s, RoutedEventArgs e) => Close();
    void Ram_Changed(object s, RoutedPropertyChangedEventArgs<double> e) { if (RamLabel != null) RamLabel.Text = $"Память: {(int)Ram.Value} ГБ"; }
    void LogToggle_Click(object s, RoutedEventArgs e) => LogBox.Visibility = LogBox.Visibility == Visibility.Visible ? Visibility.Collapsed : Visibility.Visible;

    // ---------- навигация ----------
    void Nav_Click(object s, RoutedEventArgs e) => SetNav((string)((Button)s).Tag);

    void SetNav(string t)
    {
        PageHome.Visibility = t == "home" ? Visibility.Visible : Visibility.Collapsed;
        PageVer.Visibility = t == "ver" ? Visibility.Visible : Visibility.Collapsed;
        PageMods.Visibility = t == "mods" ? Visibility.Visible : Visibility.Collapsed;
        PageSet.Visibility = t == "set" ? Visibility.Visible : Visibility.Collapsed;
        PageAbout.Visibility = t == "about" ? Visibility.Visible : Visibility.Collapsed;
        foreach (var (b, tag) in new[] { (NavHome, "home"), (NavVer, "ver"), (NavMods, "mods"), (NavSet, "set"), (NavAbout, "about") })
        {
            bool on = tag == t;
            b.Foreground = on ? Brushes.White : Br("#8C8C96");
            if (b.Template.FindName("b", b) is Border bd) { bd.Background = on ? Br("#1FFFFFFF") : Brushes.Transparent; bd.BorderBrush = on ? Br("#55FFFFFF") : Brushes.Transparent; }
        }
        if (t == "mods" && ModList.Children.Count == 0) _ = SearchMods();
    }

    // ---------- версии ----------
    bool Installed(string v) => File.Exists(System.IO.Path.Combine(Settings.Root, "versions", v, "ready.ok"));

    void UpdateSel()
    {
        SelVer.Text = cfg.Version;
        SelSub.Text = cfg.Version == "1.21.11" ? "Fabric · мод untilits" : "Fabric";
        VerBtn.Content = $"▣  {cfg.Version}  ⌄";
    }

    async Task LoadLoader()
    {
        try
        {
            var arr = JsonNode.Parse(await http.GetStringAsync($"https://meta.fabricmc.net/v2/versions/loader/{cfg.Version}"))!.AsArray();
            var l = arr.FirstOrDefault(x => (bool)x["loader"]!["stable"]!);
            if (l != null) SelSub.Text = $"Fabric {l["loader"]!["version"]}" + (cfg.Version == "1.21.11" ? " · мод untilits" : "");
        }
        catch { }
    }

    async Task LoadVersions()
    {
        try
        {
            var arr = JsonNode.Parse(await http.GetStringAsync("https://meta.fabricmc.net/v2/versions/game"))!.AsArray();
            var list = arr.Where(v => (bool)v["stable"]!).Select(v => v["version"]!.ToString()).Take(24).ToList();
            if (!list.Contains("1.21.11")) list.Add("1.21.11");
            if (!list.Contains(cfg.Version)) list.Add(cfg.Version);
            versions = list;
            BuildVersionUi();
        }
        catch { }
    }

    void Select(string v)
    {
        if (busy) return;
        cfg.Version = v; cfg.Save();
        UpdateSel(); BuildVersionUi(); VerPop.IsOpen = false;
        _ = LoadLoader();
    }

    void BuildVersionUi()
    {
        CardsWrap.Children.Clear(); VerList.Children.Clear();
        for (int i = 0; i < versions.Count; i++)
        {
            string v = versions[i];
            CardsWrap.Children.Add(MakeCard(v, i == 0));
            var b = new Button { Content = v + (Installed(v) ? "  ✓" : ""), Style = (Style)FindResource("Nav"), Padding = new Thickness(0) };
            b.Click += (_, _) => Select(v);
            VerList.Children.Add(b);
        }
    }

    void VerBtn_Click(object s, RoutedEventArgs e) => VerPop.IsOpen = !VerPop.IsOpen;

    UIElement MakeCard(string v, bool newest)
    {
        bool sel = v == cfg.Version;
        string badge = v == "1.21.11" ? "Рекомендуем" : newest ? "Новая" : "Fabric";
        var sp = new StackPanel { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
        sp.Children.Add(new TextBlock { Text = v + (Installed(v) ? "  ✓" : ""), Foreground = Brushes.White, FontSize = 20, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Center });
        sp.Children.Add(new TextBlock { Text = badge, Foreground = Br(badge == "Рекомендуем" ? "#FFFFFF" : "#8C8C96"), FontSize = 12, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 4, 0, 0) });
        var b = new Border
        {
            Width = 170, Height = 82, Margin = new Thickness(0, 0, 14, 14), CornerRadius = new CornerRadius(16), Cursor = Cursors.Hand, Child = sp,
            Background = Br(sel ? "#26FFFFFF" : "#12FFFFFF"), BorderBrush = Br(sel ? "#CCFFFFFF" : "#26FFFFFF"), BorderThickness = new Thickness(sel ? 1.5 : 1)
        };
        b.MouseLeftButtonUp += (_, _) => Select(v);
        return b;
    }

    // ---------- быстрый запуск ----------
    void OpenFolder_Click(object s, RoutedEventArgs e)
    {
        try { Directory.CreateDirectory(GameDir); Process.Start(new ProcessStartInfo("explorer.exe", GameDir) { UseShellExecute = true }); } catch { }
    }

    async void CheckUpd_Click(object s, RoutedEventArgs e)
    {
        Status.Text = "Проверяем обновления…";
        await LoadVersions(); await LoadLoader();
        Status.Text = "Список версий и Fabric обновлены";
    }

    void DelVer_Click(object s, RoutedEventArgs e)
    {
        if (busy) return;
        string dir = System.IO.Path.Combine(Settings.Root, "versions", cfg.Version);
        if (!Directory.Exists(dir)) { Status.Text = "Эта версия не установлена"; return; }
        if (MessageBox.Show($"Удалить установленную версию {cfg.Version}? Миры и моды останутся.", "elitays", MessageBoxButton.YesNo) != MessageBoxResult.Yes) return;
        try { Directory.Delete(dir, true); Status.Text = "Версия удалена"; BuildVersionUi(); } catch (Exception ex) { Status.Text = "Не удалось удалить: " + ex.Message; }
    }

    // ---------- моды (Modrinth) ----------
    void ModQuery_Key(object s, KeyEventArgs e) { if (e.Key == Key.Enter) _ = SearchMods(); }
    void ModSearch_Click(object s, RoutedEventArgs e) => _ = SearchMods();
    void ModInstalled_Click(object s, RoutedEventArgs e) => ShowInstalledMods();

    UIElement ModRow(string title, string desc, string meta, string btnText, Func<Button, Task> action)
    {
        var g = new Grid { Margin = new Thickness(0, 0, 0, 10) };
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        var sp = new StackPanel();
        sp.Children.Add(new TextBlock { Text = title, Foreground = Brushes.White, FontSize = 16, FontWeight = FontWeights.SemiBold });
        sp.Children.Add(new TextBlock { Text = desc, Foreground = Br("#8C8C96"), FontSize = 12, TextWrapping = TextWrapping.Wrap, MaxHeight = 34 });
        if (meta != "") sp.Children.Add(new TextBlock { Text = meta, Foreground = Br("#6A6A74"), FontSize = 11, Margin = new Thickness(0, 2, 0, 0) });
        g.Children.Add(sp);
        var b = new Button { Content = btnText, Style = (Style)FindResource("Ghost"), Width = 130, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) };
        b.Click += async (_, _) => { b.IsEnabled = false; try { await action(b); } finally { b.IsEnabled = true; } };
        Grid.SetColumn(b, 1); g.Children.Add(b);
        var card = new Border { Background = Br("#12FFFFFF"), BorderBrush = Br("#26FFFFFF"), BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(14), Padding = new Thickness(18, 12, 14, 12), Child = g, Margin = new Thickness(0, 0, 0, 10) };
        return card;
    }

    async Task SearchMods()
    {
        ModList.Children.Clear();
        ModsSub.Text = $"Modrinth · Minecraft {cfg.Version} · Fabric";
        ModList.Children.Add(new TextBlock { Text = "Загрузка…", Foreground = Br("#8C8C96") });
        try
        {
            string q = Uri.EscapeDataString(ModQuery.Text.Trim());
            string facets = Uri.EscapeDataString($"[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:{cfg.Version}\"]]");
            string url = $"https://api.modrinth.com/v2/search?query={q}&facets={facets}&limit=25" + (q == "" ? "&index=downloads" : "");
            var hits = JsonNode.Parse(await http.GetStringAsync(url))!["hits"]!.AsArray();
            ModList.Children.Clear();
            if (hits.Count == 0) ModList.Children.Add(new TextBlock { Text = "Ничего не найдено", Foreground = Br("#8C8C96") });
            foreach (var h in hits)
            {
                string id = h!["project_id"]!.ToString(), title = h["title"]!.ToString();
                string meta = $"{(long)h["downloads"]!:N0} загрузок";
                ModList.Children.Add(ModRow(title, h["description"]?.ToString() ?? "", meta, "Установить", b => InstallMod(id, title, b)));
            }
        }
        catch (Exception ex) { ModList.Children.Clear(); ModList.Children.Add(new TextBlock { Text = "Ошибка: " + ex.Message, Foreground = Br("#FF8888") }); }
    }

    async Task InstallMod(string projectId, string title, Button b)
    {
        try
        {
            string vq = Uri.EscapeDataString($"[\"{cfg.Version}\"]"), lq = Uri.EscapeDataString("[\"fabric\"]");
            var vers = JsonNode.Parse(await http.GetStringAsync($"https://api.modrinth.com/v2/project/{projectId}/version?game_versions={vq}&loaders={lq}"))!.AsArray();
            if (vers.Count == 0) { b.Content = "Нет версии"; return; }
            var files = vers[0]!["files"]!.AsArray();
            var f = files.FirstOrDefault(x => (bool)x!["primary"]!) ?? files[0]!;
            string name = f["filename"]!.ToString();
            Directory.CreateDirectory(ModsDir);
            var data = await http.GetByteArrayAsync(f["url"]!.ToString());
            await File.WriteAllBytesAsync(System.IO.Path.Combine(ModsDir, System.IO.Path.GetFileName(name)), data);
            b.Content = "Установлено ✓";
            Status.Text = $"Мод {title} установлен";
        }
        catch (Exception ex) { b.Content = "Ошибка"; Status.Text = "Ошибка установки: " + ex.Message; }
    }

    void ShowInstalledMods()
    {
        ModList.Children.Clear();
        ModsSub.Text = "Установленные моды (папка mods)";
        if (!Directory.Exists(ModsDir)) { ModList.Children.Add(new TextBlock { Text = "Пока пусто", Foreground = Br("#8C8C96") }); return; }
        foreach (var f in Directory.GetFiles(ModsDir, "*.jar").OrderBy(x => x))
        {
            string file = f;
            ModList.Children.Add(ModRow(System.IO.Path.GetFileName(file), "", $"{new FileInfo(file).Length / 1024} КБ", "Удалить", b =>
            {
                try { File.Delete(file); b.Content = "Удалено"; } catch (Exception ex) { b.Content = "Ошибка"; Status.Text = ex.Message; }
                return Task.CompletedTask;
            }));
        }
        if (ModList.Children.Count == 0) ModList.Children.Add(new TextBlock { Text = "Пока пусто", Foreground = Br("#8C8C96") });
    }

    // ---------- запуск ----------
    void AddLog(string line)
    {
        Dispatcher.Invoke(() => { Log.AppendText(line + "\n"); Log.ScrollToEnd(); });
    }

    async void Play_Click(object s, RoutedEventArgs e)
    {
        if (busy) return;
        string nick = new string(Nick.Text.Trim().Where(c => char.IsLetterOrDigit(c) || c == '_').ToArray());
        if (nick.Length < 3) { MessageBox.Show("Ник: от 3 до 16 символов, буквы, цифры и _"); return; }
        cfg.Nick = nick; cfg.RamGb = (int)Ram.Value; cfg.Optimized = Opt.IsChecked == true;
        cfg.Fullscreen = Full.IsChecked == true; cfg.CloseAfter = CloseAfter.IsChecked == true;
        cfg.ExtraJvm = ExtraJvm.Text.Trim();
        cfg.Save();

        busy = true; Play.IsEnabled = false; Log.Clear();
        var progress = new Progress<(string, double)>(p => { Status.Text = p.Item1; if (p.Item2 >= 0) Bar.Value = p.Item2; });
        try
        {
            var installer = new Installer(cfg, AddLog, progress);
            var proc = await Task.Run(() => installer.PrepareAndLaunch());
            Status.Text = "Игра запущена";
            Bar.Value = 100;
            BuildVersionUi();
            if (cfg.CloseAfter) { Close(); return; }
            _ = Task.Run(async () => { await proc.WaitForExitAsync(); Dispatcher.Invoke(() => { Status.Text = $"Игра закрыта (код {proc.ExitCode})"; Play.IsEnabled = true; busy = false; }); });
            return;
        }
        catch (Exception ex)
        {
            AddLog("ОШИБКА: " + ex.Message);
            Status.Text = "Ошибка, см. журнал";
            LogBox.Visibility = Visibility.Visible;
        }
        busy = false; Play.IsEnabled = true;
    }
}
