// 橘髮女僕桌寵（orange-maid）播放引擎。移植自 Android 1.29.12：
//   SpriteManifest.java（manifest／時間軸）、PetSprite.java（播放、保留上一幀防閃爍）、PetMath.java。
// 素材 = data/pet/*.png（由原 WebP 圖集無損轉換）＋ manifest.json（rect／duration_ms／定位點原封不動）。
// 圖集按需載入、LRU 有限快取（預設 6 頁 ≈ 21 MB），不會一次把 39 頁全解到記憶體。
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Threading;
using System.Web.Script.Serialization;

namespace PoePet
{
    public class SpriteFrame
    {
        public int Page, X, Y, W, H, Ms;
    }

    public class SpriteAction
    {
        public string Id = "", Mode = "loop", Source = "";
        public List<string> Pages = new List<string>();
        public List<SpriteFrame> Frames = new List<SpriteFrame>();
        public long TotalMs;
    }

    public class SpriteManifest
    {
        public int Tile = 192, Height = 192, AnchorX = 96, AnchorY = 180;
        public string IdleId = "idle";
        public List<string> Order = new List<string>();
        public Dictionary<string, SpriteAction> Actions = new Dictionary<string, SpriteAction>();
        public const long TapMs = 500;

        public static SpriteManifest Parse(string json)
        {
            var ser = new JavaScriptSerializer(); ser.MaxJsonLength = int.MaxValue; ser.RecursionLimit = 100;
            var root = ser.DeserializeObject(json) as Dictionary<string, object>;
            if (root == null || Convert.ToInt32(root["schema_version"]) != 1) throw new InvalidDataException("不支援的動畫清單版本");
            var tile = (System.Collections.IList)root["tile_px"]; var anchor = (System.Collections.IList)root["anchor_px"];
            var m = new SpriteManifest();
            m.Tile = Convert.ToInt32(tile[0]); m.Height = Convert.ToInt32(tile[1]);
            m.AnchorX = Convert.ToInt32(anchor[0]); m.AnchorY = Convert.ToInt32(anchor[1]);
            var actions = (Dictionary<string, object>)root["actions"];
            foreach (KeyValuePair<string, object> kv in actions)
            {
                var a = (Dictionary<string, object>)kv.Value;
                var act = new SpriteAction(); act.Id = kv.Key; act.Mode = Convert.ToString(a["mode"]);
                if (a.ContainsKey("source")) act.Source = Convert.ToString(a["source"]);
                foreach (object p in (System.Collections.IList)a["pages"]) act.Pages.Add(Convert.ToString(((Dictionary<string, object>)p)["file"]));
                foreach (object o in (System.Collections.IList)a["frames"])
                {
                    var f = (Dictionary<string, object>)o; var r = (System.Collections.IList)f["rect"];
                    var fr = new SpriteFrame();
                    fr.Page = Convert.ToInt32(f["page"]);
                    fr.X = Convert.ToInt32(r[0]); fr.Y = Convert.ToInt32(r[1]); fr.W = Convert.ToInt32(r[2]); fr.H = Convert.ToInt32(r[3]);
                    fr.Ms = Math.Max(1, Convert.ToInt32(f["duration_ms"]));
                    act.Frames.Add(fr); act.TotalMs += fr.Ms;
                }
                if (act.Frames.Count > 0) { m.Actions[act.Id] = act; m.Order.Add(act.Id); }
            }
            return m;
        }

        public static SpriteManifest Load(string dir)
        {
            return Parse(File.ReadAllText(Path.Combine(dir, "manifest.json"), System.Text.Encoding.UTF8));
        }

        /// <summary>點擊 Q 彈：取同一動作連續 6 格（原 12 fps），共 500 ms（SpriteManifest.tapExcerpt）。</summary>
        public static SpriteAction TapExcerpt(SpriteAction original, int first)
        {
            int from = Math.Max(0, Math.Min(first, original.Frames.Count - 6));
            var tap = new SpriteAction(); tap.Id = original.Id; tap.Mode = "once";
            tap.Pages.AddRange(original.Pages);
            int n = Math.Min(6, original.Frames.Count - from);
            tap.Frames.AddRange(original.Frames.GetRange(from, n));
            tap.TotalMs = TapMs;
            return tap;
        }

