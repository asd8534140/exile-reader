using System;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

namespace PoePet
{
    /// <summary>
    /// 事件式剪貼簿監聽（AddClipboardFormatListener）：平常完全不輪詢、不耗 CPU，
    /// 只有剪貼簿真的變動時才醒來，檢查是不是 POE 裝備文字。
    /// </summary>
    public class ClipboardWatcher : NativeWindow, IDisposable
    {
        public event Action<string> ItemTextCopied;
        readonly System.Windows.Forms.Timer debounce = new System.Windows.Forms.Timer();

        public ClipboardWatcher()
        {
            var cp = new CreateParams();
            cp.Parent = Native.HWND_MESSAGE;          // 訊息專用視窗：沒有畫面、不會被 Alt+Tab 看到
            CreateHandle(cp);
            Native.AddClipboardFormatListener(Handle);
            debounce.Interval = 60;
            debounce.Tick += delegate { debounce.Stop(); Read(); };
        }

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Native.WM_CLIPBOARDUPDATE) { debounce.Stop(); debounce.Start(); }
            base.WndProc(ref m);
        }

        void Read()
        {
            string text = null;
            for (int i = 0; i < 6 && text == null; i++)
            {
                try
                {
                    if (!Clipboard.ContainsText()) return;
                    text = Clipboard.GetText(TextDataFormat.UnicodeText);
                }
                catch (ExternalException) { Thread.Sleep(25); }   // 剪貼簿被別的程式暫時鎖住
                catch (Exception) { return; }
            }
            if (string.IsNullOrEmpty(text) || !ItemParser.LooksLikeItem(text)) return;
            // 同一件裝備連按 Ctrl+C 也要重新查價，所以不做重複過濾（debounce 已合併同一次複製的多個事件）
            Action<string> h = ItemTextCopied;
            if (h != null) h(text);
        }

        public void Dispose()
        {
            debounce.Stop();
            if (Handle != IntPtr.Zero) { Native.RemoveClipboardFormatListener(Handle); DestroyHandle(); }
        }
    }
}
