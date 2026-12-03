package tw.poepocket.reader;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import java.util.List;

/** PoEDB-style mod tag chips (生命 / 傷害 / 元素 / 冰冷 …) drawn inline after a mod name. */
final class TagChips {
    private TagChips() {}

    static final String[][] NAMES={
        {"life","生命"},{"damage","傷害"},{"elemental","元素"},{"cold","冰冷"},{"fire","火焰"},{"lightning","閃電"},
        {"chaos","混沌"},{"physical","物理"},{"resistance","抗性"},{"defences","防禦"},{"energy_shield","能量護盾"},
        {"mana","魔力"},{"ailment","異常狀態"},{"critical","暴擊"},{"minion","召喚物"},{"attack","攻擊"},
        {"caster","法術"},{"speed","速度"},{"attribute","屬性"},{"aura","光環"},{"curse","詛咒"},{"armour","護甲"},
        {"evasion","閃避"},{"block","格擋"},{"bleed","流血"},{"poison","中毒"},{"power_charge","暴擊球"},
        {"endurance_charge","耐力球"},{"frenzy_charge","狂怒球"},
    };

    static String name(String tag) {
        for (String[] n:NAMES) if (n[0].equals(tag)) return n[1];
        return null;
    }

    static int color(String tag) {
        switch (tag) {
            case "life": return Color.rgb(232,110,96);
            case "damage": return Color.rgb(222,84,80);
            case "cold": return Color.rgb(143,199,255);
            case "fire": return Color.rgb(255,138,80);
            case "lightning": return Color.rgb(255,224,102);
            case "chaos": return Color.rgb(205,132,255);
            case "physical": case "defences": case "armour": return Color.rgb(201,163,107);
            case "critical": return Color.rgb(176,150,255);
            case "minion": return Color.rgb(150,214,143);
            default: return Color.rgb(235,235,235);
        }
    }

    /** "name  [tag][tag]" with chips; unknown tags are skipped. */
    static CharSequence withChips(String name,String[] tags,float density) {
        SpannableStringBuilder out=new SpannableStringBuilder(name);
        for (String tag:tags) {
            String label=name(tag);
            if (label==null) continue;
            out.append(' ');
            int start=out.length();
            out.append(label);
            out.setSpan(new Chip(color(tag),density),start,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    /** PoEDB badges ({data-tag, text}); the tag picks the colour ("craftingcold" etc. also work). */
    static CharSequence withBadges(String name,List<String[]> badges,float density) {
        SpannableStringBuilder out=new SpannableStringBuilder(name);
        for (String[] badge:badges) {
            out.append(' ');
            int start=out.length();
            out.append(badge[1]);
            String tag=badge[0]==null?"":badge[0].replaceFirst("^crafting","");
            out.setSpan(new Chip(color(tag),density),start,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    private static final class Chip extends ReplacementSpan {
        private final int textColor;
        private final float density;
        private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
        Chip(int textColor,float density) {
            this.textColor=textColor;this.density=density;
            fill.setColor(Color.rgb(47,78,120));
        }
        private float size(Paint paint) {return paint.getTextSize()*0.78f;}
        @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm) {
            float old=paint.getTextSize();
            paint.setTextSize(size(paint));
            int width=(int)(paint.measureText(text,start,end)+10*density);
            paint.setTextSize(old);
            return width;
        }
        @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint) {
            float old=paint.getTextSize();
            int oldColor=paint.getColor();
            paint.setTextSize(size(paint));
            float width=paint.measureText(text,start,end)+10*density;
            Paint.FontMetrics m=paint.getFontMetrics();
            float h=m.descent-m.ascent+4*density;
            float cy=y+(m.ascent+m.descent)/2f;
            canvas.drawRoundRect(new RectF(x+1*density,cy-h/2,x+width-1*density,cy+h/2),5*density,5*density,fill);
            paint.setColor(textColor);
            canvas.drawText(text,start,end,x+5*density,y,paint);
            paint.setTextSize(old);
            paint.setColor(oldColor);
        }
    }
}