        public static long PrefixDuration(SpriteAction a, int frames)
        {
            long d = 0; for (int i = 0; i < Math.Min(frames, a.Frames.Count); i++) d += a.Frames[i].Ms; return d;
        }

        /// <summary>elapsed 毫秒時的幀索引；once 播完回 -1，hold 停末格。</summary>
        public static int FrameAt(SpriteAction a, long elapsed)
        {
            long t = Math.Max(0, elapsed);
            if (a.Mode == "loop") t %= a.TotalMs;
            else if (t >= a.TotalMs) return a.Mode == "hold" ? a.Frames.Count - 1 : -1;
            long acc = 0;
            for (int i = 0; i < a.Frames.Count; i++) { acc += a.Frames[i].Ms; if (t < acc) return i; }
            return a.Frames.Count - 1;
        }

        public static long UntilNext(SpriteAction a, long elapsed)
        {
            long t = Math.Max(0, elapsed);
            if (a.Mode == "loop") t %= a.TotalMs;
            else if (t >= a.TotalMs) return a.Mode == "hold" ? long.MaxValue : 0;
            long acc = 0;
            foreach (SpriteFrame f in a.Frames) { acc += f.Ms; if (t < acc) return acc - t; }
            return 1;
        }
    }

    /// <summary>圖集頁面的有限 LRU 快取；背景執行緒按需解碼。</summary>
    public class PageCache : IDisposable
    {
        readonly string dir;
        readonly int capacity;
        readonly object gate = new object();
        readonly Dictionary<string, Bitmap> pages = new Dictionary<string, Bitmap>();
        readonly List<string> lru = new List<string>();
        readonly HashSet<string> loading = new HashSet<string>();
        int epoch;
        public bool Failed;
        public Action Loaded;      // 背景載入完成（在背景執行緒呼叫，呼叫端自行切回 UI）
        public bool Synchronous;   // 測試用：同步載入

        public PageCache(string dir, int capacity) { this.dir = dir; this.capacity = Math.Max(2, capacity); }
        public int Count { get { lock (gate) return pages.Count; } }

        public Bitmap Get(string name)
        {
            lock (gate)
            {
                Bitmap b;
                if (!pages.TryGetValue(name, out b)) return null;
                lru.Remove(name); lru.Add(name);
                return b;
            }
        }

        static Bitmap Decode(string path)
        {
            using (var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read))
            using (var tmp = new Bitmap(fs))
            {
                // 複製成獨立的 32bppArgb，之後不再鎖檔，也避免依賴串流存活
                var copy = new Bitmap(tmp.Width, tmp.Height, PixelFormat.Format32bppArgb);
                using (Graphics g = Graphics.FromImage(copy)) { g.CompositingMode = CompositingMode.SourceCopy; g.DrawImage(tmp, 0, 0, tmp.Width, tmp.Height); }
                return copy;
            }
        }

        /// <summary>要求載入（已有或載入中則略過）。keep：淘汰時要保留的頁面名稱。</summary>
        public void Request(string name, ICollection<string> keep)
        {
            lock (gate) { if (pages.ContainsKey(name) || !loading.Add(name)) return; }
            int token = epoch;
            WaitCallback work = delegate
            {
                Bitmap result = null;
                try { result = Decode(Path.Combine(dir, name)); } catch (Exception ex) { Log.Error("PageCache.Decode " + name, ex); }
                lock (gate)
                {
                    loading.Remove(name);
                    if (token != epoch) { if (result != null) result.Dispose(); return; }
                    if (result == null) Failed = true;
                    else
                    {
                        pages[name] = result; lru.Remove(name); lru.Add(name);
                        while (pages.Count > capacity)
                        {
                            string victim = null;
                            foreach (string n in lru) if (n != name && (keep == null || !keep.Contains(n))) { victim = n; break; }
                            if (victim == null) break;
                            lru.Remove(victim); pages[victim].Dispose(); pages.Remove(victim);
                        }
                    }
                }
                Action cb = Loaded; if (cb != null) cb();
            };
            if (Synchronous) work(null); else ThreadPool.QueueUserWorkItem(work);
        }

