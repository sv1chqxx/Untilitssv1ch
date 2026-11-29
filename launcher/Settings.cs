using System.IO;
using System.Text.Json;

namespace UntilitsLauncher;

public sealed class Settings
{
    public string Nick { get; set; } = "Player";
    public int RamGb { get; set; } = 4;
    public bool Optimized { get; set; } = true;
    public bool Fullscreen { get; set; }
    public bool CloseAfter { get; set; }
    public string Version { get; set; } = "1.21.11";
    public string ExtraJvm { get; set; } = "";

    public static string Root => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".untilits");
    static string FilePath => Path.Combine(Root, "launcher.json");

    public static Settings Load()
    {
        try { if (File.Exists(FilePath)) return JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath)) ?? new Settings(); }
        catch { }
        return new Settings();
    }

    public void Save()
    {
        try { Directory.CreateDirectory(Root); File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true })); }
        catch { }
    }
}
