using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Text;

namespace PoePet
{
    public class HttpResult
    {
        public int Status;
        public string Body = "";
        public string RetryAfter = "";
    }

    /// <summary>所有網路錯誤都轉成這個例外，Message 已是可直接顯示給使用者的中文提示。</summary>
    public class PetNetException : Exception
    {
        public PetNetException(string message) : base(message) { }
    }

    public static class Endpoints
    {
        /// <summary>唯一允許收到認證資料（Bearer 連線碼）的主機。</summary>
        public const string BackendHost = "teach-room.asd8534140.workers.dev";
        public const string BackendUrl = "https://teach-room.asd8534140.workers.dev";
        public const string TwTrade = "pathofexile.tw";
        public const string IntlTrade = "www.pathofexile.com";
#if TEST
        // 只有測試版（-define:TEST）才允許連到本機模擬伺服器；正式 exe 不含這段。
        public static string MockBackend = "";
#endif
    }

    public static class Http
    {
        public static void Init()
        {
            try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072 | (SecurityProtocolType)768; }
            catch (Exception) { }
            ServicePointManager.Expect100Continue = false;
            ServicePointManager.DefaultConnectionLimit = 8;
        }

        public const string UserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) PoePet/0.2 personal-desktop-client";
        const int MaxBody = 8 * 1024 * 1024;

        static bool IsTradeHost(string h)
        {
            return h == Endpoints.TwTrade || h == Endpoints.IntlTrade;
        }

        /// <summary>網址白名單：只允許 https 的 teach-room 與兩個官方市集；認證標頭只准送往 teach-room。</summary>
        public static void CheckUrl(string url, bool hasAuth)
        {
            Uri u;
            if (!Uri.TryCreate(url, UriKind.Absolute, out u)) throw new PetNetException("網址格式錯誤");
#if TEST
            if (Endpoints.MockBackend.Length > 0 && u.Scheme == "http" && u.Host == "127.0.0.1") return;
#endif
            if (u.Scheme != "https") throw new PetNetException("只允許 https 連線");
            bool backend = u.Host == Endpoints.BackendHost;
            if (hasAuth && !backend) throw new PetNetException("認證資料只能送往雲端後端");
            if (!backend && !IsTradeHost(u.Host)) throw new PetNetException("不允許連線到此主機：" + u.Host);
        }

        public static string Explain(WebException ex)
        {
            switch (ex.Status)
            {
                case WebExceptionStatus.Timeout: return "連線逾時，請檢查網路後再試。";
                case WebExceptionStatus.NameResolutionFailure: return "找不到伺服器，網路可能中斷。";
                case WebExceptionStatus.ConnectFailure: return "無法連上伺服器，請檢查網路或防火牆。";
                case WebExceptionStatus.SecureChannelFailure:
                case WebExceptionStatus.TrustFailure: return "安全連線（TLS）失敗，請檢查系統時間與憑證。";
                case WebExceptionStatus.ConnectionClosed:
                case WebExceptionStatus.ReceiveFailure:
                case WebExceptionStatus.SendFailure:
                case WebExceptionStatus.KeepAliveFailure: return "連線中斷，請稍後再試。";
                default: return "網路錯誤（" + ex.Status + "）。";
            }
        }

        public static HttpResult Send(string method, string url, string body, Dictionary<string, string> headers, int timeoutMs)
        {
            bool auth = headers != null && headers.ContainsKey("Authorization");
            CheckUrl(url, auth);
            try
            {
                var req = (HttpWebRequest)WebRequest.Create(url);
                req.Method = method;
                req.Timeout = timeoutMs;
                req.ReadWriteTimeout = timeoutMs;
                req.UserAgent = UserAgent;
                req.Accept = "application/json";
                req.AllowAutoRedirect = false;     // 轉址不跟隨：避免認證標頭被帶到別的網址
                req.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
                if (headers != null)
                    foreach (KeyValuePair<string, string> kv in headers) req.Headers[kv.Key] = kv.Value;
                if (body != null)
                {
                    byte[] data = Encoding.UTF8.GetBytes(body);
                    req.ContentType = "application/json";
                    req.ContentLength = data.Length;
                    using (Stream s = req.GetRequestStream()) s.Write(data, 0, data.Length);
                }
                var result = new HttpResult();
                HttpWebResponse resp = null;
                try { resp = (HttpWebResponse)req.GetResponse(); }
                catch (WebException ex)
                {
                    resp = ex.Response as HttpWebResponse;
                    if (resp == null) throw new PetNetException(Explain(ex));
                }
                using (resp)
                {
                    result.Status = (int)resp.StatusCode;
                    result.RetryAfter = resp.Headers["Retry-After"] ?? "";
                    using (Stream rs = resp.GetResponseStream())
                    using (var ms = new MemoryStream())
                    {
                        byte[] buf = new byte[16384]; int n;
                        while ((n = rs.Read(buf, 0, buf.Length)) > 0)
                        {
                            ms.Write(buf, 0, n);
                            if (ms.Length > MaxBody) throw new PetNetException("伺服器回應過大，已中止。");
                        }
                        result.Body = Encoding.UTF8.GetString(ms.ToArray());
                    }
                }
                return result;
            }
            catch (PetNetException) { throw; }
            catch (WebException ex) { throw new PetNetException(Explain(ex)); }
            catch (IOException) { throw new PetNetException("連線中斷，請稍後再試。"); }
            catch (TimeoutException) { throw new PetNetException("連線逾時，請檢查網路後再試。"); }
        }
    }
}
