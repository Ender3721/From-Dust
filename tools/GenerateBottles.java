import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original 32-pixel sprites. Letter strokes use a two-pixel grid for 16px inventory slots.
 * From the project root: java tools/GenerateBottles.java [optional-preview.png] */
public final class GenerateBottles {
    static final Path ROOT=Path.of("src/main/resources/assets/mcmod/textures/item");
    static final String[] NAMES={"small","medium","large"};
    static final int INK=0x0C1125, DARK=0x202641, GLASS=0x6588AC, SILVER=0xB8DAED, WHITE=0xF4FFFF;
    static final int[][] PALETTES={
        {0x122C54,0x15558C,0x147EC6,0x1BB7D4,0x57F9F4,0xBEFFFF},
        {0x311758,0x54207E,0x9033C5,0xB863EF,0xEDAAFF,0xFFE6FF},
        {0x541C32,0x8C3031,0xD9591F,0xF59825,0xFFDB50,0xFFFAA0}};
    static final int[][] WIDTHS={
        {5,5,7,9,10,10,10,10,10,10,10,10,10,10,10,10,10,9,7,0},
        {5,6,8,10,11,12,12,13,13,13,13,13,13,12,12,11,10,8,6,0},
        {7,9,11,13,14,14,14,14,14,14,14,14,13,12,11,10,9,7,5,0}};
    static final String[][] LETTERS={
        {"1001","1010","1100","1010","1001"},
        {"10001","11011","10101","10001","10001"},
        {"1110","1001","1110","1001","1110"}};
    static void pixel(BufferedImage im,int x,int y,int c) {
        if (x>=0 && y>=0 && x<32 && y<32) im.setRGB(x,y,c|0xff000000);
    }
    static void rect(BufferedImage im,int x,int y,int w,int h,int color) {
        for(int i=x;i<x+w;i++) for(int j=y;j<y+h;j++) pixel(im,i,j,color);
    }
    static void glint(BufferedImage im,int x,int y,int r,int c) {
        rect(im,x-r,y,2*r+1,1,c);
        rect(im,x,y-r,1,2*r+1,c);
        if (r>=3) rect(im,x-1,y-1,3,3,c);
        pixel(im,x,y,WHITE);
    }
    static void letter(BufferedImage im,int tier) {
        var glyph=LETTERS[tier];
        int left=16-glyph[0].length(),top=16;
        for(int pass=0;pass<2;pass++) for(int j=0;j<5;j++) for(int i=0;i<glyph[j].length();i++) {
            if (glyph[j].charAt(i)=='0') continue;
            int x=left+i*2,y=top+j*2;
            if(pass==0) rect(im,x-1,y-1,4,5,PALETTES[tier][0]);
            else rect(im,x,y,2,2,j<4?WHITE:PALETTES[tier][5]);
        }
    }
    static BufferedImage make(int tier,int frame) {
        var im=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        int[] pal=PALETTES[tier], widths=WIDTHS[tier];
        // Faceted glass shell, colored glaze at the edges, dark core for the emblem.
        for(int y=11;y<=29;y++) {
            int i=y-11, width=widths[i];
            for(int x=16-width;x<16+width;x++) {
                int u=Math.min(x,31-x),d=u+width-16;
                int edge=Math.min(d, (i==0?width:widths[i-1])+u-15);
                edge=Math.min(edge,widths[i+1]+u-15);
                int c=pal[2];
                if (edge<=0 || y==29) c=INK;
                else if (edge==1 || y==28) c=x<16 ? GLASS : DARK;
                else if (y<14 || (y==14 && (x<10||x>20))) c=x<14?SILVER:GLASS;
                else if (y==14 || (y==15 && x>20)) c=pal[5];
                else if (edge==2) c=x<16 ? pal[5] : pal[3];
                else if (edge==3 || y>=26) c=x<16 ? pal[4] : pal[2];
                else if (edge==4 || y<=16 || y>=25) c=pal[3];
                else if (x>=18 && y>=18 || y>22) c=pal[1];
                if (x<14 && edge==2 && y>=15 && y<=19) c=WHITE;
                if (tier==2 && y>=20 && edge==1) c=x<16?0xF6B442:0xB55626;
                pixel(im,x,y,c);
            }
        }
        int a=tier==0?4:5;
        rect(im,16-a,2,a*2,11,INK);
        rect(im,17-a,3,a*2-2,9,0x85422D);
        rect(im,17-a,3,a+1,3,0xDE8740);
        rect(im,17-a,3,3,2,0xFFCB7A);
        rect(im,17-a,9,a*2-2,4,GLASS);
        rect(im,17-a,10,2,3,WHITE);
        rect(im,19-a,10,2,3,SILVER);
        rect(im,14-a,6,a*2+4,5,INK);
        int[] rim=tier==0 ? new int[]{DARK,GLASS,SILVER,WHITE} : new int[]{0x87402B,0xD17A33,0xFFC759,0xFFF4AA};
        rect(im,15-a,7,a*2+2,3,rim[0]);
        rect(im,15-a,7,a*2+2,2,rim[1]);
        rect(im,15-a,7,a+4,2,rim[2]);
        rect(im,16-a,7,3,2,rim[3]);
        if (tier>0) {
            for(int x=13;x<=19;x++) for(int y=6;y<=12;y++) {
                int d=Math.abs(x-16)+Math.abs(y-9);
                if(d<=3)pixel(im,x,y,d==3?INK:d==2?pal[2]:d==1?pal[4]:WHITE);
            }
        }
        letter(im,tier);
        if(tier>0) glint(im,6,10,2,pal[4]);
        if(tier==2) {
            glint(im,25,6,frame<4?3:frame<8?2:1,pal[4]);
            glint(im,5,26,frame>=8&&frame<14?2:1,0x97FFFF);
            int t=frame;
            if (t<12) {
                int y=t+14;
                int x=16+widths[y-11]-4;
                glint(im,x,y,t==4||t==5?2:1,pal[5]);
            }
        } else glint(im,25,11,1,pal[5]);
        return im;
    }
    public static void main(String[] args) throws Exception {
        var preview=new BufferedImage(750,312,BufferedImage.TYPE_INT_RGB);
        for(int x=0;x<750;x++) for(int y=0;y<312;y++) preview.setRGB(x,y,y<234?0x13232B:0x8B8B8B);
        for(int t=0;t<3;t++) {
            int count=t==2?16:1;
            var atlas=new BufferedImage(32,32*count,BufferedImage.TYPE_INT_ARGB);
            for(int frame=0;frame<count;frame++) {
                var sprite=make(t,frame);
                for(int x=0;x<32;x++) for(int y=0;y<32;y++) {
                    int color=sprite.getRGB(x,y);
                    atlas.setRGB(x,y+32*frame,color);
                    if(frame!=0 || color==0) continue;
                    for(int u=0;u<7;u++) for(int v=0;v<7;v++) preview.setRGB(t*250+13+x*7+u,y*7+v,color);
                    for(int u=0;u<2;u++) for(int v=0;v<2;v++) preview.setRGB(t*250+93+x*2+u,238+y*2+v,color);
                    if(x%2==1 && y%2==1) preview.setRGB(t*250+174+x/2,262+y/2,color);
                }
            }
            ImageIO.write(atlas,"png",ROOT.resolve(NAMES[t]+"_dust_bottle.png").toFile());
        }
        if(args.length>0) ImageIO.write(preview,"png",Path.of(args[0]).toFile());
    }
}
