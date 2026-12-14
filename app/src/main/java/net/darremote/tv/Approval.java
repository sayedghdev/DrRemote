package net.darremote.tv;

import android.app.AlertDialog;
import java.io.IOException;
import java.util.concurrent.*;

final class Approval {
    private static Main screen;
    private static CompletableFuture<Integer> pending;
    private static AlertDialog dialog;

    static synchronized Main current(){return pending==null?screen:null;}
    static synchronized void visible(Main activity) { screen = activity; }

    static synchronized void hidden(Main activity) {
        if (screen != activity) return;
        screen = null;
        if (pending != null) pending.complete(0);
        if (dialog != null) dialog.dismiss();
    }

    private static final Semaphore slots=new Semaphore(4,true);
    private static final Semaphore turn=new Semaphore(1,true);
    static int confirm(String digits,String phone) throws Exception {
        if(!slots.tryAcquire())throw new IOException(net.darremote.Lang.t("طلبات الاقتران مشغولة، جرّب بعد قليل","Pairing queue full. Try again shortly"));
        long end=android.os.SystemClock.elapsedRealtime()+55000;
        try{
            if(!turn.tryAcquire(40,TimeUnit.SECONDS))throw new IOException(net.darremote.Lang.t("انتهى انتظار الاقتران","Pairing queue timed out"));
            try{return confirmOne(digits,phone,end);}finally{turn.release();}
        }finally{slots.release();}
    }
    private static int confirmOne(String digits,String phone,long end) throws Exception {
        final Main activity;
        final CompletableFuture<Integer> choice = new CompletableFuture<>();
        synchronized (Approval.class) {
            if (screen == null) throw new IOException(net.darremote.Lang.t("افتح Dr Remote على الشاشة وجرّب تاني","Open Dr Remote on the TV and try again."));
            if (pending != null) throw new IOException(net.darremote.Lang.t("فيه طلب اقتران تاني على الشاشة","Another pairing is pending."));
            activity = screen;
            pending = choice;
        }
        activity.runOnUiThread(() -> {
            synchronized (Approval.class) {
                if (screen != activity || pending != choice || choice.isDone()) return;
                dialog = new net.darremote.IconButton.Dialog(activity)
                    .setTitle(net.darremote.Lang.t("تأكيد اقتران الموبايل","Confirm phone pairing"))
                    .setMessage(phone+net.darremote.Lang.t("\nطابق الرقم على الموبايل  ","\nMatch the code on your phone  ")+digits+net.darremote.Lang.t("\nالسماح المؤقت ينتهي عند إيقاف الاستقبال أو بعد دقيقتين بدون اتصال.","\nTemporary permission ends when reception stops or after two idle minutes."))
                    .setNegativeButton(net.darremote.Lang.t("رفض","Decline"),(d,w)->choice.complete(0))
                    .setNeutralButton(net.darremote.Lang.t("السماح مرة واحدة","Allow once"),(d,w)->choice.complete(1))
                    .setPositiveButton(net.darremote.Lang.t("السماح دائمًا","Always allow"),(d,w)->choice.complete(2))
                    .setOnCancelListener(d -> choice.complete(0)).show();
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
            }
        });
        try { return choice.get(Math.max(1,end-android.os.SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS); }
        catch (TimeoutException e) { throw new IOException(net.darremote.Lang.t("انتهى وقت التأكيد. جرّب تاني.","Confirmation timed out. Try again.")); }
        finally {
            final AlertDialog old;
            synchronized(Approval.class){
                old=dialog;
                if(pending==choice){pending=null;dialog=null;}
            }
            if(old!=null)activity.runOnUiThread(old::dismiss);
        }
    }
}
