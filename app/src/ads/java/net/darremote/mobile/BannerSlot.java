package net.darremote.mobile;
import android.content.pm.PackageManager;
import android.view.*;
import android.widget.*;
import com.google.android.gms.ads.*;
import com.google.android.ump.*;
import net.darremote.Lang;

// Only phone mode, only the Connect tab. An empty slot occupies no space.
final class BannerSlot {
    private final Main a;
    private final ConsentInformation consent;
    private final Button choices;
    private final FrameLayout slot;
    private AdView view;
    private boolean requested,ready,initializing,closed,loaded;
    private BannerSlot(Main a,LinearLayout page){
        this.a=a;
        consent=UserMessagingPlatform.getConsentInformation(a);
        choices=a.button(page,Lang.t("خصوصية الإعلانات","Ad privacy"),()->{
            remove();
            UserMessagingPlatform.showPrivacyOptionsForm(a,err->afterForm(err==null));
        });
        choices.setVisibility(View.GONE);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(a.INK);
        ((ViewGroup)a.scroll.getParent()).removeView(a.scroll);
        root.addView(a.scroll,new LinearLayout.LayoutParams(-1,0,1));
        slot=new FrameLayout(a);slot.setVisibility(View.GONE);
        root.addView(slot,new LinearLayout.LayoutParams(-1,-2));
        if(android.os.Build.VERSION.SDK_INT>=35){
            a.scroll.setOnApplyWindowInsetsListener(null);
            root.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(s.left,s.top,s.right,s.bottom);return i;
            });
        }
        a.setContentView(root);
    }
    static void attach(Main a,LinearLayout page){
        if(a.getPackageManager().hasSystemFeature("android.software.leanback")||
            (a.getResources().getConfiguration().uiMode&15)==4)return;
        a.banner=new BannerSlot(a,page);
    }
    static void update(Main a){if(a.banner!=null)a.banner.tick();}
    static void resume(Main a){if(a.banner!=null&&a.banner.view!=null)a.banner.view.resume();}
    static void pause(Main a){if(a.banner!=null&&a.banner.view!=null)a.banner.view.pause();}
    static void close(Main a){if(a.banner!=null){a.banner.closed=true;a.banner.remove();a.banner=null;}}
    private void remove(){
        if(view!=null){slot.removeAllViews();view.destroy();view=null;}
        loaded=false;slot.setVisibility(View.GONE);
    }
    private void afterForm(boolean success){
        if(closed)return;
        choices.setVisibility(consent.getPrivacyOptionsRequirementStatus()==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED?View.VISIBLE:View.GONE);
        ready=success&&consent.canRequestAds();
        tick();
    }
    private void tick(){
        if(closed)return;
        if(!requested && a.visible && a.hasWindowFocus() && !Cast.running){
            requested=true;
            consent.requestConsentInfoUpdate(a,new ConsentRequestParameters.Builder().build(),()->{
                if(!closed)UserMessagingPlatform.loadAndShowConsentFormIfRequired(a,err->afterForm(err==null));
            },err->afterForm(false));
        }
        boolean eligible=a.visible && a.selectedPanel==3 && !Cast.running && ready && consent.canRequestAds()
            && a.scroll.getWidth()>=a.dp(320) && a.getResources().getConfiguration().screenHeightDp>=480;
        slot.setVisibility(eligible&&loaded?View.VISIBLE:View.GONE);
        if(!eligible||initializing||view!=null)return;
        initializing=true;
        MobileAds.initialize(a.getApplicationContext(),status->a.runOnUiThread(()->{
            initializing=false;
            if(closed||!a.visible||!ready||!consent.canRequestAds()||a.selectedPanel!=3||Cast.running)return;
            try{
                String id=a.getPackageManager().getApplicationInfo(a.getPackageName(),PackageManager.GET_META_DATA).metaData.getString("net.darremote.BANNER_ID");
                final AdView banner=new AdView(a);view=banner;
                banner.setAdSize(AdSize.BANNER);banner.setAdUnitId(id);
                banner.setAdListener(new AdListener(){
                    public void onAdLoaded(){if(!closed&&view==banner){loaded=true;tick();}}
                    public void onAdFailedToLoad(LoadAdError error){if(view==banner)slot.setVisibility(View.GONE);}
                });
                slot.setPadding(0,a.dp(16),0,a.dp(4));
                slot.addView(banner,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
                banner.loadAd(new AdRequest.Builder().build());
            }catch(PackageManager.NameNotFoundException ignored){}
        }));
    }
}
