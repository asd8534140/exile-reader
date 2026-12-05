using System;

namespace PoePet
{
    /// <summary>
    /// 剪貼簿防呆（純邏輯，可單元測試）：
    /// 一般文字／網址／空白／非 POE 內容直接拒絕；同一段文字在短時間內重複只處理一次；
    /// 連續不同裝備只處理「最新一件」的節奏由呼叫端的 debounce 與查價節流負責。
    /// </summary>
    public class CopyGate
    {
        public int DuplicateWindowMs = 1500;
        public Func<DateTime> Now = delegate { return DateTime.UtcNow; };
        string lastText = "";
        DateTime lastAt = DateTime.MinValue;

        public bool Accept(string text)
        {
            if (string.IsNullOrWhiteSpace(text)) return false;
            if (!ItemParser.LooksLikeItem(text)) return false;
            DateTime now = Now();
            if (text == lastText && (now - lastAt).TotalMilliseconds < DuplicateWindowMs) return false;
            lastText = text; lastAt = now;
            return true;
        }
    }

    /// <summary>極簡錯誤紀錄：只記訊息與堆疊，並遮蔽連線碼；檔案過大時截斷。</summary>
    public static class Log
    {
        public static string Secret = "";

        public static void Error(string where, Exception ex)
        {
            try
            {
                string text = DateTime.Now.ToString("s") + " " + where + ": " + ex.GetType().Name + ": " + ex.Message + "\r\n" + ex.StackTrace + "\r\n";
                if (Secret.Length >= 6) text = text.Replace(Secret, "***");
                string path = System.IO.Path.Combine(Settings.Dir, "error.log");
                if (System.IO.File.Exists(path) && new System.IO.FileInfo(path).Length > 200000) System.IO.File.Delete(path);
                System.IO.File.AppendAllText(path, text, System.Text.Encoding.UTF8);
            }
            catch (Exception) { }
        }
    }
}
