package net.darremote.tv;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import net.darremote.Lang;

/** Private TV picker. All UI operations run on the main looper. */
public final class InputPanel extends Activity {
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static volatile InputPanel active;
    private static volatile CompletableFuture<Boolean> pending;
    private ListView list;
    private String[] ids;

    static synchronized void showOnTv(Context c)throws Exception{
        if(active!=null)return;
        if(InputSources.list(c).isEmpty())throw new IOException(Lang.t("لا توجد مداخل معلنة. جرّب ريموت النظام","No inputs reported. Try System remote."));
        CompletableFuture<Boolean> ack=new CompletableFuture<>();
        pending=ack;
        try{
            c.startActivity(new Intent(c,InputPanel.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if(!ack.get(2,TimeUnit.SECONDS))throw new IOException(Lang.t("المداخل غير متاحة","Inputs unavailable"));
        }catch(TimeoutException|RuntimeException e){
            throw new IOException(Lang.t("افتح Dr Remote على التلفزيون ثم حاول مجددًا","Open Dr Remote on the TV and retry"));
        }finally{pending=null;}
    }
    static boolean handle(String cmd)throws Exception{
        InputPanel target=active;
        if(target==null||!Arrays.asList("UP","DOWN","LEFT","RIGHT","OK","BACK").contains(cmd))return false;
        FutureTask<Boolean> action=new FutureTask<>(()->{
            if(active==target&&!target.isFinishing())target.navigate(cmd);
            return true;
        });
        ui.post(action);
        try{return action.get(2,TimeUnit.SECONDS);}finally{action.cancel(false);}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinkedHashMap<String,String> inputs;
        try{inputs=InputSources.list(this);}catch(RuntimeException ex){inputs=new LinkedHashMap<>();}
        if(inputs.isEmpty()){
            CompletableFuture<Boolean> ack=pending;if(ack!=null)ack.complete(false);
            finish();return;
        }
        ids=inputs.keySet().toArray(new String[0]);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(Lang.ar()?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        body.setBackgroundColor(0xff10182b);
        body.setPadding(dp(16),dp(12),dp(16),dp(12));
        TextView title=new TextView(this);
        title.setText(Lang.t("مصدر الصورة","Input / Source"));
        title.setTextSize(21);title.setTextColor(0xff76e7d8);
        title.setPadding(dp(10),0,dp(10),dp(12));body.addView(title);
        list=new ListView(this);
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_single_choice,new ArrayList<>(inputs.values())));
        list.setOnItemClickListener((parent,v,index,id)->select(index));
        body.addView(list,-1,Math.min(dp(56)*ids.length,(int)(getResources().getDisplayMetrics().heightPixels*.58f)));
        setContentView(body);
        getWindow().setLayout(Math.min(dp(380),(int)(getResources().getDisplayMetrics().widthPixels*.85f)),WindowManager.LayoutParams.WRAP_CONTENT);
        list.requestFocus();mark(0);
    }
    private void mark(int i){list.setItemChecked(i,true);list.setSelection(i);}
    private void navigate(String cmd){
        int i=Math.max(0,list.getCheckedItemPosition());
        switch(cmd){
            case "BACK":finish();break;
            case "OK":select(i);break;
            case "UP":case "LEFT":mark(Math.max(0,i-1));break;
            default:mark(Math.min(ids.length-1,i+1));
        }
    }
    private void select(int i){
        try{InputSources.open(this,ids[i]);finish();}
        catch(Exception ex){Toast.makeText(this,Lang.t("تعذّر فتح المدخل. جرّب ريموت النظام","Cannot open input. Try System remote."),Toast.LENGTH_LONG).show();}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        String cmd;
        switch(event.getKeyCode()){
            case KeyEvent.KEYCODE_DPAD_UP:cmd="UP";break;
            case KeyEvent.KEYCODE_DPAD_DOWN:cmd="DOWN";break;
            case KeyEvent.KEYCODE_DPAD_LEFT:cmd="LEFT";break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:cmd="RIGHT";break;
            case KeyEvent.KEYCODE_ENTER:case KeyEvent.KEYCODE_DPAD_CENTER:cmd="OK";break;
            default:return super.dispatchKeyEvent(event);
        }
        if(event.getAction()==KeyEvent.ACTION_DOWN&&!isFinishing()&&(!cmd.equals("OK")||event.getRepeatCount()==0))navigate(cmd);
        return true;
    }
    @Override protected void onResume(){
        super.onResume();if(isFinishing())return;
        active=this;CompletableFuture<Boolean> ack=pending;if(ack!=null)ack.complete(true);
    }
    @Override protected void onPause(){if(active==this)active=null;super.onPause();}
}
