using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json.Nodes;

namespace UntilitsLauncher;

/// <summary>Скачивает Minecraft 1.21.11, Fabric, Fabric API, Java 21, кладёт мод untilits и запускает игру (офлайн-ник).</summary>
public sealed class Installer
{
    readonly string McVersion;
    readonly Settings cfg;
    readonly Action<string> log;
    readonly IProgress<(string, double)> prog;
    static readonly HttpClient Http = MakeHttp();
    readonly string root = Settings.Root;

    static HttpClient MakeHttp()
    {
        var h = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
        h.DefaultRequestHeaders.UserAgent.ParseAdd("UntilitsLauncher/1.0");
        return h;
    }

    public Installer(Settings cfg, Action<string> log, IProgress<(string, double)> prog) { this.cfg = cfg; this.log = log; this.prog = prog; McVersion = cfg.Version; }

    string P(params string[] parts) => Path.Combine(new[] { root }.Concat(parts).ToArray());

    async Task<JsonNode> GetJson(string url) => JsonNode.Parse(await Http.GetStringAsync(url));

    async Task Download(string url, string path, string sha1 = null)
    {
        if (File.Exists(path) && (sha1 == null || Sha1(path) == sha1)) return;
        Directory.CreateDirectory(Path.GetDirectoryName(path));
        for (int attempt = 0; ; attempt++)
        {
            try
            {
                var tmp = path + ".part";
                using (var r = await Http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead))
                {
                    r.EnsureSuccessStatusCode();
                    await using var fs = File.Create(tmp);
                    await r.Content.CopyToAsync(fs);
                }
                if (sha1 != null && Sha1(tmp) != sha1) throw new Exception("Контрольная сумма не совпала: " + Path.GetFileName(path));
                File.Move(tmp, path, true);
                return;
            }
            catch when (attempt < 2) { await Task.Delay(800); }
        }
    }

    static string Sha1(string path)
    {
        using var s = File.OpenRead(path);
        return Convert.ToHexString(SHA1.HashData(s)).ToLowerInvariant();
    }

    static bool RuleAllows(JsonNode rules)
    {
        if (rules == null) return true;
        bool allowed = false;
        foreach (var r in rules.AsArray())
        {
            bool match = true;
            var os = r["os"];
            if (os != null)
            {
                string name = (string)os["name"];
                if (name != null && name != "windows") match = false;
                string arch = (string)os["arch"];
                if (arch != null && arch != "x86" && Environment.Is64BitOperatingSystem) match = false;
            }
            if (r["features"] != null) match = false; // демо/кастомное разрешение и т.п. не включаем
            if (match) allowed = (string)r["action"] == "allow";
        }
        return allowed;
    }

    public Process PrepareAndLaunch()
    {
        return PrepareAndLaunchAsync().GetAwaiter().GetResult();
    }

    async Task<Process> PrepareAndLaunchAsync()
    {
        Directory.CreateDirectory(root);
        string vdir = P("versions", McVersion);
        string vanillaFile = Path.Combine(vdir, "vanilla.json"), fabricFile = Path.Combine(vdir, "fabric.json"), okFile = Path.Combine(vdir, "ready.ok");
        bool ready = File.Exists(okFile) && File.Exists(vanillaFile) && File.Exists(fabricFile);
        JsonNode vanilla, fabric;
        if (ready)
        {
            log("Версия уже установлена, быстрый запуск");
            vanilla = JsonNode.Parse(File.ReadAllText(vanillaFile));
            fabric = JsonNode.Parse(File.ReadAllText(fabricFile));
        }
        else
        {
            prog.Report(("Получаем список версий…", 2));
            var manifest = await GetJson("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
            var entry = manifest["versions"].AsArray().FirstOrDefault(v => (string)v["id"] == McVersion) ?? throw new Exception("Версия не найдена: " + McVersion);
            vanilla = await GetJson(entry["url"].ToString());
            prog.Report(("Получаем Fabric…", 4));
            var loaders = await GetJson($"https://meta.fabricmc.net/v2/versions/loader/{McVersion}");
            string loader = loaders.AsArray().FirstOrDefault(l => (bool)l["loader"]["stable"])?["loader"]["version"].ToString() ?? throw new Exception("Fabric недоступен для " + McVersion);
            fabric = await GetJson($"https://meta.fabricmc.net/v2/versions/loader/{McVersion}/{loader}/profile/json");
            Directory.CreateDirectory(vdir);
            File.WriteAllText(vanillaFile, vanilla.ToJsonString());
            File.WriteAllText(fabricFile, fabric.ToJsonString());
            log($"Minecraft {McVersion}, Fabric Loader {loader}");
        }

        string javaExe = await EnsureJava();

        // клиент
        prog.Report(("Клиент Minecraft…", 12));
        string clientJar = P("versions", McVersion, McVersion + ".jar");
        var cl = vanilla["downloads"]["client"];
        if (!ready) await Download((string)cl["url"], clientJar, (string)cl["sha1"]);

        // библиотеки
        var libs = new List<(string name, string path, string url, string sha1)>();
        foreach (var lib in vanilla["libraries"].AsArray())
        {
            if (!RuleAllows(lib["rules"])) continue;
            var art = lib["downloads"]?["artifact"];
            if (art == null) continue;
            libs.Add(((string)lib["name"], (string)art["path"], (string)art["url"], (string)art["sha1"]));
        }
        foreach (var lib in fabric["libraries"].AsArray())
        {
            string name = (string)lib["name"];
            string baseUrl = (string)lib["url"] ?? "https://maven.fabricmc.net/";
            string path = MavenPath(name);
            libs.Add((name, path, baseUrl.TrimEnd('/') + "/" + path, null));
        }
        // дубликаты (group:artifact): побеждает последняя запись (Fabric)
        var uniq = new Dictionary<string, (string name, string path, string url, string sha1)>();
        foreach (var l in libs)
        {
            var parts = l.name.Split(':');
            string key = parts[0] + ":" + parts[1] + (parts.Length > 3 ? ":" + parts[3] : "");
            uniq[key] = l;
        }
        int done = 0, total = uniq.Count;
        if (!ready) await Parallel.ForEachAsync(uniq.Values, new ParallelOptions { MaxDegreeOfParallelism = 8 }, async (l, _) =>
        {
            await Download(l.url, P("libraries", l.path), l.sha1);
            int d = Interlocked.Increment(ref done);
            prog.Report(($"Библиотеки {d}/{total}", 15 + 25.0 * d / total));
        });

        // ресурсы
        prog.Report(("Ресурсы игры…", 40));
        string assetId = (string)vanilla["assetIndex"]["id"];
        string indexPath = P("assets", "indexes", assetId + ".json");
        if (!ready) await Download((string)vanilla["assetIndex"]["url"], indexPath, (string)vanilla["assetIndex"]["sha1"]);
        var index = JsonNode.Parse(File.ReadAllText(indexPath));
        var objects = index["objects"].AsObject().Select(kv => (string)kv.Value["hash"]).Distinct().ToList();
        int ad = 0;
        if (!ready) await Parallel.ForEachAsync(objects, new ParallelOptions { MaxDegreeOfParallelism = 16 }, async (hash, _) =>
        {
            string h2 = hash.Substring(0, 2);
            await Download($"https://resources.download.minecraft.net/{h2}/{hash}", P("assets", "objects", h2, hash), hash);
            int d = Interlocked.Increment(ref ad);
            if (d % 50 == 0 || d == objects.Count) prog.Report(($"Ресурсы {d}/{objects.Count}", 40 + 45.0 * d / objects.Count));
        });

        if (!ready) File.WriteAllText(okFile, DateTime.UtcNow.ToString("O"));

        // моды
        prog.Report(("Моды…", 87));
        string mods = P("game", "mods");
        Directory.CreateDirectory(mods);
        if (McVersion != "1.21.11") try { File.Delete(Path.Combine(mods, "untilits.jar")); } catch { }
        await EnsureFabricApi(mods);
        if (McVersion == "1.21.11")
        using (var res = Assembly.GetExecutingAssembly().GetManifestResourceStream("untilits.jar"))
        {
            if (res == null) throw new Exception("Мод untilits не найден внутри лаунчера");
            await using var fs = File.Create(Path.Combine(mods, "untilits.jar"));
            await res.CopyToAsync(fs);
        }
        if (McVersion == "1.21.11") log("Мод untilits установлен"); else log("Мод untilits собран под 1.21.11 и для этой версии не ставится");

        // запуск
        prog.Report(("Запуск…", 95));
        string gameDir = P("game");
        string natives = P("natives");
        Directory.CreateDirectory(natives);
        var cp = new List<string>();
        foreach (var l in uniq.Values) cp.Add(P("libraries", l.path));
        cp.Add(clientJar);
        string classpath = string.Join(";", cp);

        string uuid = OfflineUuid(cfg.Nick);
        var vars = new Dictionary<string, string>
        {
            ["auth_player_name"] = cfg.Nick, ["version_name"] = McVersion, ["game_directory"] = gameDir,
            ["assets_root"] = P("assets"), ["assets_index_name"] = assetId, ["auth_uuid"] = uuid,
            ["auth_access_token"] = "0", ["clientid"] = "", ["auth_xuid"] = "", ["user_type"] = "legacy",
            ["version_type"] = "release", ["classpath"] = classpath, ["natives_directory"] = natives,
            ["launcher_name"] = "UntilitsLauncher", ["launcher_version"] = "1.0", ["classpath_separator"] = ";",
            ["library_directory"] = P("libraries"),
        };

        var args = new List<string>();
        args.Add($"-Xmx{cfg.RamGb}G");
        args.Add($"-Xms{Math.Min(cfg.RamGb, 2)}G");
        if (cfg.Optimized) args.AddRange(new[]
        {
            "-XX:+UseG1GC", "-XX:+ParallelRefProcEnabled", "-XX:MaxGCPauseMillis=200", "-XX:+UnlockExperimentalVMOptions",
            "-XX:+DisableExplicitGC", "-XX:+AlwaysPreTouch", "-XX:G1NewSizePercent=30", "-XX:G1MaxNewSizePercent=40",
            "-XX:G1HeapRegionSize=8M", "-XX:G1ReservePercent=20", "-XX:G1HeapWastePercent=5", "-XX:G1MixedGCCountTarget=4",
            "-XX:InitiatingHeapOccupancyPercent=15", "-XX:G1MixedGCLiveThresholdPercent=90", "-XX:G1RSetUpdatingPauseTimePercent=5",
            "-XX:SurvivorRatio=32", "-XX:+PerfDisableSharedMem", "-XX:MaxTenuringThreshold=1",
        });
        args.AddRange(Expand(vanilla["arguments"]["jvm"], vars));
        args.AddRange(Expand(fabric["arguments"]?["jvm"], vars));
        args.Add((string)fabric["mainClass"]);
        args.AddRange(Expand(vanilla["arguments"]["game"], vars));
        args.AddRange(Expand(fabric["arguments"]?["game"], vars));
        if (cfg.Fullscreen) args.Add("--fullscreen");
        if (!string.IsNullOrWhiteSpace(cfg.ExtraJvm)) args.InsertRange(2, cfg.ExtraJvm.Split(' ', StringSplitOptions.RemoveEmptyEntries));

        var psi = new ProcessStartInfo(javaExe) { WorkingDirectory = gameDir, UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true, CreateNoWindow = true };
        foreach (var a in args) psi.ArgumentList.Add(a);
        Directory.CreateDirectory(gameDir);
        var proc = new Process { StartInfo = psi, EnableRaisingEvents = true };
        proc.OutputDataReceived += (_, e) => { if (e.Data != null) log(e.Data); };
        proc.ErrorDataReceived += (_, e) => { if (e.Data != null) log(e.Data); };
        proc.Start();
        proc.BeginOutputReadLine();
        proc.BeginErrorReadLine();
        log("Игра запущена, PID " + proc.Id);
        return proc;
    }

    static IEnumerable<string> Expand(JsonNode arr, Dictionary<string, string> vars)
    {
        var res = new List<string>();
        if (arr == null) return res;
        foreach (var a in arr.AsArray())
        {
            if (a is JsonValue)
            {
                res.Add(Sub((string)a, vars));
            }
            else if (a is JsonObject o)
            {
                if (!RuleAllows(o["rules"])) continue;
                var v = o["value"];
                if (v is JsonArray va) foreach (var x in va) res.Add(Sub((string)x, vars));
                else if (v != null) res.Add(Sub((string)v, vars));
            }
        }
        return res;
    }

    static string Sub(string s, Dictionary<string, string> vars)
    {
        foreach (var kv in vars) s = s.Replace("${" + kv.Key + "}", kv.Value);
        return s;
    }

    static string MavenPath(string name)
    {
        var p = name.Split(':');
        string group = p[0].Replace('.', '/');
        string file = p[1] + "-" + p[2] + (p.Length > 3 ? "-" + p[3] : "") + ".jar";
        return $"{group}/{p[1]}/{p[2]}/{file}";
    }

    static string OfflineUuid(string nick)
    {
        var h = MD5.HashData(Encoding.UTF8.GetBytes("OfflinePlayer:" + nick));
        h[6] = (byte)((h[6] & 0x0f) | 0x30);
        h[8] = (byte)((h[8] & 0x3f) | 0x80);
        string x = Convert.ToHexString(h).ToLowerInvariant();
        return $"{x[..8]}-{x.Substring(8, 4)}-{x.Substring(12, 4)}-{x.Substring(16, 4)}-{x[20..]}";
    }

    async Task EnsureFabricApi(string mods)
    {
        foreach (var f in Directory.GetFiles(mods, "fabric-api*.jar")) { log("Fabric API уже есть: " + Path.GetFileName(f)); return; }
        var versions = await GetJson($"https://api.modrinth.com/v2/project/fabric-api/version?game_versions=%5B%22{McVersion}%22%5D&loaders=%5B%22fabric%22%5D");
        var file = versions.AsArray().First()["files"].AsArray().First(f => (bool)f["primary"]);
        string name = (string)file["filename"];
        log("Скачиваем " + name);
        await Download((string)file["url"], Path.Combine(mods, name));
    }

    async Task<string> EnsureJava()
    {
        string local = P("runtime", "jre21");
        string exe = Path.Combine(local, "bin", "javaw.exe");
        string javaw = Path.Combine(local, "bin", "java.exe");
        if (File.Exists(javaw)) return javaw;
        prog.Report(("Скачиваем Java 21…", 6));
        log("Java 21 не найдена, скачиваем Temurin JRE 21");
        string zip = P("runtime", "jre21.zip");
        await Download("https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse", zip);
        string tmp = P("runtime", "tmp");
        if (Directory.Exists(tmp)) Directory.Delete(tmp, true);
        ZipFile.ExtractToDirectory(zip, tmp);
        string inner = Directory.GetDirectories(tmp).First();
        if (Directory.Exists(local)) Directory.Delete(local, true);
        Directory.Move(inner, local);
        Directory.Delete(tmp, true);
        File.Delete(zip);
        if (!File.Exists(javaw)) throw new Exception("Не удалось установить Java 21");
        return javaw;
    }
}
