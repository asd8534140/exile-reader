package tw.poepocket.reader;

import android.content.Context;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** Edits the same reminder records that the running desktop pet checks on the main thread. */
final class PetReminderManager {
    private final Context activity;
    private final PetOverlayDialogs overlay;
    private final PetSettings settings;
    private final LinearLayout rows;

    PetReminderManager(Context activity,PetSettings settings) {this(activity,settings,null);}

    PetReminderManager(Context activity,PetSettings settings,PetOverlayDialogs overlay) {
        this.activity=activity;
        this.settings=settings;
        this.overlay=overlay;
        rows=column();
    }

    void show() {
        ScrollView scroll=new ScrollView(activity);
        scroll.addView(rows);
        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle("桌寵提醒").setView(scroll)
            .setNeutralButton("新增提醒",null).setPositiveButton("完成",null).create();
        dialog.setOnShowListener(ignored->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view->edit(null));
            render();
        });
        show(dialog,false);
    }

    private void show(AlertDialog dialog,boolean editor) {
        if (overlay==null) dialog.show(); else overlay.show(dialog,editor,null);
    }

    private void render() {
        rows.removeAllViews();
        List<PetReminders.Reminder> reminders=read();
        if (reminders.isEmpty()) {
            TextView empty=new TextView(activity);
            empty.setText("目前沒有提醒。");
            rows.addView(empty);
            return;
        }
        for (PetReminders.Reminder reminder:reminders) {
            CheckBox enabled=new CheckBox(activity);
            enabled.setText(reminder.describe());
            enabled.setChecked(reminder.enabled);
            enabled.setOnCheckedChangeListener((view,on)->update(reminder.id,
                old->old.enabled==on?old:PetReminders.toggled(old,on,System.currentTimeMillis())));
            rows.addView(enabled);
            TextView due=new TextView(activity);
            due.setText(reminder.enabled?"下次提醒 "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
                .format(new Date(reminder.dueWall)):"已關閉");
            rows.addView(due);
            LinearLayout actions=new LinearLayout(activity);
            Button edit=new Button(activity);
            edit.setText("編輯");
            edit.setOnClickListener(view->edit(reminder.id));
            Button delete=new Button(activity);
            delete.setText("刪除");
            delete.setOnClickListener(view->show(new AlertDialog.Builder(activity).setTitle("刪除這組提醒？")
                .setMessage(reminder.text).setNegativeButton("取消",null)
                .setPositiveButton("刪除",(dialog,which)->update(reminder.id,old->null)).create(),false));
            actions.addView(edit);
            actions.addView(delete);
            rows.addView(actions);
        }
    }

    private void edit(String id) {
        List<PetReminders.Reminder> current=read();
        int position=index(current,id);
        if (id!=null && position<0) {render();return;}
        if (id==null && current.size()>=PetCompanionRules.MAX_REMINDERS) {
            show(new AlertDialog.Builder(activity).setMessage("最多 20 組提醒。").setPositiveButton("確定",null).create(),false);
            return;
        }
        PetReminders.Reminder old=position<0?null:current.get(position);
        LinearLayout form=column();
        EditText text=new EditText(activity);
        text.setHint("提醒文字");
        text.setSingleLine(true);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(PetReminders.MAX_TEXT)});
        EditText amount=new EditText(activity);
        amount.setHint("間隔");
        amount.setInputType(InputType.TYPE_CLASS_NUMBER);
        amount.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});
        Spinner unit=new Spinner(activity);
        ArrayAdapter<String> units=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,new String[]{"分鐘","小時"});
        units.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        unit.setAdapter(units);
        CheckBox repeat=new CheckBox(activity);
        repeat.setText("重複提醒");
        form.addView(text);
        form.addView(amount);
        form.addView(unit);
        form.addView(repeat);
        if (old!=null) {
            text.setText(old.text);
            amount.setText(Integer.toString(old.amount));
            unit.setSelection(old.hours?1:0);
            repeat.setChecked(old.repeat);
        }
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(old==null?"新增提醒":"編輯提醒")
            .setView(form).setNegativeButton("取消",null).setPositiveButton("儲存",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            int interval;
            try {interval=Integer.parseInt(amount.getText().toString());}
            catch (NumberFormatException invalid) {amount.setError("請輸入整數間隔");return;}
            boolean hours=unit.getSelectedItemPosition()==1;
            try {PetCompanionRules.intervalMs(interval,hours);}
            catch (IllegalArgumentException invalid) {amount.setError(hours?"請輸入 1 到 168":"請輸入 1 到 10080");return;}
            try {
                String message=text.getText().toString();
                long now=System.currentTimeMillis();
                if (id==null) {
                    List<PetReminders.Reminder> latest=read();
                    latest.add(PetReminders.create(message,interval,hours,repeat.isChecked(),now,latest));
                    save(latest);
                } else {
                    update(id,record->PetReminders.edited(record,message,interval,hours,repeat.isChecked(),now));
                }
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) {text.setError(invalid.getMessage());}
        }));
        show(dialog,true);
    }

    private LinearLayout column() {
        LinearLayout layout=new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(20*activity.getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad/2,pad,pad/2);
        return layout;
    }

    private List<PetReminders.Reminder> read() {return PetReminders.parse(settings.remindersJson());}

    private static int index(List<PetReminders.Reminder> reminders,String id) {
        for (int i=0;i<reminders.size();i++) if (reminders.get(i).id.equals(id)) return i;
        return -1;
    }

    private void update(String id,java.util.function.UnaryOperator<PetReminders.Reminder> change) {
        List<PetReminders.Reminder> reminders=read();
        int position=index(reminders,id);
        if (position>=0) {
            PetReminders.Reminder updated=change.apply(reminders.get(position));
            if (updated==null) reminders.remove(position);
            else reminders.set(position,updated);
            save(reminders);
        } else render();
    }

    private void save(List<PetReminders.Reminder> reminders) {
        settings.saveReminders(PetReminders.toJson(reminders));
        PetCompanion.wake();   // it may be idle (no reminder was on)
        render();
    }
}
