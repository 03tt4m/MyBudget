using System;
using System.Diagnostics;
using System.IO;
using System.Text;

class LightWrapper {
    static int Main(string[] args) {
        string baseDir = AppDomain.CurrentDomain.BaseDirectory;
        string origExe = Path.Combine(baseDir, "light_orig.exe");
        
        var sb = new StringBuilder();
        sb.Append("-sval ");
        for (int i = 0; i < args.Length; i++) {
            string arg = args[i];
            if (arg.Contains(" ") || arg.Contains("\"")) {
                sb.Append("\"").Append(arg.Replace("\"", "\\\"")).Append("\" ");
            } else {
                sb.Append(arg).Append(" ");
            }
        }

        var psi = new ProcessStartInfo {
            FileName = origExe,
            Arguments = sb.ToString().TrimEnd(),
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };

        using (var proc = Process.Start(psi)) {
            proc.OutputDataReceived += (s, e) => { if (e.Data != null) Console.WriteLine(e.Data); };
            proc.ErrorDataReceived += (s, e) => { if (e.Data != null) Console.Error.WriteLine(e.Data); };
            proc.BeginOutputReadLine();
            proc.BeginErrorReadLine();
            proc.WaitForExit();
            return proc.ExitCode;
        }
    }
}
