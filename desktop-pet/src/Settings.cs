using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace PoePet
{
    public class Settings
    {
        public string Realm = "tw";                   // tw / international
        public string LeagueTw = "巫影密會";
        public string LeagueIntl = "Standard";
        public string RoomToken = "";                 // 執行時使用；存檔時以 Windows DPAPI 加密
        public int HighTier = 2;                      // T1~T2 視為高階
        public int RelaxPercent = 10;                 // 查價下限 = 數值 × (1 - 此百分比)
        public bool AutoSearch = true;
        public bool AutoExpand = true;
        public bool UseIlvl = false;
        public string BuyRealm = "tw";                // 「幫我買」自己的伺服器選擇，與查價完全獨立
        public bool AllowAi = false;                  // 預設 false：請雲端只用本機規則解析，不動用付費 AI
        public int PetX = -1, PetY = -1;
        public int PetSize = 1;                       // 0 小 / 1 中 / 2 大（原版桌寵三種大小）
        public int PetAlpha = 100;                    // 透明度 40～100%
        public bool AutoMotion = true;                // 待機時自動輪播小動作
        public int MotionSeconds = 28;                // 輪播間隔 12～90 秒

        public string League { get { return Realm == "tw" ? LeagueTw : LeagueIntl; } }
        public string BuyLeague { get { return BuyRealm == "tw" ? LeagueTw : LeagueIntl; } }
        public bool TokenPersisted = true;            // false = Windows 加密不可用，連線碼只留在記憶體

        public static string Dir
        {
            get
            {
                string d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "PoePet");
                Directory.CreateDirectory(d);
                return d;
            }
        }
        static string FilePath { get { return Path.Combine(Dir, "settings.json"); } }

        public static Settings Load()
        {
            var s = new Settings();
            try
            {
                if (!File.Exists(FilePath)) return s;
                var ser = new JavaScriptSerializer();
                var d = ser.DeserializeObject(File.ReadAllText(FilePath, Encoding.UTF8)) as Dictionary<string, object>;
                if (d == null) return s;
                s.Realm = Str(d, "Realm", s.Realm);
                s.LeagueTw = Str(d, "LeagueTw", s.LeagueTw);
                s.LeagueIntl = Str(d, "LeagueIntl", s.LeagueIntl);
                s.BuyRealm = Str(d, "BuyRealm", s.BuyRealm);
                s.AllowAi = Int(d, "AllowAi", 0) != 0;
                s.HighTier = Int(d, "HighTier", s.HighTier);
                s.RelaxPercent = Int(d, "RelaxPercent", s.RelaxPercent);
                s.AutoSearch = Int(d, "AutoSearch", 1) != 0;
                s.AutoExpand = Int(d, "AutoExpand", 1) != 0;
                s.UseIlvl = Int(d, "UseIlvl", 0) != 0;
                s.PetX = Int(d, "PetX", -1);
                s.PetY = Int(d, "PetY", -1);
                s.PetSize = Math.Max(0, Math.Min(2, Int(d, "PetSize", 1)));
                s.PetAlpha = Math.Max(40, Math.Min(100, Int(d, "PetAlpha", 100)));
                s.AutoMotion = Int(d, "AutoMotion", 1) != 0;
                s.MotionSeconds = Math.Max(12, Math.Min(90, Int(d, "MotionSeconds", 28)));
                string enc = Str(d, "RoomTokenProtected", "");
                if (enc.Length > 0)
                {
                    try
                    {
                        byte[] raw = ProtectedData.Unprotect(Convert.FromBase64String(enc), null, DataProtectionScope.CurrentUser);
                        s.RoomToken = Encoding.UTF8.GetString(raw);
                    }
                    catch (Exception) { s.RoomToken = ""; }
                }
            }
            catch (Exception) { }
            return s;
        }

        public void Save()
        {
            try
            {
                var d = new Dictionary<string, object>();
                d["Realm"] = Realm; d["LeagueTw"] = LeagueTw; d["LeagueIntl"] = LeagueIntl;
                d["BuyRealm"] = BuyRealm; d["AllowAi"] = AllowAi ? 1 : 0; d["HighTier"] = HighTier; d["RelaxPercent"] = RelaxPercent;
                d["AutoSearch"] = AutoSearch ? 1 : 0; d["AutoExpand"] = AutoExpand ? 1 : 0; d["UseIlvl"] = UseIlvl ? 1 : 0;
                d["PetX"] = PetX; d["PetY"] = PetY;
                d["PetSize"] = PetSize; d["PetAlpha"] = PetAlpha; d["AutoMotion"] = AutoMotion ? 1 : 0; d["MotionSeconds"] = MotionSeconds;
                if (RoomToken.Length > 0)
                {
                    try
                    {
                        byte[] enc = ProtectedData.Protect(Encoding.UTF8.GetBytes(RoomToken), null, DataProtectionScope.CurrentUser);
                        d["RoomTokenProtected"] = Convert.ToBase64String(enc);
                    }
                    catch (Exception) { TokenPersisted = false; }   // 無法加密就不落地，只留在記憶體
                }
                File.WriteAllText(FilePath, new JavaScriptSerializer().Serialize(d), Encoding.UTF8);
            }
            catch (Exception) { }
        }

        static string Str(Dictionary<string, object> d, string k, string def)
        {
            object v; return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : def;
        }
        static int Int(Dictionary<string, object> d, string k, int def)
        {
            object v; int r;
            return d.TryGetValue(k, out v) && v != null && int.TryParse(Convert.ToString(v), out r) ? r : def;
        }
    }
}
