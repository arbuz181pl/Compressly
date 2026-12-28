// Compressly for Windows: the editor from docs/ in its own window, shown by the
// WebView2 that Windows already has. Everything is inside this one .exe.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Runtime.CompilerServices;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

[assembly: AssemblyTitle("Compressly")]
[assembly: AssemblyProduct("Compressly")]
[assembly: AssemblyDescription("Cut, caption and shrink videos")]
[assembly: AssemblyVersion("1.2.0.0")]
[assembly: AssemblyFileVersion("1.2.0.0")]

static class Program
{
    [STAThread]
    static void Main()
    {
        AppDomain.CurrentDomain.AssemblyResolve += delegate(object sender, ResolveEventArgs e)
        {
            byte[] dll = Files.Read("lib/" + new AssemblyName(e.Name).Name + ".dll");
            return dll == null ? null : Assembly.Load(dll);
        };
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Run();
    }

    // Kept apart, so the WebView2 types are only looked up once the resolver is in place.
    [MethodImpl(MethodImplOptions.NoInlining)]
    static void Run() { Application.Run(new MainWindow()); }
}

/// <summary>Files packed into the .exe.</summary>
static class Files
{
    public static byte[] Read(string name)
    {
        using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
        {
            if (s == null) return null;
            var copy = new MemoryStream();
            s.CopyTo(copy);
            return copy.ToArray();
        }
    }
}

class MainWindow : Form
{
    // ".example" is reserved, so this can never be a real site.
    const string Home = "https://compressly.example/";

    static readonly Dictionary<string, string> Types = new Dictionary<string, string>
    {
        { ".html", "text/html; charset=utf-8" }, { ".js", "text/javascript; charset=utf-8" }, { ".mjs", "text/javascript; charset=utf-8" },
        { ".css", "text/css; charset=utf-8" }, { ".svg", "image/svg+xml" }, { ".png", "image/png" }, { ".ttf", "font/ttf" },
        { ".mp4", "video/mp4" }, { ".txt", "text/plain; charset=utf-8" },
    };

    readonly WebView2 view = new WebView2();
    readonly NotifyIcon tray = new NotifyIcon();

    public MainWindow()
    {
        Text = "Compressly";
        BackColor = ColorTranslator.FromHtml("#8ed8ff");
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        AutoScaleMode = AutoScaleMode.Dpi;
        MinimumSize = new Size(420, 560);
        Rectangle room = Screen.PrimaryScreen.WorkingArea;
        Size = new Size(Math.Min(1280, room.Width), Math.Min(860, room.Height));
        StartPosition = FormStartPosition.CenterScreen;
        view.Dock = DockStyle.Fill;
        view.DefaultBackgroundColor = BackColor;
        Controls.Add(view);
        tray.Icon = Icon;
        tray.Text = "Compressly";
        tray.BalloonTipClicked += delegate { Activate(); };
        tray.BalloonTipClosed += delegate { tray.Visible = false; };
        Shown += async delegate { await Start(); };
        FormClosed += delegate { tray.Dispose(); };
    }

    async Task Start()
    {
        try
        {
            string folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Compressly");
            string loader = Path.Combine(folder, "WebView2Loader.dll");
            byte[] dll = Files.Read("lib/WebView2Loader.dll");
            Directory.CreateDirectory(folder);
            if (!File.Exists(loader) || new FileInfo(loader).Length != dll.Length) File.WriteAllBytes(loader, dll);
            CoreWebView2Environment.SetLoaderDllFolderPath(folder);
            CoreWebView2Environment environment = await CoreWebView2Environment.CreateAsync(null, Path.Combine(folder, "Data"));
            await view.EnsureCoreWebView2Async(environment);
        }
        catch (WebView2RuntimeNotFoundException)
        {
            if (MessageBox.Show(this, "Compressly needs Microsoft Edge WebView2, which is missing on this computer.\n\nOpen Microsoft's download page?",
                "Compressly", MessageBoxButtons.YesNo, MessageBoxIcon.Information) == DialogResult.Yes)
                Process.Start("https://developer.microsoft.com/microsoft-edge/webview2/");
            Close();
            return;
        }
        catch (Exception e)
        {
            MessageBox.Show(this, "Compressly could not start.\n\n" + e.Message, "Compressly", MessageBoxButtons.OK, MessageBoxIcon.Error);
            Close();
            return;
        }

        CoreWebView2 web = view.CoreWebView2;
        web.Settings.AreDefaultContextMenusEnabled = false;
        web.Settings.IsStatusBarEnabled = false;
        web.Settings.IsZoomControlEnabled = false;
        web.Settings.AreBrowserAcceleratorKeysEnabled = false;
        web.Settings.AreDevToolsEnabled = false;
        web.AddWebResourceRequestedFilter(Home + "*", CoreWebView2WebResourceContext.All);
        web.WebResourceRequested += Serve;
        web.DownloadStarting += Save;
        web.PermissionRequested += delegate(object s, CoreWebView2PermissionRequestedEventArgs e) { e.State = CoreWebView2PermissionState.Deny; };
        web.NewWindowRequested += delegate(object s, CoreWebView2NewWindowRequestedEventArgs e) { e.Handled = true; OpenOutside(e.Uri); };
        web.NavigationStarting += delegate(object s, CoreWebView2NavigationStartingEventArgs e)
        {
            if (e.Uri.StartsWith(Home, StringComparison.Ordinal)) return;
            e.Cancel = true;
            OpenOutside(e.Uri);
        };
        web.Navigate(Home);
    }

