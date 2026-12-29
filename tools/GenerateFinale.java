import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original pixel art for the forge and the end of the factory campaign. */
public final class GenerateFinale {
    static final Path ROOT=Path.of("src/main/resources/assets/mcmod/textures");
    static final int BLACK=0x0B0C1D, INK=0x16152B, DARK=0x242341, FACE=0x39375B, LIGHT=0x616181, MAUVE=0x9167CB,
        BRASS=0x9C5741, AMBER=0xF69C51, WARM=0xFFDD88, VIOLET=0x603AA5, GEM=0xB665F7, ROSE=0xF4B4FF,
        TEAL=0x188D9D, CYAN=0x4BFFDC, WHITE=0xF2FFFF;
    static void put(BufferedImage im,int x,int y,int c) { im.setRGB(x,y,0xFF000000|c); }
    static void save(BufferedImage im,String path) throws Exception {
        ImageIO.write(im,"png",ROOT.resolve(path+".png").toFile());
    }
    static int border(int x,int y) {
        int u=Math.min(x,31-x), v=Math.min(y,31-y);
        int d=Math.min(u,v);
        if (u+v<4 || d==0) return BLACK;
        if (u+v==4) return AMBER;
        if (d==1) return Math.min(x,y)==1 ? LIGHT:DARK;
        if (d==2) return FACE;
        if (d==3) return INK;
        if (u+v<12) return d==4?BRASS:d==5?WARM:AMBER;
        return d==4?BLACK:DARK;
    }
    static void forge() throws Exception {
        var side=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var top=new BufferedImage(32,32*32,BufferedImage.TYPE_INT_ARGB);
        for(int x=0;x<32;x++) for(int y=0;y<32;y++) {
            double u=x-15.5, v=y-15.5, r=Math.hypot(u,v), a=Math.atan2(u,v);
            int i=(int)Math.abs(u), j=(int)Math.abs(v), diamond=i+j;
            int c=border(x,y);
            if (i<=11 && j<=11) {
                if (j>=10 && i<=8) c=j==11?BRASS:AMBER;
                if (j<=9 && i<=11) c=i>=9 ? (j==4?CYAN:j<5?TEAL:FACE):INK;
                if (diamond<=10) c=BLACK;
                if (diamond==9) c=v<0?MAUVE:FACE;
                if (diamond==8) c=GEM;
                if (diamond==7) c=VIOLET;
                if (i<=5 && j<=6) {
                    // Copper anvil silhouette cut out of a luminous diamond.
                    if (y==12) c=WHITE;
                    if (y==13) c=WARM;
                    if (y==14 && x>11 && x<21) c=AMBER;
                    if (y>=15 && y<=18 && i<2) c=x==15?WARM:AMBER;
                    if (y==19 && i<4) c=BRASS;
                    if (y==20 && i<4) c=AMBER;
                }
                if (i>=8 && j==0) c=i==11?WARM:AMBER;
            }
            put(side,x,y,c);
            for(int frame=0;frame<32;frame++) {
                int t=border(x,y);
                double arc=a+frame*Math.PI/16;
                if (r<11.5) t=BLACK;
                if (r>=9 && r<11) {
                    double phase=Math.sin(arc*2);
                    t=phase>.93?WHITE:phase>.6?CYAN:phase>-.45?TEAL:FACE;
                }
                if (r>=7 && r<8) t=Math.cos(arc*2)>.15?AMBER:BRASS;
                if (diamond<=6) t=VIOLET;
                if (diamond<=5) t=Math.sin(arc*2)>.45?ROSE:GEM;
                if (diamond<=3) t=ROSE;
                if (diamond<=1 || Math.min(i,j)==0 && diamond<4) t=WHITE;
                if (Math.min(i,j)==0 && Math.max(i,j)>=11) t=Math.max(i,j)<14?WARM:BRASS;
                put(top,x,y+32*frame,t);
            }
        }
        save(side,"block/increment_forge_side");
        save(top,"block/increment_forge_top");
    }
    static void summon() throws Exception {
        var block=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var base=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var gem=new BufferedImage(16,16*24,BufferedImage.TYPE_INT_ARGB);
        var bronze=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        for(int x=0;x<32;x++)for(int y=0;y<32;y++) {
            int edge=Math.min(Math.min(x,31-x),Math.min(y,31-y));
            int u=(int)Math.abs(x-15.5),v=(int)Math.abs(y-15.5),r=u+v;
            int c=edge==0?0x351752:edge==1?(x<y?MAUVE:ROSE):edge<4?VIOLET:
                    (x+y<27 ? 0x9956E7 : x+y<36?0x7F3FC6:0x622D9D);
            if(edge>3) {
                if(r>15)c=0x4F247F;
                if(r==14)c=GEM;
                if(r==13)c=(y<16?ROSE:MAUVE);
                if(r==11)c=VIOLET;
                if(r<=9)c=0x492277;
                if(r==9)c=y<16?WARM:BRASS;
                if((u==0||u==4)&&v<4)c=v==3?AMBER:WARM;
            }
            put(block,x,y,c);
            int f=border(x,y);
            if(edge>3)f=r==12?VIOLET:r<12?INK:FACE;
            if((u==0||v==0)&&edge<=7)f=AMBER;
            if(r==9||r==8)f=r==9?GEM:VIOLET;
            if(r<5)f=r==4?TEAL:CYAN;
            put(base,x,y,f);
        }
        for(int x=0;x<16;x++)for(int y=0;y<16;y++) {
            int u=(int)Math.abs(x-7.5),v=(int)Math.abs(y-7.5),r=u+v;
            int e=Math.max(u,v);
            int b=e==7?BRASS:e==6?AMBER:y<7?WARM:0xCE7038;
            if(r<4)b=r==3?INK:VIOLET;
            put(bronze,x,y,b);
            for(int n=0;n<24;n++) {
                double k=Math.sin(n*Math.PI/12.0-x*.35-y*.12);
                int g=e==7?0x271344:e==6?MAUVE:r>=8?VIOLET:r>=6?GEM:TEAL;
                if(r==5)g=0x192542;
                if(r==4)g=k>0?WHITE:CYAN;
                if(r<=3)g=k>0.1?0x9EFFF1:0x45E5C2;
                if((u==0||v==0)&&r<4)g=WHITE;
                if(k>.93&&r>5)g=ROSE;
                put(gem,x,n*16+y,g);
            }
        }
        save(block,"block/increment_block_iii");
        save(base,"block/summon_pad");
        save(bronze,"block/summon_gold");
        save(gem,"block/summon_crystal");
        java.nio.file.Files.writeString(ROOT.resolve("block/summon_crystal.png.mcmeta"),
                "{\"animation\":{\"frametime\":2,\"interpolate\":true}}\n");
    }
    public static void main(String[] args)throws Exception { summon(); if(args.length==0)forge(); }
}
