using System.Windows;
using System.Windows.Media;

namespace UntilitsLauncher;

/// <summary>Звёзды медленно летят из центра на зрителя. Рисуется кадр за кадром через CompositionTarget.Rendering.</summary>
public sealed class StarField : FrameworkElement
{
    const int Count = 220;
    readonly Random rnd = new(7);
    readonly double[] x = new double[Count], y = new double[Count], z = new double[Count];
    readonly bool[] bright = new bool[Count];
    readonly Brush[] white = new Brush[16];
    readonly Pen[] spark = new Pen[16];
    TimeSpan last;

    public StarField()
    {
        for (int i = 0; i < white.Length; i++)
        {
            byte a = (byte)(40 + i * 215 / (white.Length - 1));
            var b = new SolidColorBrush(Color.FromArgb(a, 235, 242, 255)); b.Freeze(); white[i] = b;
            var p = new Pen(new SolidColorBrush(Color.FromArgb((byte)(a / 2), 200, 225, 255)), 1); p.Freeze(); spark[i] = p;
        }
        for (int i = 0; i < Count; i++) Respawn(i, true);
        Loaded += (_, _) => CompositionTarget.Rendering += OnFrame;
        Unloaded += (_, _) => CompositionTarget.Rendering -= OnFrame;
    }

    void Respawn(int i, bool anywhere)
    {
        x[i] = rnd.NextDouble() * 2 - 1;
        y[i] = rnd.NextDouble() * 2 - 1;
        z[i] = anywhere ? 0.05 + rnd.NextDouble() * 0.95 : 1.0;
        bright[i] = rnd.NextDouble() < 0.08;
    }

    void OnFrame(object s, EventArgs e)
    {
        var t = ((RenderingEventArgs)e).RenderingTime;
        var dt = last == TimeSpan.Zero ? 0.016 : Math.Min(0.1, (t - last).TotalSeconds);
        last = t;
        for (int i = 0; i < Count; i++)
        {
            z[i] -= dt * 0.045; // медленно
            if (z[i] <= 0.03) Respawn(i, false);
        }
        InvalidateVisual();
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w < 2 || h < 2) return;
        dc.DrawRectangle(Brushes.Black, null, new Rect(0, 0, w, h));
        double cx = w / 2, cy = h / 2, sc = Math.Max(w, h) * 0.55;
        for (int i = 0; i < Count; i++)
        {
            double px = cx + x[i] / z[i] * sc * 0.5, py = cy + y[i] / z[i] * sc * 0.5;
            if (px < -4 || py < -4 || px > w + 4 || py > h + 4) { Respawn(i, false); continue; }
            double near = 1 - z[i];
            double r = (bright[i] ? 1.3 : 0.5) + near * (bright[i] ? 2.2 : 1.3);
            int a = Math.Clamp((int)(near * 18), 0, 15);
            dc.DrawEllipse(white[a], null, new Point(px, py), r, r);
            if (bright[i] && near > 0.35)
            {
                double l = r * 4;
                dc.DrawLine(spark[a], new Point(px - l, py), new Point(px + l, py));
                dc.DrawLine(spark[a], new Point(px, py - l), new Point(px, py + l));
            }
        }
    }
}
