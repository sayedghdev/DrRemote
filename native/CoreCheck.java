import net.darremote.HandSteps;
import net.darremote.RustCore;
import java.util.Random;

public class CoreCheck {
    static void check(boolean ok){ if(!ok)throw new AssertionError(); }
    public static void main(String[] args) {
        HandSteps hand=new HandSteps();
        hand.begin(0,0);
        check(hand.update(9,0,2,false)==0);
        check(hand.update(10,0,2,false)==14);
        check(hand.update(-6,0,2,false)==13);
        check(hand.update(-6,-500,1,true)==52);
        check(RustCore.arrow(0,0,100,30)==5);
        check(RustCore.arrow(-80,0,100,30)==3);
        check(RustCore.arrow(80,80,100,30)==0);
        check(RustCore.point(11,0,10,10)==null);
        check(RustCore.point(5,10,10,10)[0]==.5f);
        check(RustCore.subnet(0x0a000001,0x0a0000ff,24)==1);
        check(RustCore.subnet(0x0a000001,0x0a000100,24)==0);
        check(RustCore.power(-2,1)==0 && RustCore.power(0,1)==2);
        check(RustCore.power(2,0)==0 && RustCore.power(1,1)==1);
        check(RustCore.chunk(Long.MAX_VALUE,-1,1)==0);
        check(RustCore.chunk(90,100,11)==0 && RustCore.chunk(90,100,10)==1);
        check(RustCore.chunk(0,-1,131073)==0);
        check(RustCore.pace(6000,0,0,1)==((4000L<<32)|(24L<<16)));
        check(RustCore.pace(4000,24,49,0)==((4300L<<32)|(18L<<16)));
        Random r=new Random(220);
        for(int i=0;i<100000;i++){
            float x=r.nextFloat()*2000-1000;
            int width=1+r.nextInt(4096),speed=i%3;
            int gain=speed==0?11000:speed==1?15500:20500;
            check(RustCore.delta(x,width,speed)==Math.max(-10000,Math.min(10000,Math.round(x*gain/width))));
        }
        System.out.println("PASS native core and 100000 pointer comparisons");
    }
}
