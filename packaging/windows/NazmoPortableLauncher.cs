using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;

static class Program {
    [STAThread]
    static void Main(string[] args) {
        string tag = "__NAZMO_TAG__";
        string baseDir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Nazmo",
            "portable"
        );
        string appDir = Path.Combine(baseDir, tag);
        string exePath = Path.Combine(appDir, "Nazmo", "Nazmo.exe");
        if (!File.Exists(exePath)) {
            Directory.CreateDirectory(baseDir);
            string tmpDir = appDir + ".tmp." + Guid.NewGuid().ToString("N");
            string tmpZip = tmpDir + ".zip";
            try {
                using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("nazmo.zip"))
                using (FileStream fs = File.Create(tmpZip)) {
                    s.CopyTo(fs);
                }
                ZipFile.ExtractToDirectory(tmpZip, tmpDir);
                File.Delete(tmpZip);
                if (Directory.Exists(appDir)) Directory.Delete(appDir, true);
                Directory.Move(tmpDir, appDir);
            } catch {
                try { if (File.Exists(tmpZip)) File.Delete(tmpZip); } catch {}
                try { if (Directory.Exists(tmpDir)) Directory.Delete(tmpDir, true); } catch {}
                if (!File.Exists(exePath)) throw;
            }
            try {
                foreach (string d in Directory.GetDirectories(baseDir)) {
                    if (!string.Equals(d, appDir, StringComparison.OrdinalIgnoreCase)) {
                        try { Directory.Delete(d, true); } catch {}
                    }
                }
            } catch {}
        }
        var psi = new ProcessStartInfo(exePath) {
            WorkingDirectory = Path.GetDirectoryName(exePath),
            UseShellExecute = false,
            CreateNoWindow = true,
            Arguments = string.Join(" ", Array.ConvertAll(args, a => "\"" + a.Replace("\"", "\\\"") + "\""))
        };
        Process.Start(psi);
    }
}
