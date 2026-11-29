using System.Windows;
using System.Windows.Input;

namespace UntilitsLauncher;

public partial class MainWindow : Window
{
    readonly Settings cfg = Settings.Load();
    bool busy;

    public MainWindow()
    {
        InitializeComponent();
        Nick.Text = cfg.Nick;
        Ram.Value = Math.Clamp(cfg.RamGb, 2, 16);
        Opt.IsChecked = cfg.Optimized;
        Full.IsChecked = cfg.Fullscreen;
        CloseAfter.IsChecked = cfg.CloseAfter;
        RamLabel.Text = $"ПАМЯТЬ: {(int)Ram.Value} ГБ";
    }

    void TitleBar_Down(object s, MouseButtonEventArgs e) { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); }
    void Min_Click(object s, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Close_Click(object s, RoutedEventArgs e) => Close();
    void Ram_Changed(object s, RoutedPropertyChangedEventArgs<double> e) { if (RamLabel != null) RamLabel.Text = $"ПАМЯТЬ: {(int)Ram.Value} ГБ"; }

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
        }
        busy = false; Play.IsEnabled = true;
    }
}
