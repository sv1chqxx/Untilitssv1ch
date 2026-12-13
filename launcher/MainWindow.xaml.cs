using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using UntilitsLauncher.Core;

namespace UntilitsLauncher;

public partial class MainWindow : Window
{
    readonly Settings S = Settings.Load();
    readonly ObservableCollection<ModHit> hits = new();
    readonly ObservableCollection<InstalledMod> installed = new();
    Process game;
    bool ready;

    public MainWindow()
    {
        InitializeComponent();

        ModResults.ItemsSource = hits;
        InstalledList.ItemsSource = installed;
        S.Version = "1.21.11";

        // поля настроек
        NickBox.Text = S.Nick;
        RamSlider.Value = Math.Clamp(S.RamGb, 1, 16);
        ExtraJvmBox.Text = S.ExtraJvm;
        GameDirBox.Text = S.GameDir;
        ModsDirBox.Text = S.ModsDir;
        FullscreenChk.IsChecked = S.Fullscreen;
        CloseAfterChk.IsChecked = S.CloseAfter;
        UntilitsChk.IsChecked = S.InstallUntilits;

        ready = true;
        ApplyLogVisibility();
        RefreshAll();
        curPage = PagePlay;
        Opacity = 0;
        Loaded += (_, _) => Animations.WindowIn(this);
        PreviewKeyDown += (_, a) => { if (a.Key == Key.Escape && Overlay.Visibility == Visibility.Visible) { CloseOverlay(); a.Handled = true; } };
    }

    // ---------- окно ----------
    void TitleBar_Down(object sender, MouseButtonEventArgs e)
    {
        if (e.ButtonState == MouseButtonState.Pressed) DragMove();
    }
    void Min_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Close_Click(object sender, RoutedEventArgs e) => Close();

    FrameworkElement curPage;

    void ShowPage(string tag)
    {
        FrameworkElement target = tag switch
        {
            "Play" => PagePlay, "Mods" => PageMods, "Settings" => PageSettings, _ => PageProfile
        };
        foreach (var p in new FrameworkElement[] { PagePlay, PageMods, PageSettings, PageProfile })
            if (p != target) p.Visibility = Visibility.Collapsed;
        target.Visibility = Visibility.Visible;
        if (target != curPage) Animations.PageIn(target);
        curPage = target;
        if (tag == "Mods")
        {
            RefreshInstalled();
            if (hits.Count == 0) ModSearch_Click(this, null);
        }
        if (tag == "Profile") RefreshProfile();
    }

    void Nav_Checked(object sender, RoutedEventArgs e)
    {
        if (!ready) return;
        ShowPage((string)((RadioButton)sender).Tag);
    }

    void Profile_Click(object sender, RoutedEventArgs e)
    {
        NavPlay.IsChecked = false; NavMods.IsChecked = false; NavSettings.IsChecked = false;
        ShowPage("Profile");
    }

    void Root_SizeChanged(object sender, SizeChangedEventArgs e)
    {
        RootBorder.Clip = new System.Windows.Media.RectangleGeometry(new Rect(0, 0, RootBorder.ActualWidth, RootBorder.ActualHeight), 12, 12);
    }

    void ApplyLogVisibility()
    {
        LogPanel.Visibility = S.ShowLog ? Visibility.Visible : Visibility.Collapsed;
        LogToggle.Content = S.ShowLog ? "Скрыть логи" : "Показать логи";
    }

    void LogToggle_Click(object sender, RoutedEventArgs e)
    {
        S.ShowLog = !S.ShowLog;
        S.Save();
        ApplyLogVisibility();
    }

    void RefreshAll()
    {
        SideNick.Text = S.Nick;
        SideVer.Text = "Fabric " + S.Version;
        SideLetter.Text = LetterOf(S.Nick);
        SideAvatar.Source = Avatar(S.Nick);
        PathsInfo.Text = $"Папка игры: {S.GameDir}\nПапка модов: {S.EffectiveModsDir}";
        EffInfo.Text = "Сейчас используется: " + S.EffectiveModsDir;
        RamLabel.Text = $"ПАМЯТЬ: {S.RamGb} ГБ";
        RefreshInstalled();
    }

