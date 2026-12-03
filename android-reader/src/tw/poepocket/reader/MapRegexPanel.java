package tw.poepocket.reader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Native searchable catalog. App language and selected client language are independent. */
final class MapRegexPanel extends LinearLayout {
    private final MapRegexCatalog catalog;
    private final ReaderView.InputMode keyboard;
    private final EditText search;
    private final Map<MapRegexCatalog.Stat,EditText> inputs=new EnumMap<>(MapRegexCatalog.Stat.class);
    private final Map<Integer,MapRegexCatalog.Mode> selected=new LinkedHashMap<>();
    private final TextView result,counter;
    private final Button copy,locale,type,filter;
    private final LinearLayout rows;
    private final SharedPreferences saved;
    private boolean english,restoring;
    private MapRegexCatalog.MapType category=MapRegexCatalog.MapType.ALL;
    private int affixes; // 0 all, 1 prefix, 2 suffix
    private int pageSize=22;

    MapRegexPanel(Context ctx,MapRegexCatalog catalog,ReaderView.InputMode keyboard) {
        super(ctx);
        this.catalog=catalog;
        this.keyboard=keyboard;
        saved=ctx.getSharedPreferences("map_regex_profiles_v1",Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        search=edit("搜尋詞綴（繁中／英文）",false);
        addView(search);
        LinearLayout options=strip();
        locale=button("",()->{english=!english;render();});
        type=button("",()->{category=MapRegexCatalog.MapType.values()[(category.ordinal()+1)%3];render();});
        filter=button("",()->{affixes=(affixes+1)%3;render();});
        options.addView(locale,new LayoutParams(0,-2,1));
        options.addView(type,new LayoutParams(0,-2,1));
        options.addView(filter,new LayoutParams(0,-2,1));
        addView(options);
        LinearLayout thresholds=strip();
        for (MapRegexCatalog.Stat stat:MapRegexCatalog.Stat.values()) {
            EditText numeric=edit(stat.zh+" ≥",true);
            inputs.put(stat,numeric);
            thresholds.addView(numeric,new LayoutParams(0,-2,1));
        }
        addView(thresholds);
        ScrollView results=new ScrollView(ctx);
        results.setNestedScrollingEnabled(true);
        rows=strip();
        rows.setOrientation(VERTICAL);
        results.addView(rows);
        addView(results,new LayoutParams(-1,dp(210)));
        counter=label("");
        result=label("");
        result.setTextIsSelectable(true);
        addView(counter);
        addView(result);
        LinearLayout actions=strip();
        copy=button("複製",()->{
            ClipboardManager clipboard=(ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard!=null) clipboard.setPrimaryClip(ClipData.newPlainText("Map Regex",result.getText()));
        });
        actions.addView(copy,new LayoutParams(0,-2,1));
        actions.addView(button("清除",()->{
            selected.clear();
            restoring=true;
            for (EditText input:inputs.values()) input.setText("");
            restoring=false;
            render();
        }),new LayoutParams(0,-2,1));
        Button profiles=button("組合",()->{});
        profiles.setOnClickListener(v->profiles(profiles));
        actions.addView(profiles,new LayoutParams(0,-2,1));
        addView(actions);
        render();
    }

    private void render() {
        if (restoring) return;
        locale.setText(english?"英文輸出":"繁中輸出");
        type.setText(category==MapRegexCatalog.MapType.ALL?"全部地圖":
            category==MapRegexCatalog.MapType.ORDINARY?"一般詞綴":"夢魘專屬");
        filter.setText(affixes==0?"前／後綴":affixes==1?"前綴":"後綴");
        rows.removeAllViews();
        List<MapRegexCatalog.Mod> found=catalog.find(search.getText().toString(),category);
        found.removeIf(mod->affixes!=0 && mod.prefix!=(affixes==1));
        for (int i=0;i<Math.min(pageSize,found.size());i++) {
            MapRegexCatalog.Mod mod=found.get(i);
            MapRegexCatalog.Mode mode=selected.getOrDefault(mod.id,MapRegexCatalog.Mode.OMIT);
            String state=mode==MapRegexCatalog.Mode.OMIT?"略過":mode==MapRegexCatalog.Mode.KEEP?"保留":"排除";
            Button row=button(state+"　"+mod.zh.replace('|','／'),()->{
                MapRegexCatalog.Mode next=MapRegexCatalog.Mode.values()[(mode.ordinal()+1)%3];
                if (next==MapRegexCatalog.Mode.OMIT) selected.remove(mod.id); else selected.put(mod.id,next);
                render();
            });
            row.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            rows.addView(row,new LayoutParams(-1,-2));
        }
        if (found.size()>pageSize) rows.addView(button("顯示更多（"+found.size()+" 項）",()->{pageSize+=22;render();}));
        if (found.isEmpty()) rows.addView(label("沒有符合的詞綴"));
        updateResult();
    }

    private void updateResult() {
        try {
            Map<MapRegexCatalog.Stat,Integer> minimum=new EnumMap<>(MapRegexCatalog.Stat.class);
            inputs.forEach((stat,view)->{
                String value=view.getText().toString().trim();
                if (!value.isEmpty()) minimum.put(stat,Integer.parseInt(value));
            });
            String pattern=catalog.compile(selected,minimum,english);
            result.setText(pattern);
            counter.setText(pattern.length()+" / "+MapRegexCatalog.LIMIT+"　· "+selected.size()+" 項");
            copy.setEnabled(!pattern.isEmpty());
        } catch (IllegalArgumentException invalid) {
            counter.setText("請調整選擇");
            result.setText(invalid.getMessage());
            copy.setEnabled(false);
        }
    }

    private void profiles(Button view) {
        java.util.List<String> labels=new java.util.ArrayList<>();
        java.util.List<Runnable> picks=new java.util.ArrayList<>();
        for (int slot=1;slot<=5;slot++) {
            final String key="profile_"+slot;
            labels.add("儲存組合 "+slot);picks.add(()->save(key));
            if (saved.contains(key)) {labels.add("載入組合 "+slot);picks.add(()->load(key));}
        }
        InlineMenu.show(view,labels,-1,i->picks.get(i).run());   // 版面內展開，不會點穿到背後網頁
    }

    private void save(String key) {
        try {
            JSONObject data=new JSONObject(), choices=new JSONObject();
            for (Map.Entry<Integer,MapRegexCatalog.Mode> e:selected.entrySet()) choices.put(e.getKey().toString(),e.getValue().name());
            data.put("selection",choices).put("en",english).put("mapType",category.name()).put("affixes",affixes);
            for (Map.Entry<MapRegexCatalog.Stat,EditText> e:inputs.entrySet()) data.put(e.getKey().name(),e.getValue().getText().toString());
            saved.edit().putString(key,data.toString()).apply();
        } catch (org.json.JSONException malformed) {Toast.makeText(getContext(),"無法儲存組合",Toast.LENGTH_SHORT).show();}
    }

    private void load(String key) {
        restoring=true;
        try {
            JSONObject data=new JSONObject(saved.getString(key,"{}"));
            JSONObject choices=data.getJSONObject("selection");
            Map<Integer,MapRegexCatalog.Mode> next=new LinkedHashMap<>();
            java.util.Iterator<String> keys=choices.keys();
            while (keys.hasNext()) {
                String id=keys.next();
                next.put(Integer.parseInt(id),MapRegexCatalog.Mode.valueOf(choices.getString(id)));
            }
            MapRegexCatalog.MapType type=MapRegexCatalog.MapType.valueOf(data.optString("mapType","ALL"));
            selected.clear();
            selected.putAll(next);
            english=data.optBoolean("en");
            category=type;
            affixes=data.optInt("affixes");
            inputs.forEach((stat,view)->view.setText(data.optString(stat.name())));
        } catch (Exception malformed) {Toast.makeText(getContext(),"無法讀取組合",Toast.LENGTH_SHORT).show();}
        finally {restoring=false;}
        render();
    }

    private EditText edit(String hint,boolean numeric) {
        EditText view=new EditText(getContext());
        view.setTextSize(13);
        view.setTextColor(ReaderView.INK);
        view.setHintTextColor(ReaderView.MUTED);
        view.setHint(hint);
        view.setSingleLine();
        if (numeric) view.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        view.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(numeric?3:80)});
        view.setOnFocusChangeListener((v,active)->{if(active) keyboard.enable(view);else keyboard.disable(view);});
        view.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (restoring) return;
                if (numeric) updateResult();else {pageSize=22;render();}
            }
        });
        return view;
    }

    private int dp(int num) {return Math.round(num*getResources().getDisplayMetrics().density);}
    private LinearLayout strip() {return new LinearLayout(getContext());}
    private TextView label(String text) {
        TextView view=new TextView(getContext());
        view.setText(text);
        view.setTextColor(ReaderView.INK);
        return view;
    }
    private Button button(String text,Runnable run) {
        Button view=new Button(getContext());
        view.setAllCaps(false);
        view.setText(text);
        view.setOnClickListener(v->run.run());
        return view;
    }
}
