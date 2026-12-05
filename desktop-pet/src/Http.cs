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

    public static class Http
    {
        public static void Init()
        {
            try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072 | (SecurityProtocolType)768; }
            catch (Exception) { }
            ServicePointManager.Expect100Continue = false;
            ServicePointManager.DefaultConnectionLimit = 8;
        }

        public const string UserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) PoePet/0.1 personal-desktop-client";

        public static HttpResult Send(string method, string url, string body, Dictionary<string, string> headers, int timeoutMs)
        {
            var req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = method;
            req.Timeout = timeoutMs;
            req.ReadWriteTimeout = timeoutMs;
            req.UserAgent = UserAgent;
            req.Accept = "application/json";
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
                if (resp == null) throw;
            }
            using (resp)
            {
                result.Status = (int)resp.StatusCode;
                result.RetryAfter = resp.Headers["Retry-After"] ?? "";
                using (var sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8)) result.Body = sr.ReadToEnd();
            }
            return result;
        }
    }
}