    static string LetterOf(string n) => string.IsNullOrEmpty(n) ? "?" : n.Substring(0, 1).ToUpperInvariant();

    static ImageSource Avatar(string nick)
    {
        try
        {
            if (!Regex.IsMatch(nick ?? "", "^[A-Za-z0-9_]{3,16}$")) return null;
            var bi = new BitmapImage();
            bi.BeginInit();
            bi.UriSource = new Uri($"https://minotar.net/helm/{nick}/96.png");
            bi.CacheOption = BitmapCacheOption.OnLoad;
            bi.EndInit();
            return bi;
        }
        catch { return null; }
    }

    // ---------- профиль ----------
    void RefreshProfile()
    {
        NickBox.Text = S.Nick;
        ProfName.Text = S.Nick;
        ProfSub.Text = "Fabric " + S.Version;
        ProfLetter.Text = LetterOf(S.Nick);
        ProfAvatar.Source = Avatar(S.Nick);
        StatLaunches.Text = S.Launches.ToString();
        var m = (int)S.PlayMinutes;
        StatTime.Text = m >= 60 ? $"{m / 60} ч {m % 60} мин" : $"{m} мин";
        StatLast.Text = string.IsNullOrEmpty(S.LastPlayed) ? "нет" : S.LastPlayed;
        ProfPaths.Text = $"Папка игры: {S.GameDir}";
    }

    void NickSave_Click(object sender, RoutedEventArgs e)
    {
        var n = NickBox.Text.Trim();
        if (!Regex.IsMatch(n, "^[A-Za-z0-9_]{3,16}$"))
        {
            NickMsg.Text = "Ник: от 3 до 16 символов, латиница, цифры и _";
            return;
        }
        S.Nick = n;
        S.Save();
        NickMsg.Text = "Ник сохранён";
        RefreshAll();
        RefreshProfile();
    }

