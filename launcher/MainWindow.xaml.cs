using System.Net.Http;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace UntilitsLauncher;

public partial class MainWindow : Window
{
    readonly Settings cfg = Settings.Load();
    bool busy;
    List<string> versions = new() { "1.21.11", "1.21.10", "1.21.8", "1.21.4", "1.20.1" };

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
        BuildCards();
        UpdateSkin();
        UpdateSel();
        Loaded += async (_, _) => await LoadVersions();
    }

    void TitleBar_Down(object s, MouseButtonEventArgs e) { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); }
    void Min_Click(object s, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Close_Click(object s, RoutedEventArgs e) => Close();
    void Ram_Changed(object s, RoutedPropertyChangedEventArgs<double> e) { if (RamLabel != null) RamLabel.Text = $"Память: {(int)Ram.Value} ГБ"; }
    void LogToggle_Click(object s, RoutedEventArgs e) => LogBox.Visibility = LogBox.Visibility == Visibility.Visible ? Visibility.Collapsed : Visibility.Visible;

    void Nav_Click(object s, RoutedEventArgs e)
    {
        string t = (string)((Button)s).Tag;
        PageHome.Visibility = t == "home" ? Visibility.Visible : Visibility.Collapsed;
        PageVer.Visibility = t == "ver" ? Visibility.Visible : Visibility.Collapsed;
        PageSet.Visibility = t == "set" ? Visibility.Visible : Visibility.Collapsed;
    }

    void Nick_Lost(object s, RoutedEventArgs e) => UpdateSkin();

    void UpdateSkin()
    {
        try
        {
            string n = new string(Nick.Text.Trim().Where(c => char.IsLetterOrDigit(c) || c == '_').ToArray());
            if (n.Length < 3) n = "Steve";
            Skin.Source = new BitmapImage(new Uri($"https://mc-heads.net/body/{n}/260"));
        }
        catch { }
    }

    void UpdateSel()
    {
        SelVer.Text = "Minecraft " + cfg.Version;
        SelSub.Text = cfg.Version == "1.21.11" ? "Fabric · мод untilits" : "Fabric · без мода";
    }

    async Task LoadVersions()
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            var arr = JsonNode.Parse(await http.GetStringAsync("https://meta.fabricmc.net/v2/versions/game"))!.AsArray();
            var list = arr.Where(v => (bool)v["stable"]!).Select(v => v["version"]!.ToString()).Take(14).ToList();
            if (!list.Contains("1.21.11")) list.Add("1.21.11");
            if (!list.Contains(cfg.Version)) list.Add(cfg.Version);
            versions = list;
            BuildCards();
        }
        catch { }
    }

    void BuildCards()
    {
        CardsRow.Children.Clear(); CardsWrap.Children.Clear();
        for (int i = 0; i < versions.Count; i++)
        {
            CardsRow.Children.Add(MakeCard(versions[i], i == 0));
            CardsWrap.Children.Add(MakeCard(versions[i], i == 0));
        }
    }

    UIElement MakeCard(string v, bool newest)
    {
        bool sel = v == cfg.Version;
        string badge = v == "1.21.11" ? "Рекомендуем" : newest ? "Новая" : "";
        var sp = new StackPanel { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
        sp.Children.Add(new TextBlock { Text = v, Foreground = Brushes.White, FontSize = 18, FontWeight = FontWeights.Bold, HorizontalAlignment = HorizontalAlignment.Center });
        sp.Children.Add(new TextBlock { Text = badge == "" ? "Fabric" : badge, Foreground = badge == "Рекомендуем" ? new SolidColorBrush(Color.FromRgb(120, 255, 170)) : new SolidColorBrush(Color.FromRgb(169, 164, 201)), FontSize = 11, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 3, 0, 0) });
        var b = new Border
        {
            Width = 150, Height = 74, Margin = new Thickness(0, 0, 12, 12), CornerRadius = new CornerRadius(14), Cursor = Cursors.Hand, Child = sp, Tag = v,
            Background = new SolidColorBrush(sel ? Color.FromArgb(0x55, 0x8B, 0x6B, 0xFF) : Color.FromArgb(0x26, 255, 255, 255)),
            BorderBrush = new SolidColorBrush(sel ? Color.FromRgb(0x8B, 0x6B, 0xFF) : Color.FromArgb(0x33, 255, 255, 255)),
            BorderThickness = new Thickness(sel ? 2 : 1)
        };
        b.MouseLeftButtonUp += (_, _) => { if (busy) return; cfg.Version = v; cfg.Save(); BuildCards(); UpdateSel(); };
        return b;
    }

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
