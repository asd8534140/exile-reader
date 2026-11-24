package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class BossCatalog {
    static final class Encounter {
        final Poedb.Entry entry;
        final String source;
        final String arena;
        final String ticket;
        final String detail;

        Encounter(Poedb.Entry entry,String source,String arena,String ticket,String detail) {
            this.entry=entry;this.source=source;this.arena=arena;this.ticket=ticket;this.detail=detail;
        }
    }

    private static final String PINNACLE="巔峰頭目", GUARDIAN="輿圖守衛", LEAGUE="聯盟頭目",
        NIGHTMARE="夢魘地圖頭目", CAMPAIGN="劇情頭目";
    private static final String SHAPER="The_Shaper", ELDER="The_Elder", MAVEN="The_Maven",
        EATER="The_Eater_of_Worlds", SIRUS="Sirus,_Awakener_of_Worlds", VENARIUS="Venarius",
        DREAD="Incarnation_of_Dread", FEAR="Incarnation_of_Fear", NEGLECT="Incarnation_of_Neglect",
        ATZIRI_UPDATE="Incursion_league";

    private static final List<Poedb.Entry> ENTRIES=new ArrayList<>();
    private static final Map<String,List<Poedb.Entry>> BY_NAME=new LinkedHashMap<>();
    private static final Map<String,Poedb.Entry> BY_SLUG=new LinkedHashMap<>();
    private static final Map<String,Encounter> ENCOUNTERS=new LinkedHashMap<>();
    private static final Pattern PREFIX=Pattern.compile("^(?:(?:poe1?|流亡黯道|流放之路|普通版|普通|一般版|一般|normal))+(?=.)");
    private static final Pattern SUFFIX=Pattern.compile("(?:是誰|是谁|是什麼|是什么|怎麼進|怎么进|如何進|如何进|怎麼開|怎么开|怎麼打|怎么打|如何打|怎麼找|怎么找|門票|门票|票|在哪裡|在哪里|在哪打|在哪|掉落|位置|入場|入场|打法|在哪裡打)$");

    static {
        boss(MAVEN,"釋界",PINNACLE,"Maven,馬文,梅文,麥文,賢主,釋界王");
        boss("Nucleus_of_the_Maven","釋界之核",PINNACLE,"釋界大腦,釋界的腦,馬文大腦,Maven brain,Nucleus of the Maven");
        boss(PlayerTerms.EXARCH,"灼烙總督",PINNACLE,"紅王,火王,紅大王,Searing Exarch,Exarch");
        boss(EATER,"吞噬天地",PINNACLE,"藍王,藍大王,滅界者,Eater of Worlds,Eater");
        boss("The_Black_Star","黯星",PINNACLE,"黑星,暗星,紅小王,小紅王,Black Star");
        boss("The_Infinite_Hunger","無盡渴望",PINNACLE,"無盡飢渴,無限飢餓,無限渴望,藍小王,小藍王,Infinite Hunger");
        boss(SHAPER,"塑界者",PINNACLE,"塑者,塑界王,塑界,Shaper");
        boss(ELDER,"異界尊師",PINNACLE,"尊師,長老,Elder");
        encounter("elder-duo","終極尊師","塑界者與異界尊師 · 等級 84",ELDER,"The_Shapers_Realm",null,
            "這場戰鬥同時遇到異界尊師與塑界者。",
            "終尊,上層尊師,上層長老,上層異界尊師,塑界尊師,塑者尊師,雙王,雙老人,雙老,UE,U尊,Uber尊師,Uber Elder,84尊師,84終尊");
        boss(SIRUS,"喚世者．賽勒斯",PINNACLE,
            "賽勒斯,塞勒斯,賽魯斯,希魯斯,西魯斯,賽垃圾,希垃圾,賽八,賽九,賽8,賽9,Sirus,Awakener of Worlds");
        boss(VENARIUS,"維那利斯",PINNACLE,"維納利斯,深沉記憶,深沉記憶王,Cortex,Cortex Boss");
        boss(DREAD,"恐慌化身",PINNACLE,"恐慌王,恐慌記憶王,敬畏王,三化身,Dread");
        boss(FEAR,"恐懼化身",PINNACLE,"恐懼王,恐懼記憶王,創傷王,三化身,Fear");
        boss(NEGLECT,"漠視化身",PINNACLE,"漠視王,孤獨王,漠視記憶王,三化身,Neglect");
        uber("uber-maven","釋界",MAVEN,"Absence_of_Mercy_and_Empathy","Reality_Fragment","現實碎片",
            "釋界,馬文,梅文,賢主,Maven,The Maven");
        uber("uber-exarch","灼烙總督",PlayerTerms.EXARCH,PlayerTerms.UBER_AREA,"Blazing_Fragment","熾熱碎片",
            "紅王,紅,火王,灼烙總督,Exarch,Searing Exarch,The Searing Exarch,躁動失智之地");
        uber("uber-eater","吞噬天地",EATER,"Absence_of_Symmetry_and_Harmony","Devouring_Fragment","吞噬碎片",
            "藍王,藍,吞噬天地,滅界者,Eater,Eater of Worlds,The Eater of Worlds");
        uber("uber-shaper","塑界者",SHAPER,"The_Shapers_Realm","Cosmic_Fragment","宇宙碎片",
            "塑界者,塑界,塑者,Shaper,The Shaper");
        encounter("uber-elder-duo","終極終極尊師","終極巔峰頭目 · 等級 85",
            ELDER,"The_Shapers_Realm","Decaying_Fragment","門票為腐朽碎片 ×4。",
            "Uber Uber Elder,Uber Uber尊師,UUE,UU尊,UU尊師,雙U尊,雙Uber尊師,85尊師,85終尊,終終尊師,U終尊,Uber終極尊師,U雙王,Uber雙王,U尊,Uber尊師");
        uber("uber-sirus","喚世者．賽勒斯",SIRUS,"Eye_of_the_Storm","Awakening_Fragment","覺醒碎片",
            "賽勒斯,塞勒斯,希魯斯,西魯斯,賽,Sirus,Awakener of Worlds");
        uber("uber-venarius","維那利斯",VENARIUS,"The_Unleashed_Cortex","Synthesising_Fragment","追憶碎片",
            "維那利斯,深沉記憶,Venarius,Cortex");
        uber("uber-dread","恐慌化身",DREAD,"Moment_of_Reverence","Reverent_Fragment","敬畏碎片",
            "恐慌化身,恐慌王,恐慌,敬畏王,Dread,Incarnation of Dread");
        uber("uber-fear","恐懼化身",FEAR,"Moment_of_Trauma","Traumatic_Fragment","創傷碎片",
            "恐懼化身,恐懼王,恐懼,創傷王,Fear,Incarnation of Fear");
        uber("uber-neglect","漠視化身",NEGLECT,"Moment_of_Loneliness","Lonely_Fragment","孤獨碎片",
            "漠視化身,漠視王,漠視,孤獨王,Neglect,Incarnation of Neglect");

        boss("Guardian_of_the_Minotaur","牛頭人守護者",GUARDIAN,"牛頭,牛頭王,牛頭人,牛頭人迷宮,Minotaur,Mino,牛頭人守衛,塑界四守衛");
        boss("Guardian_of_the_Hydra","九頭蛇守護者",GUARDIAN,"九頭蛇,九頭蛇王,九頭,Hydra,九頭蛇守衛,塑界四守衛");
        boss("Guardian_of_the_Phoenix","鳳凰守護者",GUARDIAN,"鳳凰,鳳凰王,火鳳,火鳳凰,Phoenix,鳳凰守衛,塑界四守衛");
        boss("Guardian_of_the_Chimera","奇美拉守護者",GUARDIAN,"奇美拉,奇美拉王,奇美拉守衛,Chimera,塑界四守衛");
        boss("The_Constrictor","異界．干擾",GUARDIAN,"干擾,干擾者,異界干擾,Constrictor");
        boss("The_Enslaver","異界．奴役",GUARDIAN,"奴役,奴役者,異界奴役,Enslaver");
        boss("The_Eradicator","異界．根除",GUARDIAN,"根除,根除者,異界根除,Eradicator");
        boss("The_Purifier","異界．淨化",GUARDIAN,"淨化者,異界淨化,Purifier");
        boss("Al-Hezmin,_The_Hunter","狩獵者．奧赫茲明","征服者","狩獵者,獵人,奧赫茲明,阿爾赫茲敏,Al-Hezmin,Hunter");
        boss("Veritania,_The_Redeemer","救贖者．維羅提尼亞","征服者","救贖者,維羅提尼亞,維利塔妮婭,Veritania,Redeemer");
        boss("Drox,_The_Warlord","總督軍．圖拉克斯","征服者","總督軍,督軍,圖拉克斯,狄洛克斯,Drox,Warlord");
        boss("Baran,_The_Crusader","聖戰軍王．巴倫","征服者","聖戰軍王,聖戰士,聖戰者,巴倫,巴蘭,Baran,Crusader");
        boss("Altered_Synthete","幻憶．編造","追憶頭目","幻憶編造,編造幻憶,Altered Synthete");
        boss("Augmented_Synthete","幻憶．增幅","追憶頭目","幻憶增幅,增幅幻憶,Augmented Synthete");
        boss("Rewritten_Synthete","幻憶．改寫","追憶頭目","幻憶改寫,改寫幻憶,Rewritten Synthete");
        boss("Twisted_Synthete","幻憶．扭曲","追憶頭目","幻憶扭曲,扭曲幻憶,Twisted Synthete");

        boss("The_Coven_Queen","巫會之后","3.30 巫影密會","巫會之後,巫會女王,巫影女王,巫影王,巫會王,女王,Coven Queen");
        boss("Saresh,_of_the_Weeping_Black","潸然之黯．薩雷許","蜃景頭目","薩雷許,薩雷什,蜃景王,Saresh");
        boss("Zorath,_Vile_Assembled","汙孽再造．澤洛斯","深淵頭目","澤洛斯,終極深淵王,澤羅斯,Zorath");
        boss("Catarina,_Master_of_Undeath","永生大師卡塔莉娜","密教頭目",
            "卡塔莉娜,卡特莉娜,密教王,密教老大,密教首腦,Catarina,Cata,Mastermind");
        boss("The_King_in_the_Mists","迷霧之王","祭祀頭目","霧王,迷霧王,祭祀王,迷霧國王,King in the Mists,KITM");
        boss("The_Trialmaster","試煉大師","最後通牒頭目","試煉之主,通牒王,最後通牒王,Trialmaster");
        boss("Oshabi,_Avatar_of_the_Grove","密園之相．奧莎比","豐收頭目","奧莎比,歐莎比,花園王,豐收王,密園王,Oshabi");
        boss("Ersi,_Mother_of_Thorns","荊棘之母．埃爾希","豐收頭目","埃爾希,荊棘之母,Ersi");
        boss("Namharim,_Born_of_Night","夜誕．南莫哈姆","豐收頭目","南莫哈姆,Namharim");
        boss("Janaar,_the_Omen","預兆．珍納爾","豐收頭目","珍納爾,Janaar");
        boss("Lycia,_Herald_of_the_Scourge","災魘先鋒．利希亞","禁忌聖域頭目",
            "利希亞,莉希亞,利西亞,聖域王,禁忌聖域王,聖域尾王,Lycia");
        boss("Lycia,_Unholy_Heretic","邪惡異教徒．利希亞","禁忌聖域頭目",
            "普通利希亞,利希亞第一階段,異教徒利希亞,Lycia Unholy Heretic");
        boss("Varakath,_the_Waxen","蠟個男人．瓦羅卡","禁忌聖域頭目","瓦羅卡,蠟人,Varakath");
        boss("Braom,_the_First_Experiment","實驗體No1. 布隆","禁忌聖域頭目","布隆,實驗體一號,Braom");
        boss("Uzar,_the_Second_Experiment","實驗體No2. 烏扎爾","禁忌聖域頭目","烏扎爾,實驗體二號,Uzar");
        boss("Xenathar,_Templar_Reaper","聖宗收割．澤納薩","禁忌聖域頭目","澤納薩,Xenathar");
        boss("Olroth,_Origin_of_the_Fall","失落起源．奧爾羅斯","探險頭目",
            "奧爾羅斯,歐羅斯,奧羅斯,炸墳王,炸墳尾王,Olroth");
        boss("Medved,_Feller_of_Heroes","墮落英雄．梅德偉","探險頭目","梅德偉,梅德韋德,Medved");
        boss("Vorana,_Last_to_Fall","最後生還．沃拉娜","探險頭目","沃拉娜,佛拉娜,Vorana");
        boss("Uhtred,_Covetous_Traitor","貪婪叛徒．烏特雷","探險頭目","烏特雷,烏特瑞德,Uhtred");
        boss("Kosis,_The_Revelation","天譴啟示．科賽斯","譫妄頭目","科賽斯,科西斯,Kosis");
        boss("Omniphobia,_Fear_Manifest","恐懼造物．歐姆弗畢亞","譫妄頭目","歐姆弗畢亞,歐姆,Omniphobia");
        boss("Aul,_the_Crystal_King","晶之帝奧爾","挖礦頭目","奧爾,晶之帝,礦王,水晶王,Aul,Crystal King");
        boss("Kurgal,_the_Blackblooded","非酋血統柯戈","挖礦頭目","柯戈,庫爾加爾,黑血王,Kurgal");
        boss("Ahuatotli,_the_Blind","盲人阿烏塔利","挖礦頭目","阿烏塔利,盲人礦王,Ahuatotli");
        boss("Amanamu,_Liege_of_the_Lightless","黯光諸侯阿姆那姆","深淵頭目","阿姆那姆,阿曼納姆,深淵人王,Amanamu");
        boss("Ulaman,_Sovereign_of_the_Well","虎勢領主烏拉曼","深淵頭目","烏拉曼,深淵虎王,Ulaman");
        boss("It_That_Was_Tul","昔之托沃","裂痕頭目","托沃,圖爾,冰裂痕王,Tul,It That Was Tul");
        boss("It_That_Was_Esh","昔之艾許","裂痕頭目","艾許,艾什,電裂痕王,Esh,It That Was Esh");
        boss("Vruun,_Marshal_of_Xesht","烈許的統領．弗倫","裂痕頭目","弗倫,烈許統領,Vruun");
        boss("Xoph,_Dark_Embers","黑暗餘燼‧索伏","裂痕頭目","索伏,火裂痕王,Xoph");
        boss("Uul-Netol,_Unburdened_Flesh","截載者‧烏爾尼多","裂痕頭目","烏爾尼多,烏爾尼托,烏爾尼朵,物理裂痕王,Uul-Netol");
        boss("Chayula,_Who_Dreamt","逐夢者‧夏烏拉","裂痕頭目","夏烏拉,夏烏拉王,混沌裂痕王,Chayula");
        boss("Farrul,_First_of_the_Plains","初始之地費爾羅","獸獵頭目","費爾羅,虎王,貓王,野獸貓王,Farrul");
        boss("Fenumus,_First_of_the_Night","初始之夜菲恩絲","獸獵頭目","菲恩絲,蜘蛛門,獸獵蜘蛛王,蜘蛛王,Fenumus");
        boss("Craiceann,_First_of_the_Deep","初始之潭奎爾珊","獸獵頭目","奎爾珊,獸獵蟹王,Craiceann");
        boss("Saqawal,_First_of_the_Sky","初始之天斯卡沃","獸獵頭目","斯卡沃,獸獵鳥王,Saqawal");
        boss("Beidat,_Archangel_of_Death","死亡天使．貝達特","超越頭目","貝達特,超越天使,Beidat");
        boss("KTash,_the_Hate_Shepherd","仇恨牧人．克塔什","超越頭目","克塔什,K'Tash,KTash");
        boss("Ghorr,_the_Grasping_Maw","巨鉗大嘴．戈沃","超越頭目","戈沃,大嘴王,Ghorr");
        boss("Queen_Hyrri_Ngamaku","西里娜馬庫女王","軍團頭目","西里,西里女王,卡魯軍團王,Hyrri");
        boss("Cardinal_Sanctus_Vox","大主教桑特斯瓦克斯","軍團頭目","桑特斯瓦克斯,聖宗軍團王,Sanctus Vox");
        boss("Viper_Napuatzi","邪魔毒蛇納普阿茲","軍團頭目","納普阿茲,瓦爾軍團王,Viper Napuatzi");
        boss("Aukuna,_the_Black_Sekhema","漆黑絲克瑪奧庫納","軍團頭目","奧庫納,馬拉克斯軍團王,Aukuna");
        boss("General_Marceus_Lioneye","穆希爾斯．獅眼將軍","軍團頭目","獅眼將軍,永恆軍團王,Lioneye,Marceus Lioneye");
        boss("Admiral_Valerius","瓦勒瑞斯將軍","卡爾葛頭目","瓦勒瑞斯,海盜王,海盜頭目,Admiral Valerius,Valerius");
        boss("Sasan,_the_Bandit_Lord","盜賊頭目．薩珊","卡爾葛頭目","薩珊,盜賊王,Sasan,Bandit Lord");
        boss("The_Black_Knight","黑騎士","卡爾葛頭目","黑騎,Black Knight");
        boss("Khroma,_Warden_of_the_Vents","風口守衛．克羅瑪","卡爾葛頭目","克羅瑪,Khroma");
        encounter("atziri","瓦爾女王阿茲里","3.30 阿茲瓦特神廟",ATZIRI_UPDATE,null,null,
            "阿茲里在阿茲瓦特神廟出現。紅門女王是舊版玩家叫法。",
            "女王,瓦爾女王,阿茲里,阿茲莉,紅門,紅門女王,普通女王,Atziri,Queen of the Vaal");
        encounter("uber-atziri","終極瓦爾女王阿茲里","3.30 阿茲瓦特神廟 · 等級 84",
            ATZIRI_UPDATE,"Cradle_of_Creation",null,"神廟含有「創造之搖籃」時可挑戰終極阿茲里。綠門女王是舊版玩家叫法。",
            "終極阿茲里,終極女王,U女王,綠門,綠門女王,Uber女王,Uber Atziri,Uber阿茲里,Uber瓦爾女王");
        boss("The_Vaal_Omnitect","瓦爾．全能","舊版神廟頭目","瓦爾全能,舊版神廟王,Omnitect,Vaal Omnitect");

        boss("Abomination_Map","墮道三巨頭之夢魘",NIGHTMARE,"憎惡王,憎惡地圖王,夢魘三巨頭,T17憎惡王,Abomination boss");
        boss("Citadel_Map","烏特雷之夢魘",NIGHTMARE,"壁壘王,壁壘地圖王,烏特雷夢魘,T17壁壘王,Citadel boss");
        boss("Fortress_Map","不破之靈之夢魘",NIGHTMARE,"堡壘王,堡壘地圖王,不破之靈,機器人王,T17堡壘王,Fortress boss");
        boss("Sanctuary_Map","利希亞之夢魘",NIGHTMARE,"聖所王,庇護聖所王,利希亞夢魘,T17聖所王,Sanctuary boss");
        boss("Ziggurat_Map","卡塔莉娜之夢魘",NIGHTMARE,"高地神塔王,高塔王,卡塔夢魘,T17高地神塔王,Ziggurat boss");

        boss("Merveil","海妖莫薇兒",CAMPAIGN,"莫薇兒,魔語之靈莫薇兒,海妖,第一章王,一章王,A1王,Merveil the Twisted");
        boss("Vaal_Oversoul","瓦爾超靈",CAMPAIGN,"瓦爾超魂,第二章王,二章王,A2王");
        boss("Dominus","奇術之靈神主",CAMPAIGN,"神主,多米努斯,第三章王,三章王,A3王,Dominus Ascendant");
        boss("Malachai","夢魘瑪拉凱",CAMPAIGN,"瑪拉凱,馬拉凱,第四章王,四章王,A4王,Malachai the Nightmare");
        boss("Kitava","貪得無厭奇塔弗",CAMPAIGN,"奇塔弗,基塔瓦,奇塔瓦,第五章王,第十章王,五章王,十章王,A5王,A10王");
        boss("The_Brine_King","海洋之王賽根斯",CAMPAIGN,"賽根斯,海王,鹽水王,螃蟹王,第六章王,六章王,A6王,Brine King,Tsoagoth");
        encounter("arakaali","蛛后艾爾卡莉",CAMPAIGN,"Defeat_these_Act_Bosses",null,null,null,
            "艾爾卡莉,阿拉卡莉,阿拉卡利,蜘蛛王,第七章王,七章王,A7王,Arakaali");
        boss("Lunaris","月影神",CAMPAIGN,"月神,月影女神,日月雙王,日月神,第八章王,八章王,A8王,Lunaris Eternal Moon");
        boss("Solaris","日耀神",CAMPAIGN,"日神,日耀女神,日月雙王,日月神,第八章王,八章王,A8王,Solaris Eternal Sun");
        boss("The_Depraved_Trinity","墮道三巨頭",CAMPAIGN,"墮落三巨頭,九章三王,第九章王,九章王,A9王,Depraved Trinity");
        boss("Izaro","伊澤洛","帝王迷宮頭目","伊扎羅,伊札羅,迷宮王,迷宮尾王,昇華王,Izaro Perandus");
        boss("Piety","派蒂",CAMPAIGN,"派提,派翠蒂,Piety of Theopolis");
        boss("Maligaro","馬雷葛蘿",CAMPAIGN,"馬雷葛羅,馬利加羅,馬力加羅");
        boss("Doedre","德瑞",CAMPAIGN,"德蕾,德瑞黑舌,Doedre Darktongue");
        boss("Shavronne","薛朗",CAMPAIGN,"薛郎,薛羅妮,Shavronne of Umbra");
        for (String[] map : MapBossNames.MAPS) mapBoss(map);
    }

    private BossCatalog() {}

    static List<Poedb.Entry> entries() {return Collections.unmodifiableList(ENTRIES);}
    static Encounter encounter(String slug) {return ENCOUNTERS.get(slug);}
    static Poedb.Entry entry(String slug) {return BY_SLUG.get(slug);}

    static List<Poedb.Entry> matches(String query) {
        String key=key(query);
        List<Poedb.Entry> direct=BY_NAME.get(key);
        if (direct!=null) return Collections.unmodifiableList(direct);
        String trimmed=PREFIX.matcher(key).replaceFirst("");
        direct=BY_NAME.get(trimmed);
        if (direct==null) direct=BY_NAME.get(SUFFIX.matcher(trimmed).replaceFirst(""));
        return direct==null?Collections.emptyList():Collections.unmodifiableList(direct);
    }

    private static void boss(String slug,String name,String category,String aliases) {
        add(slug,name,category,aliases+","+slug.replace('_',' ').replace(",", ""));
    }

    private static void mapBoss(String[] row) {
        String zhMap=row[1], enMap=row[2];
        String[] names=row[3].split("、");
        List<String> aliases=new ArrayList<>();
        for (String mapAlias : new String[]{zhMap+"王",zhMap+"地圖王",enMap+" boss",enMap+" map boss"}) {
            if (!BY_NAME.containsKey(key(mapAlias))) aliases.add(mapAlias);
        }
        for (String name : names) if (!BY_NAME.containsKey(key(name))) aliases.add(name);
        for (String name : row[4].split(";")) if (!BY_NAME.containsKey(key(name))) aliases.add(name);
        String caption=names.length==1 && !BY_NAME.containsKey(key(names[0]))?names[0]:zhMap+"頭目";
        encounter("map-"+row[0],caption,"地圖頭目 · "+zhMap,PlayerTerms.ATLAS,"mapname:"+zhMap,
            null,"這張地圖可遇到的頭目\n"+String.join("\n",names),String.join(",",aliases));
    }

    private static void encounter(String id,String name,String category,String source,String area,
                                  String ticket,String detail,String aliases) {
        Poedb.Entry entry=add("guide:"+id,name,category,aliases);
        ENCOUNTERS.put(entry.slug,new Encounter(entry,source,area,ticket,detail));
    }

    private static void uber(String id,String name,String source,String area,String ticket,String ticketName,String aliases) {
        StringBuilder names=new StringBuilder();
        for (String alias : aliases.split(",")) {
            if (alias.equals("躁動失智之地")) {names.append(',').append(alias);continue;}
            for (String prefix : new String[]{"Uber ","U ","終極","極致","超級"}) {
                names.append(',').append(prefix).append(alias);
            }
        }
        encounter(id,"終極"+name,"終極巔峰頭目 · 等級 85",source,area,ticket,"門票為"+ticketName+" ×4。",names.toString());
    }

    private static Poedb.Entry add(String slug,String name,String category,String aliases) {
        Poedb.Entry entry=Poedb.Entry.topic(slug,name,category,aliases);
        ENTRIES.add(entry);
        BY_SLUG.put(slug,entry);
        Set<String> keys=new LinkedHashSet<>();
        keys.add(key(name));
        for (String alias : aliases.split(",")) if (!alias.trim().isEmpty()) keys.add(key(alias));
        for (String key : keys) BY_NAME.computeIfAbsent(key,ignored->new ArrayList<>()).add(entry);
        return entry;
    }

    private static String key(String value) {
        return Poedb.norm(value).replaceAll("[.,，。：:!！?？、/．‧]+","")
            .replace('马','馬').replace('释','釋').replace('贤','賢').replace('红','紅').replace('蓝','藍')
            .replace('终','終').replace('极','極').replace('乌','烏').replace('龙','龍')
            .replace('门','門').replace('忆','憶').replace('惧','懼').replace('开','開')
            .replace('样','樣').replace('来','來').replace('么','麼');
    }
}