    void NickBox_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) NickSave_Click(sender, e);
    }

    // ---------- лог ----------
    void AddLog(string line)
    {
        Dispatcher.Invoke(() =>
        {
            LogBox.AppendText(line + "\n");
            LogBox.ScrollToEnd();
            StatusText.Text = line.Length > 90 ? line[..90] + "…" : line;
        });
    }

    void SetProgress(double v, string text)
    {
        Dispatcher.Invoke(() =>
        {
            Animations.Smooth(Prog, v);
            StatusText.Text = text;
        });
    }

    // ---------- запуск ----------
    async void Play_Click(object sender, RoutedEventArgs e)
    {
        if (game is { HasExited: false }) return;
        ApplySettingsFromUi();
        if (!Regex.IsMatch(S.Nick, "^[A-Za-z0-9_]{3,16}$"))
        {
            StatusText.Text = "Некорректный ник, измени его в профиле";
            return;
        }
        S.Launches++;
        S.LastPlayed = DateTime.Now.ToString("dd.MM.yyyy HH:mm");
        S.Save();
        var startedAt = DateTime.Now;
        PlayBtn.IsEnabled = false;
        Animations.Smooth(Prog, 0);
        LogBox.Clear();
        try
        {
            var inst = new Installer(S, AddLog, SetProgress);
            var p = await Task.Run(() => inst.PrepareAndLaunch(CancellationToken.None));
            game = p;
            p.OutputDataReceived += (_, a) => { if (a.Data != null) AddLog(a.Data); };
            p.ErrorDataReceived += (_, a) => { if (a.Data != null) AddLog(a.Data); };
            p.EnableRaisingEvents = true;
            p.Exited += (_, _) => Dispatcher.Invoke(() =>
            {
                AddLog($"Игра закрыта (код {p.ExitCode})");
                S.PlayMinutes += (DateTime.Now - startedAt).TotalMinutes;
                S.Save();
                PlayBtn.Content = "ИГРАТЬ";
                PlayBtn.IsEnabled = true;
                Animations.Smooth(Prog, 0);
            });
            p.BeginOutputReadLine();
            p.BeginErrorReadLine();
            PlayBtn.Content = "ИГРА ЗАПУЩЕНА";
            if (S.CloseAfter) Close();
        }
        catch (Exception ex)
        {
            AddLog("ОШИБКА: " + ex.Message);
            StatusText.Text = "Ошибка, см. журнал";
            PlayBtn.IsEnabled = true;
        }
    }

    // ---------- моды (Modrinth) ----------
    void ModQuery_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) ModSearch_Click(sender, e);
    }

    async void ModSearch_Click(object sender, RoutedEventArgs e)
    {
        ModStatus.Text = "Загрузка";
        try
        {
            var inst = new Installer(S, AddLog, (_, _) => { });
            var r = await inst.SearchMods(ModQuery.Text, S.Version, CancellationToken.None);
            hits.Clear();
            foreach (var h in r) hits.Add(h);
            ModStatus.Text = r.Count == 0
                ? "Ничего не найдено"
                : $"Modrinth · Minecraft {S.Version} · Fabric";
        }
        catch (Exception ex)
        {
            ModStatus.Text = "Ошибка: " + ex.Message;
        }
    }

    async void ModInstall_Click(object sender, RoutedEventArgs e)
    {
        var btn = (Button)sender;
        var hit = (ModHit)btn.DataContext;
        btn.IsEnabled = false;
        btn.Content = "Загрузка";
        try
        {
            var inst = new Installer(S, AddLog, (_, _) => { });
            await inst.InstallMod(hit.Id, CancellationToken.None);
            btn.Content = "Установлено";
            ModStatus.Text = $"Мод {hit.Title} установлен";
            RefreshInstalled();
        }
        catch (Exception ex)
        {
            btn.Content = "Установить";
            btn.IsEnabled = true;
            ModStatus.Text = "Ошибка установки: " + ex.Message;
        }
    }

    void RefreshInstalled()
    {
        installed.Clear();
        var dir = S.EffectiveModsDir;
        if (Directory.Exists(dir))
        {
            var files = Directory.GetFiles(dir, "*.jar").Concat(Directory.GetFiles(dir, "*.jar.disabled"))
                .OrderBy(x => Path.GetFileName(x), StringComparer.OrdinalIgnoreCase);
            foreach (var f in files) installed.Add(ReadMod(f));
        }
        InstalledTitle.Text = $"Установленные ({installed.Count})";
    }

    static InstalledMod ReadMod(string path)
    {
        var file = Path.GetFileName(path);
        var enabled = !file.EndsWith(".disabled", StringComparison.OrdinalIgnoreCase);
        string title = Regex.Replace(file, @"\.jar(\.disabled)?$", "", RegexOptions.IgnoreCase);
        string version = null;
        ImageSource icon = null;
        try
        {
            using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
            using var zip = new ZipArchive(fs, ZipArchiveMode.Read);
            var e = zip.GetEntry("fabric.mod.json");
            if (e != null)
            {
                JsonNode j;
                using (var st = e.Open()) j = JsonNode.Parse(st, null, new System.Text.Json.JsonDocumentOptions { AllowTrailingCommas = true, CommentHandling = System.Text.Json.JsonCommentHandling.Skip });
                var nm = (string)j?["name"];
                if (!string.IsNullOrWhiteSpace(nm) && !nm.StartsWith("${")) title = nm;
                version = (string)j?["version"];
                string iconPath = null;
                var ic = j?["icon"];
                if (ic is JsonValue) iconPath = (string)ic;
                else if (ic is JsonObject io)
                {
                    int best = -1;
                    foreach (var kv in io)
                        if (int.TryParse(kv.Key, out var sz) && sz > best) { best = sz; iconPath = (string)kv.Value; }
                }
                if (iconPath != null)
                {
                    var ie = zip.GetEntry(iconPath.TrimStart('/'));
                    if (ie != null)
                    {
                        using var ist = ie.Open();
                        var ms = new MemoryStream();
                        ist.CopyTo(ms);
                        ms.Position = 0;
                        var bi = new BitmapImage();
                        bi.BeginInit();
                        bi.StreamSource = ms;
                        bi.CacheOption = BitmapCacheOption.OnLoad;
                        bi.DecodePixelWidth = 96;
                        bi.EndInit();
                        bi.Freeze();
                        icon = bi;
                    }
                }
            }
        }
        catch { }
        var info = (version != null && !version.StartsWith("${") ? version + " · " : "") + (enabled ? "включён" : "выключен");
        return new InstalledMod { FileName = file, Path = path, Title = title, Info = info, Icon = icon, Enabled = enabled };
    }

    void ModToggle_Click(object sender, RoutedEventArgs e)
    {
        var m = (InstalledMod)((FrameworkElement)sender).DataContext;
        try
        {
            var np = m.Enabled ? m.Path + ".disabled" : Regex.Replace(m.Path, @"\.disabled$", "", RegexOptions.IgnoreCase);
            File.Move(m.Path, np);
        }
        catch (Exception ex) { ModStatus.Text = "Не удалось переключить: " + ex.Message; }
        RefreshInstalled();
    }

    void ModDelete_Click(object sender, RoutedEventArgs e)
    {
        var m = (InstalledMod)((FrameworkElement)sender).DataContext;
        try { File.Delete(m.Path); }
        catch (Exception ex) { ModStatus.Text = "Не удалось удалить: " + ex.Message; }
        RefreshInstalled();
    }

    // ---------- папки и настройки ----------
    void ApplySettingsFromUi()
    {
        S.RamGb = (int)RamSlider.Value;
        S.ExtraJvm = ExtraJvmBox.Text.Trim();
        var gd = GameDirBox.Text.Trim();
        S.GameDir = string.IsNullOrEmpty(gd) ? Settings.DefaultGameDir : gd;
        S.ModsDir = ModsDirBox.Text.Trim();
        S.Fullscreen = FullscreenChk.IsChecked == true;
        S.CloseAfter = CloseAfterChk.IsChecked == true;
        S.InstallUntilits = UntilitsChk.IsChecked == true;
    }

    void Setting_Changed(object sender, RoutedEventArgs e)
    {
        if (!ready) return;
        ApplySettingsFromUi();
        S.Save();
        RefreshAll();
    }

    void Paths_LostFocus(object sender, RoutedEventArgs e) => Setting_Changed(sender, e);

    void Ram_Changed(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (!ready) return;
        S.RamGb = (int)RamSlider.Value;
        RamLabel.Text = $"ПАМЯТЬ: {S.RamGb} ГБ";
        S.Save();
    }

    static string PickFolder(Window owner, string title, string initial)
    {
        var dlg = new Microsoft.Win32.OpenFolderDialog { Title = title };
        if (!string.IsNullOrWhiteSpace(initial) && Directory.Exists(initial)) dlg.InitialDirectory = initial;
        return dlg.ShowDialog(owner) == true ? dlg.FolderName : null;
    }

    void PickGameDir_Click(object sender, RoutedEventArgs e)
    {
        var p = PickFolder(this, "Папка Minecraft (куда скачивать игру)", S.GameDir);
        if (p == null) return;
        GameDirBox.Text = p;
        Setting_Changed(sender, e);
    }

    void PickModsDir_Click(object sender, RoutedEventArgs e)
    {
        var p = PickFolder(this, "Папка модов", S.EffectiveModsDir);
        if (p == null) return;
        ModsDirBox.Text = p;
        Setting_Changed(sender, e);
    }

    void ResetModsDir_Click(object sender, RoutedEventArgs e)
    {
        ModsDirBox.Text = "";
        Setting_Changed(sender, e);
    }

    void OpenFolder_Click(object sender, RoutedEventArgs e)
    {
        var tag = (string)((FrameworkElement)sender).Tag;
        var dir = tag == "mods" ? S.EffectiveModsDir : S.GameDir;
        try
        {
            Directory.CreateDirectory(dir);
            Process.Start(new ProcessStartInfo("explorer.exe", "\"" + dir + "\"") { UseShellExecute = true });
        }
        catch (Exception ex) { StatusText.Text = "Не удалось открыть: " + ex.Message; }
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        try { ApplySettingsFromUi(); S.Save(); } catch { }
        base.OnClosing(e);
    }
}
