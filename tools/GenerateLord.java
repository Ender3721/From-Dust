import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original game sprites and the neutral metal atlas tinted by the domain boss renderer. */
public final class GenerateLord {
    static final Path DIR=Path.of("src/main/resources/assets/mcmod/textures");
    static final int INK=0x0D1025, DEEP=0x291D49, VIOLET=0x6544A0, LILAC=0xAB79EF, LIGHT=0xF6D1FF,
            BRONZE=0x884132, ORANGE=0xE58233, GOLD=0xFFBC41, LEMON=0xFFEF91, ICE=0xBFFFFC, AQUA=0x39E7E4,
            TEAL=0x1988A5, SEA=0x164169;
    static void pix(BufferedImage img,int x,int y,int c) {img.setRGB(x,y,0xff000000|c);}
    static void export(BufferedImage img,String name)throws Exception{
        ImageIO.write(img,"png",DIR.resolve(name+".png").toFile());
    }
    static BufferedImage relic(boolean seal) {
        var img=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<32;y++)for(int x=0;x<32;x++){
            double u=x-15.5,v=y-15.5,a=Math.abs(u),b=Math.abs(v);
            double d=Math.hypot(u,v),m=a+b,t=Math.max(a,b),shine=u+v;
            int color=-1;
            if(seal) {
                double oct=t+.4*Math.min(a,b);
                if(oct<13)color=INK;
                if(oct<11.8)color=shine<-2?LEMON:shine<6?GOLD:BRONZE;
                if(oct<10.6)color=shine<-5?GOLD:shine<4?ORANGE:BRONZE;
                if(oct<9)color=INK;
                if(oct<8)color=shine<-3?VIOLET:DEEP;
                if(Math.abs(a-b)<1 && d<14)color=INK;
                if(Math.abs(a-b)<1 && d>8 && d<12)color=ORANGE;
                if(Math.abs(a-9)+Math.abs(b-9)<=4)color=INK;
                if(Math.abs(a-9)+Math.abs(b-9)<=3)color=VIOLET;
                if(Math.abs(a-9)+Math.abs(b-9)<=2)color=LILAC;
                if(Math.abs(a-8.5)+Math.abs(b-8.5)<=1)color=LIGHT;
                if(Math.abs(a-8)+Math.abs(b-8)<=1 && (x>15||y>15))color=LILAC;
                if(Math.abs(a-9)+Math.abs(b-9)<1.2)color=LIGHT;
                if(m<8)color=INK;
                if(m<6.5)color=shine<0?LEMON:GOLD;
                if(m<5.5)color=TEAL;
                if(m<4.5)color=AQUA;
                if(m<3.5)color=ICE;
                if(a<1 && b<3)color=INK;
                if(a<1 && v==-1.5)color=LIGHT;
            } else {
                if(d<=13.8 && Math.min(a,b)>1.5)color=INK;
                if(d<=12.6 && Math.min(a,b)>2)color=shine<-5?LIGHT:shine<3?LILAC:VIOLET;
                if(d<=11.3 && Math.min(a,b)>2.5)color=shine<-1?VIOLET:DEEP;
                if(d<=9.75)color=INK;
                if(d<=8.25)color=SEA;
                if(Math.min(a,b)<=2.5 && t<=15) {
                    double needle=t+Math.min(a,b);
                    if(needle<=15.5)color=INK;
                    if(needle<=14.5 && Math.min(a,b)<=1.5)color=shine<0?LEMON:ORANGE;
                    if(needle<=13.5 && Math.min(a,b)<1)color=GOLD;
                }
                if(m<=10)color=INK;
                if(m<=8)color=shine<-3?ICE:shine<1?AQUA:TEAL;
                if(m<=6)color=DEEP;
                if(m<=4)color=shine<2?LIGHT:LILAC;
                if(m<=2)color=0xFFFFFF;
            }
            if(color!=-1)pix(img,x,y,color);
        }
        return img;
    }
    public static void main(String[] args)throws Exception{
        export(relic(true),"item/domain_seal");
        export(relic(false),"item/zero_core");
        var metal=new BufferedImage(32,16,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<16;y++)for(int x=0;x<32;x++) {
            int a=x%8,b=y%8;
            int n=a==7 || b==7 ? 110 : a==0 || b==0 ? 246 : 196+(x*11+y*13+x*y*7)%32;
            if(a==b && (a==1 || a==6))n=254;
            pix(metal,x,y,n*0x10101);
        }
        export(metal,"entity/lord");
    }
}