    static void OpenOutside(string address)
    {
        if (address.StartsWith(Home, StringComparison.Ordinal))
        {
            // A licence text from inside the .exe: opened in the usual text editor.
            string path = new Uri(address).AbsolutePath.TrimStart('/');
            byte[] text = Files.Read("site/" + path);
            if (text == null || !path.EndsWith(".txt", StringComparison.Ordinal)) return;
            string copy = Path.Combine(Path.GetTempPath(), "Compressly-" + Path.GetFileName(path));
            File.WriteAllBytes(copy, text);
            Process.Start(copy);
            return;
        }
        if (address.StartsWith("https://", StringComparison.Ordinal)) Process.Start(address);
    }

    void Serve(object sender, CoreWebView2WebResourceRequestedEventArgs e)
    {
        string path = Uri.UnescapeDataString(new Uri(e.Request.Uri).AbsolutePath).TrimStart('/');
        if (path.Length == 0) path = "index.html";
        byte[] data = Files.Read("site/" + path);
        string type;
        if (!Types.TryGetValue(Path.GetExtension(path), out type)) type = "application/octet-stream";
        e.Response = data == null
            ? view.CoreWebView2.Environment.CreateWebResourceResponse(null, 404, "Not Found", "")
            : view.CoreWebView2.Environment.CreateWebResourceResponse(new MemoryStream(data), 200, "OK", "Content-Type: " + type + "\r\nCache-Control: no-store");
    }

    /// <summary>Asks where to save, and tells the page what really happened to the file.</summary>
    void Save(object sender, CoreWebView2DownloadStartingEventArgs e)
    {
        CoreWebView2Deferral wait = e.GetDeferral();
        e.Handled = true;
        // After this event returns; a dialog inside it would freeze the page.
        BeginInvoke((Action)delegate
        {
            using (wait)
            {
                string name = Path.GetFileName(e.ResultFilePath), ending = Path.GetExtension(name);
                using (var ask = new SaveFileDialog { FileName = name, Filter = ending.TrimStart('.').ToUpperInvariant() + "|*" + ending, DefaultExt = ending, OverwritePrompt = true })
                {
                    if (ask.ShowDialog(this) != DialogResult.OK) { e.Cancel = true; Tell("cancelled", ""); return; }
                    e.ResultFilePath = ask.FileName;
                }
                string saved = Path.GetFileName(e.ResultFilePath);
                CoreWebView2DownloadOperation work = e.DownloadOperation;
                work.StateChanged += delegate
                {
                    if (work.State == CoreWebView2DownloadState.Completed)
                    {
                        Tell("saved", saved);
                        Notify("Saved", saved, ToolTipIcon.Info);
                    }
                    else if (work.State == CoreWebView2DownloadState.Interrupted)
                    {
                        bool full = work.InterruptReason == CoreWebView2DownloadInterruptReason.FileNoSpace;
                        Tell(full ? "full" : "failed", saved);
                        Notify("Could not save", saved, ToolTipIcon.Error);
                    }
                };
            }
        });
    }

    void Tell(string what, string name)
    {
        string safe = name.Replace("\\", "\\\\").Replace("\"", "\\\"");
        view.CoreWebView2.PostWebMessageAsJson("{\"what\":\"" + what + "\",\"name\":\"" + safe + "\"}");
    }

    /// <summary>A Windows notification, only when the window is not being looked at.</summary>
    void Notify(string title, string text, ToolTipIcon icon)
    {
        if (ActiveForm == this) return;
        tray.Visible = true;
        tray.ShowBalloonTip(5000, title, text, icon);
    }
}
