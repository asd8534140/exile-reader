// 啟動診斷：每個啟動階段寫進 %APPDATA%\PoePet\startup.log；啟動失敗時顯示中文錯誤，而不是靜默消失。
using System;
using System.IO;
using System.Text;
using System.Windows.Forms;

namespace PoePet
{
    public static class Diag
    {
        static readonly object gate = new object();
        static bool shown;
        public static string LogPath { get { return Path.Combine(Settings.Dir, "startup.log"); } }

        public static void Step(string msg)
        {
            try
            {
                lock (gate)
                {
                    string p = LogPath;
                    if (File.Exists(p) && new FileInfo(p).Length > 300000) File.Delete(p);
                    File.AppendAllText(p, DateTime.Now.ToString("HH:mm:ss.fff") + " [" + System.Diagnostics.Process.GetCurrentProcess().Id + "] " + msg + "\r\n", Encoding.UTF8);
                }
            }
            catch (Exception) { }
        }

        public static void Header(string[] args)
        {
            try
            {
                Step("==== PoePet 啟動 " + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + " args=[" + string.Join(" ", args) + "]");
                Step("exe=" + System.Reflection.Assembly.GetExecutingAssembly().Location);
                Step("baseDir=" + AppDomain.CurrentDomain.BaseDirectory);
                Step("OS=" + Environment.OSVersion + " 64bitOS=" + Environment.Is64BitOperatingSystem + " 64bitProc=" + Environment.Is64BitProcess);
                Step("CLR=" + Environment.Version + " interactive=" + Environment.UserInteractive + " user=" + Environment.UserName);
                string assets = SpriteForm.FindAssetDir();
                Step("assetDir=" + (assets ?? "(找不到 pet\\manifest.json)"));
                try { Step("screens=" + Screen.AllScreens.Length + " primary=" + Screen.PrimaryScreen.Bounds + " dpiScale=" + SpriteForm.DpiScale()); } catch (Exception ex) { Step("screens 讀取失敗：" + ex.Message); }
            }
            catch (Exception) { }
        }

        /// <summary>記錄並顯示一次中文錯誤視窗（避免連環彈窗）。</summary>
        public static void Fatal(string where, Exception ex, bool exitAfter)
        {
            Step("錯誤 " + where + ": " + ex.GetType().Name + ": " + ex.Message + "\r\n" + ex.StackTrace);
            Log.Error(where, ex);
            bool already;
            lock (gate) { already = shown; shown = true; }
            if (already) return;
            string hint = Explain(ex);
            string text = "POE 桌寵" + (exitAfter ? "無法啟動" : "發生錯誤") + "。\n\n原因：" + hint + "\n\n詳細紀錄：\n" + LogPath + "\n\n請把這個檔案（startup.log 與 error.log）交給開發者。";
            try { MessageBox.Show(text, "POE 桌寵", MessageBoxButtons.OK, MessageBoxIcon.Error); } catch (Exception) { }
        }

        public static string Explain(Exception ex)
        {
            string m = ex.GetType().Name + " " + ex.Message;
            if (ex is FileNotFoundException || ex is DirectoryNotFoundException) return "找不到必要檔案（" + ex.Message + "）。請確認 pet 資料夾和 PoePet.exe 放在一起，且壓縮檔已完整解壓。";
            if (ex is BadImageFormatException) return "程式檔案損毀或與這台電腦不相容。請重新下載完整的壓縮檔。";
            if (ex is UnauthorizedAccessException) return "沒有權限讀寫檔案（" + ex.Message + "）。請不要把程式放在受保護的資料夾。";
            if (ex is System.ComponentModel.Win32Exception) return "Windows 視窗功能初始化失敗（" + ex.Message + "）。";
            if (ex is TypeInitializationException || ex is InvalidOperationException) return "程式初始化失敗（" + m + "）。";
            if (ex is OutOfMemoryException) return "記憶體不足。";
            return m;
        }
    }
}
