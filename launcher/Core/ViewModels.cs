using System.ComponentModel;
using System.Windows.Media;

namespace UntilitsLauncher.Core;

public sealed class InstalledMod
{
    public string FileName { get; init; }
    public string Path { get; init; }
    public string Title { get; init; }
    public string Info { get; init; }
    public ImageSource Icon { get; init; }
    public string Letter => string.IsNullOrEmpty(Title) ? "?" : Title.Substring(0, 1).ToUpperInvariant();
    public bool Enabled { get; init; }
    public string ToggleText => Enabled ? "Выключить" : "Включить";
}
