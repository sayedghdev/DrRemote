package net.darremote;

import android.content.Context;
import android.widget.*;
import android.view.View;

public final class ProgressPanel extends LinearLayout {
    final TextView text;
    final ProgressBar bar;
    final TransferMeter meter;
    final Runnable tick=new Runnable(){public void run(){
        TransferMeter.ViewState state=meter.state();
        boolean visible=!state.label.isEmpty();
        text.setVisibility(visible?View.VISIBLE:View.GONE);
        bar.setVisibility(visible?View.VISIBLE:View.GONE);
        if(visible){
            text.setText(state.label);bar.setIndeterminate(state.percent<0);
            if(state.percent>=0)bar.setProgress(state.percent);
        }
        postDelayed(this,400);
    }};
    public ProgressPanel(Context c,TransferMeter meter){
        super(c);this.meter=meter;setOrientation(VERTICAL);
        text=new TextView(c);text.setTextSize(15);text.setTextColor(0xffddede8);addView(text);
        bar=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);addView(bar,new LayoutParams(-1,-2));
    }
    protected void onAttachedToWindow(){super.onAttachedToWindow();tick.run();}
    protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
}