        /// <summary>記憶體吃緊或視窗隱藏：只留下 keep 內的頁面，其餘釋放。</summary>
        public void Trim(ICollection<string> keep)
        {
            lock (gate)
            {
                foreach (string n in new List<string>(pages.Keys))
                    if (keep == null || !keep.Contains(n)) { pages[n].Dispose(); pages.Remove(n); lru.Remove(n); }
            }
        }

        public void Dispose() { lock (gate) { epoch++; foreach (Bitmap b in pages.Values) b.Dispose(); pages.Clear(); lru.Clear(); } }
    }

    /// <summary>動作播放器：保留上一幀直到新動作第一幀就緒（防閃爍）；對應 PetSprite.java 非 Claude 包的路徑。</summary>
    public class PetSprite : IDisposable
    {
        public readonly SpriteManifest Manifest;
        public readonly PageCache Cache;
        SpriteAction action;
        bool once, finished, shortTap;
        long started = -1, previousDraw;
        int renderedFrame = -1;
        string lastPage = "";
        Bitmap lastBitmap;
        Rectangle lastSrc;
        readonly HashSet<string> wanted = new HashSet<string>();

        public PetSprite(SpriteManifest m, PageCache cache) { Manifest = m; Cache = cache; }

        public static PetSprite Open(string dir, int cachePages)
        {
            return new PetSprite(SpriteManifest.Load(dir), new PageCache(dir, cachePages));
        }

        public string IdleId { get { return Manifest.IdleId; } }
        public string ClickId { get { return "jelly_bounce"; } }
        public bool Failed { get { return Cache.Failed; } }
        public bool Finished { get { return finished; } }
        public bool Has(string id) { return Manifest.Actions.ContainsKey(id); }
        public string Resolve(string id) { return Has(id) ? id : IdleId; }
        public string CurrentId { get { return action == null ? "" : action.Id; } }

        public void Play(string id, long now, bool playOnce, bool tap)
        {
            SpriteAction next;
            if (!Manifest.Actions.TryGetValue(id, out next) && !Manifest.Actions.TryGetValue(IdleId, out next)) next = null;
            shortTap = tap && next != null && ClickId == next.Id;
            if (shortTap) next = SpriteManifest.TapExcerpt(next, 12);
            action = next;
            if (next == null) return;
            once = playOnce || next.Mode == "once";
            started = -1; previousDraw = now; renderedFrame = -1; finished = false;
            Request(next.Frames[0].Page);
        }

        string Following(int page)
        {
            if (page + 1 < action.Pages.Count) return action.Pages[page + 1];
            if (!once && action.Mode == "loop") return action.Pages[0];
            return action.Pages[page];
        }

        void Request(int page)
        {
            wanted.Clear();
            wanted.Add(action.Pages[page]); wanted.Add(Following(page));
            if (lastPage.Length > 0) wanted.Add(lastPage);
            foreach (string n in new List<string>(wanted)) if (n != lastPage || Cache.Get(n) == null) Cache.Request(n, wanted);
        }

        /// <summary>畫目前畫格到 dest；回傳距離下一次要重畫的毫秒（long.MaxValue＝不用再畫）。</summary>
        public long Draw(Graphics g, Rectangle dest, long now)
        {
            if (action == null) return 200;
            long elapsed = started < 0 ? 0 : now - started;
            if (shortTap && elapsed >= action.TotalMs)
            {
                Blit(g, dest); finished = true; return 0;
            }
            int last = action.Frames.Count - 1;
            int index = SpriteManifest.FrameAt(action, once ? Math.Min(elapsed, action.TotalMs - 1) : elapsed);
            SpriteFrame frame = action.Frames[index];
            string pageName = action.Pages[frame.Page];
            if (!wanted.Contains(pageName) || !wanted.Contains(Following(frame.Page))) Request(frame.Page);
            Bitmap page = Cache.Get(pageName);
            if (page != null)
            {
                if (started < 0) started = now;
                if (once && elapsed >= action.TotalMs)
                {
                    if (renderedFrame == last) finished = true;
                    else { elapsed = action.TotalMs - frame.Ms; started = now - elapsed; }
                }
                renderedFrame = index;
                lastBitmap = page; lastPage = pageName;
                lastSrc = new Rectangle(frame.X, frame.Y, frame.W, frame.H);
            }
            else if (started >= 0 && !shortTap) started += now - previousDraw;   // 圖還沒好：時間軸暫停，不跳格
            previousDraw = now;
            Blit(g, dest);
            if (page == null) return shortTap && started >= 0 ? Math.Max(16, Math.Min(33, action.TotalMs - elapsed)) : 125;
            if (finished) return 0;
            long next = once ? Math.Min(action.TotalMs - elapsed, SpriteManifest.UntilNext(action, elapsed)) : SpriteManifest.UntilNext(action, elapsed);
            return next == long.MaxValue ? long.MaxValue : Math.Max(16, next);
        }

        void Blit(Graphics g, Rectangle dest)
        {
            Bitmap b = lastBitmap;
            if (b == null) return;
            lock (this)
            {
                // 頁面可能剛被快取淘汰；只在 lastPage 仍在快取時繪製（lastPage 永遠在 keep 內，正常不會被淘汰）
                if (Cache.Get(lastPage) != b) return;
                using (var ia = new ImageAttributes())
                {
                    ia.SetWrapMode(WrapMode.TileFlipXY);
                    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                    g.CompositingMode = CompositingMode.SourceOver;
                    g.DrawImage(b, dest, lastSrc.X, lastSrc.Y, lastSrc.Width, lastSrc.Height, GraphicsUnit.Pixel, ia);
                }
            }
        }

        /// <summary>角色實際佔的範圍（去掉透明邊），換算到 dest；尚無畫格回 null。</summary>
        public RectangleF VisibleBounds(Rectangle dest)
        {
            Bitmap b = lastBitmap;
            if (b == null || lastSrc.IsEmpty || Cache.Get(lastPage) != b) return RectangleF.Empty;
            int x0 = lastSrc.Width, y0 = lastSrc.Height, x1 = -1, y1 = -1;
            int step = Math.Max(1, Math.Min(lastSrc.Width, lastSrc.Height) / 96);
            for (int y = 0; y < lastSrc.Height; y += step)
                for (int x = 0; x < lastSrc.Width; x += step)
                    if (b.GetPixel(lastSrc.X + x, lastSrc.Y + y).A > 40) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
            if (x1 < 0) return RectangleF.Empty;
            float fl = x0 / (float)lastSrc.Width, ft = y0 / (float)lastSrc.Height;
            float fr = Math.Min(1f, (x1 + step) / (float)lastSrc.Width), fb = Math.Min(1f, (y1 + step) / (float)lastSrc.Height);
            return new RectangleF(dest.Left + fl * dest.Width, dest.Top + ft * dest.Height, (fr - fl) * dest.Width, (fb - ft) * dest.Height);
        }

        /// <summary>視窗隱藏／螢幕關閉：放掉快取（恢復時從目前動作接著播）。</summary>
        public void Release()
        {
            lock (this) { lastBitmap = null; Cache.Trim(null); lastPage = ""; renderedFrame = -1; started = -1; wanted.Clear(); }
        }

        /// <summary>記憶體吃緊：只留目前動作需要的頁面。</summary>
        public void Trim() { lock (this) { Cache.Trim(wanted); } }

        public void Dispose() { Cache.Dispose(); }
    }
}
