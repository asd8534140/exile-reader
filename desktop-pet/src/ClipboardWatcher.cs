using System;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace PoePet
{
    /// <summary>
    /// 事件式剪貼簿監聽（AddClipboardFormatListener）：平常完全不輪詢，只有剪貼簿真的變動時才醒來。
    /// 防呆：debounce 合併連續事件；剪貼簿被別的程式占用時以計時器重試（不睡眠、不卡 UI），
    /// 重試用盡就靜默放棄；非 POE 文字、重複文字都在 CopyGate 被擋掉，不會彈窗也不會查價。
    /// </summary>
    public class ClipboardWatcher : NativeWindow, IDisposable
    {
        public event Action<string> ItemTextCopied;
        public readonly CopyGate Gate = new CopyGate();
        readonly System.Windows.Forms.Timer debounce = new System.Windows.Forms.Timer();
        int retries;
        bool reading;

        public ClipboardWatcher()
        {
            var cp = new CreateParams();
            cp.Parent = Native.HWND_MESSAGE;          // 訊息專用視窗：沒有畫面、不可被啟用、不會在 Alt+Tab
            CreateHandle(cp);
            Native.AddClipboardFormatListener(Handle);
            debounce.Interval = 80;
            debounce.Tick += delegate { debounce.Stop(); Read(); };
        }

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Native.WM_CLIPBOARDUPDATE) { retries = 0; debounce.Stop(); debounce.Interval = 80; debounce.Start(); }
            base.WndProc(ref m);
        }

        void Read()
        {
            if (reading) return;
            reading = true;
            try
            {
                string text = null;
                try
                {
                    if (!Clipboard.ContainsText()) return;
                    text = Clipboard.GetText(TextDataFormat.UnicodeText);
                }
                catch (ExternalException)
                {
                    // 剪貼簿暫時被占用：稍後再試，最多 6 次，之後靜默放棄
                    if (++retries <= 6) { debounce.Interval = 120; debounce.Start(); }
                    return;
                }
                catch (Exception) { return; }
                retries = 0;
                if (!Gate.Accept(text)) return;
                Action<string> h = ItemTextCopied;
                if (h != null)
                {
                    try { h(text); }
                    catch (Exception ex) { Log.Error("ItemTextCopied", ex); }
                }
            }
            finally { reading = false; }
        }

        public void Dispose()
        {
            debounce.Stop();
            if (Handle != IntPtr.Zero) { Native.RemoveClipboardFormatListener(Handle); DestroyHandle(); }
        }
    }
}
