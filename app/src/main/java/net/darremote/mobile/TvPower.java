package net.darremote.mobile;

import android.app.AlertDialog;
import android.security.keystore.*;
import android.widget.EditText;
import java.net.*;
import java.io.*;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAPublicKey;
import java.util.concurrent.*;
import javax.net.ssl.*;
import javax.security.auth.x500.X500Principal;
import net.darremote.*;

final class TvPower {

    private final Main a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean busy;
    private volatile CompletableFuture<String> prompt;
    private volatile SSLSocket current;
    final MenuSession navigation;
    TvPower(Main screen){a=screen;navigation=new MenuSession(screen,worker);}
    void close(){
        CompletableFuture<String> pending=prompt;if(pending!=null)pending.cancel(false);
        navigation.stop();worker.shutdownNow();
        SSLSocket s=current;
        if(s!=null)new Thread(()->{try{s.close();}catch(Exception ignored){}}).start();
    }
    private void codeDialog(CompletableFuture<String> answer){
        if(a.isFinishing()||a.isDestroyed()||answer.isDone()){answer.cancel(false);return;}
        EditText input=new EditText(a);input.setSingleLine();input.setHint("A1B2C3");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog d=new net.darremote.IconButton.Dialog(a).setTitle(net.darremote.Lang.t("ربط ريموت النظام","Pair system remote"))
            .setMessage(net.darremote.Lang.t("اكتب كود Android TV الظاهر على التلفزيون. بعد الربط اختار الزر المطلوب من جديد.","Enter the Android TV code shown on TV. After pairing, select your action again."))
            .setView(input).setNegativeButton(net.darremote.Lang.t("إلغاء","Cancel"),(x,w)->answer.cancel(false))
            .setPositiveButton(net.darremote.Lang.t("ربط","Pair"),null).setOnCancelListener(x->answer.cancel(false)).show();
        d.getButton(-1).setOnClickListener(v->{
            String code=input.getText().toString().trim();
            if(!code.matches("(?i)[a-f0-9]{6}")){input.setError(net.darremote.Lang.t("أدخل 6 خانات","Enter 6 characters"));return;}
            answer.complete(code);d.dismiss();
        });
        answer.whenComplete((v,e)->a.runOnUiThread(()->{if(!a.isDestroyed()&&d.isShowing())d.dismiss();}));
    }
    private void systemInputs(){
        if(busy||!a.connected())return;
        new IconButton.Dialog(a).setTitle(Lang.t("ريموت النظام","System remote"))
            .setItems(new String[]{Lang.t("فتح قائمة المداخل","TV input list"),"HDMI 1","HDMI 2","HDMI 3","HDMI 4"},
                (dialog,which)->action(false,which))
            .setNegativeButton(Lang.t("إلغاء","Cancel"),null).show();
    }
    private static final int MENU=5,SLEEP=6;
    void powerOptions(){
        if(busy||!a.connected())return;
        new IconButton.Dialog(a).setTitle(Lang.t("الطاقة","Power"))
            .setItems(new String[]{Lang.t("السكون","Standby"),Lang.t("إيقاف كلي","Shut down"),Lang.t("قائمة الإيقاف","Power menu")},(d,i)->{
                if(i==2){tvCommand("POWER_DIALOG1");return;}
                if(i==1){
                    String target=a.host,identity=a.code;
                    new IconButton.Dialog(a).setTitle(Lang.t("إيقاف تشغيل التلفزيون بالكامل؟","Shut down the TV?"))
                        .setMessage(Lang.t("هيتوقف العرض لكل المستخدمين. ممكن تحتاج الريموت الأصلي للتشغيل تاني.","This stops playback for everyone. You may need the original remote to turn the TV on again."))
                        .setPositiveButton(Lang.t("نعم","Yes"),(v,w)->{
                            if(target.equals(a.host)&&identity.equals(a.code))tvCommand("SHUTDOWN1");
                        }).setNegativeButton(Lang.t("لا","No"),null).show();
                    return;
                }
                new IconButton.Dialog(a).setTitle(Lang.t("وضع الشاشة في السكون؟","Put the TV in standby?"))
                    .setMessage(Lang.t("للإيقاظ عبر الشبكة، فعّل الإيقاظ على التلفزيون واحفظ عنوان MAC للواي فاي أو الكابل في إعدادات الاتصال. الدعم حسب الموديل.","For network wake, enable it on the TV and save the active Wi-Fi or Ethernet MAC in Connection settings. Support varies by TV."))
                    .setPositiveButton(Lang.t("نعم","Yes"),(v,w)->action(false,SLEEP))
                    .setNegativeButton(Lang.t("لا","No"),null).show();
            }).setNegativeButton(Lang.t("إلغاء","Cancel"),null).show();
    }
    void menu(){
        if(busy||!a.connected())return;
        if(!navigation.press("MENU"))options();
    }
    void options(){
        if(busy||!a.connected())return;
        new IconButton.Dialog(a).setTitle(Lang.t("خيارات الشاشة","TV options"))
            .setItems(new String[]{Lang.t("زر القائمة (Menu)","Remote Menu key"),Lang.t("إعدادات التلفزيون","TV settings")},
                (d,i)->{if(i==0){if(!navigation.press("MENU"))action(true,MENU);}else tvCommand("TV_SETTINGS1");})
            .setNegativeButton(Lang.t("إلغاء","Cancel"),null).show();
    }
    private void tvCommand(String command){
        if(busy||!a.connected())return;
        navigation.stop();
        final String host=a.host,id=a.code;
        busy=true;
        worker.execute(()->{
            try(Peer caps=new Peer(host,id,"FEATURES","")){
                caps.ok();
                if(!java.util.Arrays.asList(caps.in.readUTF().split(" ")).contains(command)){
                    a.msg(Lang.t("حدّث تطبيق التلفزيون إلى 2.1.13 لاستخدام هذا الخيار","Update the TV app to 2.1.13 for this option"));return;
                }
                if(!host.equals(a.host)||!id.equals(a.code)||!a.visible)return;
                try(Peer peer=new Peer(host,id,command,command.equals("SHUTDOWN1")?"CONFIRM_POWER_OFF":"")){
                    peer.ok();
                    if(command.equals("SHUTDOWN1")){
                        a.msg(Lang.t("تم اختيار إيقاف التشغيل على التلفزيون","Power off selected on TV"));
                        return;
                    }
                    if(command.equals("POWER_DIALOG1")){
                        a.msg(Lang.t("اختر إيقاف التشغيل على التلفزيون لو ظهر في القائمة","Select Power off on the TV if available"));
                        return;
                    }
                    a.msg(command.equals("TV_PANEL1")?Lang.t("اختار بالأسهم واضغط OK","Use arrows and OK to select"):Lang.t("تم إرسال طلب الإعدادات","Settings requested"));
                }
            }catch(Exception e){a.fail(e);}finally{busy=false;}
        });
    }
    void inputs(){
        if(busy||!a.connected())return;
        new IconButton.Dialog(a).setTitle(Lang.t("مصدر الصورة","Input / Source"))
            .setItems(new String[]{Lang.t("عرض على التلفزيون","Show on TV"),Lang.t("اختيار من الموبايل","Choose on phone"),Lang.t("ريموت النظام","System remote")},
                (d,i)->{if(i==0)tvCommand("TV_PANEL1");else if(i==1)phoneInputs();else systemInputs();})
            .setNegativeButton(Lang.t("إلغاء","Cancel"),null).show();
    }
    private void phoneInputs(){
        if(busy||!a.connected())return;
        final String host=a.host,identity=a.code;
        busy=true;
        a.msg(Lang.t("جاري قراءة المداخل…","Reading TV inputs…"));
        worker.execute(()->{
            String[] ids=null,titles=null;
            String reason=null;
            try{
                try(Peer caps=new Peer(host,identity,"FEATURES","")){
                    caps.ok();
                    if(!java.util.Arrays.asList(caps.in.readUTF().split(" ")).contains("INPUTS1"))
                        reason=Lang.t("حدّث Dr Remote على التلفزيون إلى 2.0.4 لعرض المداخل مباشرة.","Update Dr Remote on the TV to 2.0.4 to list inputs directly.");
                }
                if(reason==null)try(Peer peer=new Peer(host,identity,"INPUTS1","")){
                    peer.ok();
                    int n=peer.in.readInt();
                    if(n<0||n>48)throw new IOException();
                    if(n==0)reason=Lang.t("التلفزيون ما أظهرش أي مداخل للتطبيق. جرّب ريموت النظام.","No inputs reported by Android. Try the system remote.");
                    ids=new String[n];titles=new String[n];
                    for(int i=0;i<n;i++){ids[i]=peer.in.readUTF();titles[i]=peer.in.readUTF();}
                }
            }catch(Peer.Denied ex){busy=false;a.fail(ex);return;}
            catch(Exception ex){reason=Lang.t("تعذّر قراءة المداخل. افتح Dr Remote على التلفزيون وتأكد من الاتصال.","Cannot read inputs. Open Dr Remote on TV and check the connection.");}
            final String error=reason;
            final String[] keys=ids,labels=titles;
            a.runOnUiThread(()->{
                busy=false;
                if(a.isDestroyed()||!a.visible||!identity.equals(a.code)||!host.equals(a.host))return;
                a.msg(host);
                android.app.AlertDialog.Builder b=new IconButton.Dialog(a).setTitle(Lang.t("مصدر الصورة","Input / Source"))
                    .setNeutralButton(Lang.t("ريموت النظام","System remote"),(dialog,w)->systemInputs())
                    .setNegativeButton(Lang.t("إلغاء","Cancel"),null);
                if(error!=null)b.setMessage(error).setPositiveButton(Lang.t("إعادة المحاولة","Retry"),(dialog,w)->phoneInputs());
                else b.setItems(labels,(dialog,i)->{
                    if(host.equals(a.host)&&identity.equals(a.code))a.request("SELECT_INPUT1",keys[i]);
                });
                b.show();
            });
        });
    }
    void action(boolean repair){action(repair,-1);}
    private void action(boolean repair,int slot){
        if(busy||!a.connected())return;
        String host=a.host,identity=a.code;
        String key="power.v3."+identity.substring(0,64);
        String pin=repair?null:a.prefs.getString(key,null);
        if(pin==null){
            new net.darremote.IconButton.Dialog(a).setTitle(net.darremote.Lang.t("ربط ريموت نظام Android TV؟","Pair Android TV system remote?"))
                .setMessage(net.darremote.Lang.t("هيظهر كود على التلفزيون لربط الموبايل بريموت النظام. الربط منفصل عن Dr Remote ويمكن إلغاؤه من إعدادات التلفزيون.","The TV will show a code for its system remote. This pairing is separate and can be revoked in TV settings."))
                .setNegativeButton(net.darremote.Lang.t("لا","No"),null).setPositiveButton(net.darremote.Lang.t("نعم","Yes"),(d,w)->run(host,identity,key,null,slot)).show();
        }else if(slot>=0){
            run(host,identity,key,pin,slot);
        }
    }
    String wakePin(){
        String id=a.code;
        return id!=null&&id.length()>=64&&!a.host.isEmpty()?a.prefs.getString("power.v3."+id.substring(0,64),null):null;
    }
    void requestWake(String host,String identity,int ticket){
        String pin=wakePin();
        if(pin==null||busy||!identity.equals(a.code)||!host.equals(a.host))return;
        navigation.stop();
        worker.execute(()->{
            if(!a.visible||!host.equals(a.host)||!identity.equals(a.code))return;
            try(SSLSocket s=PowerClient.load(a).connect(host,pin)){
                current=s;
                s.setSoTimeout(3000);
                PowerWire.ready(s.getInputStream(),s.getOutputStream(),true);
                if(!a.wakePending(ticket,host,identity))return;
                PowerWire.wake(s.getOutputStream());
                // Allow the non-toggle wake routes to finish before considering a single short key.
                Thread.sleep(3500);
                if(!a.wakePending(ticket,host,identity))return;
                String model;
                try(Peer p=new Peer(host,identity,"PING","")){
                    p.socket.setSoTimeout(1500);p.ok();model=p.in.readUTF();
                }
                PowerState before=readPower(host,identity);
                if(before!=PowerState.STANDBY||!a.wakePending(ticket,host,identity))return;
                Thread.sleep(600);
                long start=android.os.SystemClock.elapsedRealtime();
                PowerState now=readPower(host,identity);
                if(a.wakePending(ticket,host,identity)&&android.os.SystemClock.elapsedRealtime()-start<1200)
                    PowerWire.sharpWake(s.getOutputStream(),model,before,now);
            }catch(Exception unavailable){/* The LAN wake path and state polling run independently. */}
            finally{current=null;}
        });
    }
    private PowerState readPower(String host,String identity){
        try(Peer p=new Peer(host,identity,"STATE",FileJob.id(a))){
            p.socket.setSoTimeout(1800);p.ok();
            p.in.readUTF();p.in.readUTF();p.in.readUTF();p.in.readBoolean();p.in.readUTF();
            return PowerState.fromWire(p.in.read());
        }catch(Exception e){return PowerState.UNKNOWN;}
    }
    private void standby(String host,String identity,String model,java.io.OutputStream out)throws Exception{
        PowerState before=readPower(host,identity);
        if(before!=PowerState.ON){
            a.msg(before==PowerState.STANDBY?Lang.t("الشاشة في السكون بالفعل","Already in standby"):
                Lang.t("لم أتمكن من تأكيد أن الشاشة شغالة. لم أرسل الباور","Could not verify TV is on. Power key not sent"));
            return;
        }
        if(a.isDestroyed()||!a.visible||!host.equals(a.host)||!identity.equals(a.code))return;
        PowerWire.sleep(out,before,model);
        a.msg(Lang.t("جارٍ التحقق من السكون…","Checking standby…"));
        PowerState after=PowerState.UNKNOWN;
        for(int delay:new int[]{1200,1800,2000}){
            Thread.sleep(delay);
            if(a.isDestroyed()||!a.visible||!host.equals(a.host)||!identity.equals(a.code))return;
            after=readPower(host,identity);
            if(after!=PowerState.ON)break;
        }
        if(!host.equals(a.host)||!identity.equals(a.code))return;
        a.msg(after==PowerState.STANDBY?Lang.t("العرض متوقف حاليًا","Display is currently off"):
            after==PowerState.ON?Lang.t("الشاشة لم تستجب لأمر السكون. راجع إعدادات الطاقة والتشغيل السريع","TV is still on. Check standby and quick start settings"):
            Lang.t("تعذّر تأكيد السكون. راجع التلفزيون","Standby unconfirmed. Check TV"));
    }
    private void run(String host,String identity,String key,String pin,int slot){
        if(busy||!host.equals(a.host)||!identity.equals(a.code))return;
        navigation.stop();
        busy=true;a.msg(pin==null?net.darremote.Lang.t("جارٍ طلب كود Android TV","Requesting Android TV code"):net.darremote.Lang.t("جارٍ الاتصال بريموت النظام","Connecting to system remote"));
        worker.execute(()->{
            String stage=net.darremote.Lang.t("تعذّر الاتصال بتطبيق Dr Remote. اختار الشاشة من الاتصال","Cannot reach Dr Remote. Choose a TV under Connect.");
            try{
                // Check that the phone still has permission to control this receiver.
                String model;
                try(Peer p=new Peer(host,identity,"PING","")){p.ok();model=p.in.readUTF();}
                stage=net.darremote.Lang.t("تعذّر تجهيز شهادة الموبايل","Phone certificate unavailable");
                PowerClient client=PowerClient.load(a);
                stage=pin==null?net.darremote.Lang.t("تعذّر الاتصال بخدمة ريموت Android TV على الشاشة","Cannot reach Android TV remote service"):net.darremote.Lang.t("تعذّر الاتصال بريموت النظام. راجع ربط الباور في إعدادات الاتصال","Cannot reach system remote. Check power pairing in Connection settings.");
                try(SSLSocket s=client.connect(host,pin)){
                    current=s;
                    InputStream in=s.getInputStream();OutputStream out=s.getOutputStream();
                    if(pin==null){
                        stage=net.darremote.Lang.t("خدمة الريموت لم تُصدر الكود. أغلق أي طلب ربط مفتوح وحاول مجددًا","No code issued. Close pending pairing prompts and retry.");
                        PowerWire.begin(in,out);
                        RSAPublicKey tv=(RSAPublicKey)s.getSession().getPeerCertificates()[0].getPublicKey();
                        CompletableFuture<String> answer=new CompletableFuture<>();prompt=answer;
                        a.runOnUiThread(()->codeDialog(answer));
                        String code=answer.get(90,TimeUnit.SECONDS);
                        stage=net.darremote.Lang.t("الكود غير مطابق. اطلب كود جديد من الشاشة","Incorrect code. Request another on TV.");
                        byte[] proof=PowerWire.proof((RSAPublicKey)client.cert.getPublicKey(),tv,code);
                        stage=net.darremote.Lang.t("التلفزيون لم يؤكد الربط. اطلب كود جديد","TV did not confirm. Request a new code.");
                        PowerWire.pair(in,out,40,PowerWire.msg(1,proof),41);
                        a.prefs.edit().putString(key,Common.hex(Pairing.hash(tv.getEncoded()))).apply();
                        a.msg(net.darremote.Lang.t("تم الربط. اختار الأمر المطلوب مرة تانية","Paired. Select the command again."));
                    }else{
                        stage=net.darremote.Lang.t("ريموت النظام غير جاهز. تأكد أن الشاشة شغالة وأعد ربط الباور","System remote unavailable. Check TV power and pair again.");
                        PowerWire.ready(in,out);
                        if(a.isDestroyed()||!a.visible||!host.equals(a.host)||!identity.equals(a.code))return;
                        if(slot==MENU||slot==SLEEP){
                            stage=Lang.t("تعذّر إرسال الأمر إلى ريموت النظام","System remote command failed");
                            if(slot==MENU){
                                PowerWire.menu(out);
                                a.msg(Lang.t("تم إرسال زر القائمة. لو لم يستجب اختار إعدادات التلفزيون","Menu sent. If unchanged, choose TV settings"));
                            }else standby(host,identity,model,out);
                            return;
                        }
                        if(slot>=0){
                            stage=Lang.t("تعذّر إرسال أمر المصدر","Could not send input command");
                            PowerWire.input(out,slot);
                            a.msg(slot==0?Lang.t("تم إرسال زر المصدر","Source key sent"):
                                Lang.t("أُرسل الطلب. لو المدخل لم يتغيّر افتح قائمة المداخل","Request sent. If unchanged, try the TV input list"));
                            return;
                        }
                    }
                }
            }catch(CancellationException e){a.msg(net.darremote.Lang.t("تم إلغاء الربط","Pairing cancelled"));}
            catch(TimeoutException e){a.msg(net.darremote.Lang.t("انتهى وقت إدخال الكود. اطلب كود جديد","Code expired. Request another."));}
            catch(SSLHandshakeException e){
                a.msg(slot==MENU?Lang.t("جرّب إعدادات التلفزيون من القائمة","Try TV settings under Menu"):slot>=0&&slot<=4?Lang.t("تعذّر الاتصال الآمن بريموت النظام. اختر المدخل من المصدر مباشرة.","System remote TLS failed. Choose an input directly under Source."):stage);
            }
            catch(Exception e){a.msg(stage+"  ·  "+e.getClass().getSimpleName());}
            finally{busy=false;current=null;if(prompt!=null)prompt.cancel(false);prompt=null;}
        });
    }
}
