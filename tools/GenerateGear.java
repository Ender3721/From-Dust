import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original flat-color voxel art. Run with JDK 21 from the project root. */
public final class GenerateGear {
    private static final Path ROOT = Path.of("src/main/resources/assets/mcmod");
    private static final int DARK = 0x0E1527;
    private static final int[][] PALETTES = {
        {0x372432,0x773C35,0xB75A38,0xE98A42,0xFFC96C,0xFFEEBE,0x5AF3DD,0xEEFFFB},
        {0x101A37,0x203966,0x225F85,0x328FB0,0x4ADAD3,0xCBFFF0,0xFFE170,0xFFFFD2},
        {0x231641,0x4A216D,0x763DAA,0xAC5CD9,0xE3ACFF,0xFFE7F7,0xFFCF46,0xFFFFCA},
        {0x311025,0x801439,0xCB2452,0xF14F47,0xFFBD4A,0xFFFEAF,0xFFF857,0xFFFFFF}
    };
    private static void pixel(BufferedImage img, int x, int y, int c) { img.setRGB(x,y,c | 0xFF000000); }
    private static void rect(BufferedImage img, int x, int y, int w, int h, int c) {
        for (int j=0;j<h;j++) for (int i=0;i<w;i++) pixel(img,x+i,y+j,c);
    }
    private static void shape(BufferedImage img, int c, int... coords) {
        Graphics2D g=img.createGraphics();
        int n=coords.length/2;
        int[] xs=new int[n], ys=new int[n];
        for(int k=0;k<n;k++) { xs[k]=coords[k*2]; ys[k]=coords[k*2+1]; }
        g.setColor(new Color(c));
        g.fillPolygon(xs,ys,n);
        g.dispose();
    }
    private static final String[] PIECES={"sword","pickaxe","axe","shovel","hoe","helmet","chestplate","leggings","boots"};
    private static final String[][] RECIPES={
        {"I","I","S"}, {"III"," S "," S "}, {"II","IS"," S"}, {"I","S","S"}, {"II"," S"," S"},
        {"III","I I"}, {"I I","III","III"}, {"III","I I","I I"}, {"I I","I I"}
    };
    // 0..4 gunmetal to silver, 5..7 gemstone shadow, body and glint.
    private static int[] metal(int tier) {
        if (tier==3) return new int[]{0x0C132B,0x232145,0x214872,0x34B5BC,0xBBFFE9,0x9F5739,0xFFC459,0xFFFAAD};
        int[] edge={0x234994,0x52288C,0x9D380F};
        int[] gem={0x3289F3,0xAC60F3,0xFB781A};
        int[] light={0x96E8FF,0xF4B4FF,0xFFD25D};
        return new int[]{0x323844,0x646F7E,0x9FA9B4,0xD6DCE2,0xF8FCFF,edge[tier],gem[tier],light[tier]};
    }

    private static BufferedImage ingot(int tier) {
        var b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var p=tier==3?new int[]{DARK,0x182245,0x15467A,0x1CADAA,0x56FFCE,0xE6FFFF,0xFFBB4C,0xFFFDCA}:PALETTES[tier];
        shape(b,DARK,1,16,18,5,28,8,31,18,13,29,1,25);
        shape(b,p[1],2,17,18,6,27,9,30,18,13,28,2,24);
        shape(b,p[2],2,17,13,20,13,27,2,24);
        shape(b,p[3],12,20,27,9,29,17,13,27);
        shape(b,p[4],3,16,18,6,27,9,12,20);
        shape(b,p[5],3,16,18,6,23,8,9,18);
        shape(b,p[2],4,16,18,7,25,9,11,18);
        shape(b,p[3],7,16,19,8,24,9,11,17);
        shape(b,p[4],13,20,27,10,28,11,14,22);
        shape(b,p[2],14,25,29,16,29,18,13,27);
        shape(b,p[5],3,17,13,20,13,22,3,19);
        rect(b,3,21,1,3,p[4]); rect(b,12,22,1,4,p[3]);
        for(int j=0;j<3;j++) {
            int x=15+j*5,y=21-j*3;
            rect(b,x,y,3,1,p[1]);pixel(b,x+1,y+1,p[2]);
        }
        if (tier==3) {
            shape(b,p[1],10,14,16,8,22,10,16,16);
            shape(b,0xB66A2D,11,14,16,9,21,10,16,15);
            shape(b,p[6],12,13,16,9,20,10,16,14);
            rect(b,15,11,3,1,p[7]);rect(b,16,10,1,3,p[7]);
            for(int i=0;i<5;i++) { pixel(b,5+i,20+i/3,p[6]);pixel(b,6+i,24+i/3,0xB66A2D); }
            for(int i=0;i<4;i++) rect(b,18+2*i,21-i,1,2,p[6]);
        }
        if (tier>=2) {
            rect(b,5,7,5,1,p[6]);rect(b,7,5,1,5,p[6]);pixel(b,7,7,p[7]);
            rect(b,24,24,3,1,p[4]);rect(b,25,23,1,3,p[4]);pixel(b,25,24,p[7]);
        }
        return tier >= 2 ? prismatic(b) : b;
    }
    // A thin travelling reflection across the facets. Keep the silhouette and
    // transparency identical in every frame so the extruded item model stays solid.
    private static BufferedImage prismatic(BufferedImage bar) {
        final int count = 32;
        var frames = new BufferedImage(32, 32*count, BufferedImage.TYPE_INT_ARGB);
        int[] tones = {0x957DFF,0x639FFF,0x5DE9FF,0x99FFE0,0xFFFFCB,0xFFFFFF,0xFFE389,0xFF98C7,0xD38BFF};
        for(int n=0; n<count; ++n) for(int y=0; y<32; ++y) for(int x=0; x<32; ++x) {
            int c=bar.getRGB(x,y);
            if((c>>>24)==0) continue;
            int d=(int)Math.round((x-y*.38)-((n-6)*1.55-6));
            if (x<=9 && y<=9 || x>=24 && y>=23) {
                float t=(n+(x<10?0:16))/(float)count;
                int color=Color.HSBtoRGB(t,.43F,1F);
                c=(c&0xFFFFFF)==PALETTES[2][7]?0xFFFFFFFF:color;
            } else if ((c&0xFFFFFF)!=DARK && Math.abs(d)<=4) {
                float strength=(1-Math.abs(d)*.165F)*(y>25-x*.44?.67F:.92F);
                int rgb=tones[d+4], result=0xFF000000;
                for (int bit=0; bit<24; bit+=8)
                    result |= Math.round((c>>bit&255)*(1-strength)+(rgb>>bit&255)*strength)<<bit;
                c=result;
            }
            frames.setRGB(x,32*n+y,c);
        }
        return frames;
    }
    private static BufferedImage domain() {
        var b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        int frame=0x0C1126, purple=0x482985, violet=0x8756D6, lilac=0xD999FF;
        int mint=0x54F3DE, pale=0xD5FFF4, jade=0x197975, ocean=0x0F3449;
        shape(b,frame,0,13,16,5,32,13,32,19,16,29,0,19);
        shape(b,purple,1,14,16,21,31,14,31,18,16,27,1,18);
        shape(b,violet,1,15,16,22,16,26,1,18);
        shape(b,lilac,3,17,14,22,14,24,3,18);
        shape(b,violet,18,22,29,16,29,18,18,24);
        shape(b,pale,1,13,16,6,31,13,16,21);
        shape(b,ocean,2,13,16,6,30,13,16,20);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            int x=16+4*(i-j),y=13+2*(i+j);
            int color=i==0 && j==0 ? 0xFFCF60 : (i+j)%2==0 ? mint : jade;
            shape(b,color,x-3,y,x,y-2,x+3,y,x,y+2);
        }
        rect(b,15,21,2,4,mint);
        rect(b,15,22,2,1,pale);
        for(int x:new int[]{4,26}){
            rect(b,x,7,2,6,frame);
            rect(b,x,7,1,5,mint);
            rect(b,x,6,2,2,pale);
        }
        rect(b,15,2,2,8,0xF4AC37);
        rect(b,12,5,8,2,0xF4AC37);
        rect(b,14,4,4,4,0xFFDA63);
        rect(b,15,5,2,2,0xFFFDEA);
        return b;
    }
    private static BufferedImage equipment(int tier,int kind){
        var b=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        int[] p=metal(tier);
        if(kind<5){
            for(int i=1;i<12;i++){
                int y=15-i;
                rect(b,i-1,y-1,3,3,DARK);
            }
            for(int i=1;i<12;i++){
                int y=15-i;
                pixel(b,i,y,i%4==1?p[6]:0xD99753);
                pixel(b,i+1,y,i%4==1?p[5]:0x764530);
            }
            pixel(b,1,14,p[7]);
        }
        switch(kind){
            case 0 -> {
                for(int i=6;i<15;i++){
                    int y=15-i;
                    rect(b,i-1,y-1,3,3,p[0]);
                }
                for(int i=6;i<15;i++){
                    int y=15-i;
                    pixel(b,i,y,i==14?p[4]:p[6]);pixel(b,i-1,y,p[4]);pixel(b,i,y+1,p[2]);
                }
                pattern(b,2,7,p,"xx.....","x7x....",".x65x..","..x77x.","..x765x","...xx6x","....xxx");
                pixel(b,5,10,p[4]);
            }
            case 1 -> pattern(b,3,0,p,".xxxxx.......","x34443xx.....",".xx23676x....","...xx5732x...",".....x5243x..","......xx243x.","........x232x",".........x23x","..........x3x","..........x3x","...........x.");
            case 2 -> pattern(b,4,0,p,".....xxx....","...xx43xx...","..x443236x..",".x44323576x.","x443225776x.","x432215652x.","x3211xx522x.",".x11x..x23x.","..xx....x3x.",".........x..");
            case 3 -> pattern(b,7,0,p,"....xxxx.","..xx4443x",".x432223x","x4321623x","x321673x.","x21672x..",".x562x...","..xxx....");
            case 4 -> pattern(b,3,0,p,"...xxxxx....",".xx44433x...","x43322676x..",".xxxx5576x..",".....xx52x..",".......xx...");
            case 5 -> pattern(b,1,1,p,"...xxxxxxxx...",".xx34444332xx.","x343337633322x","x432257652222x","x322216612211x","x321111111211x","x766666666667x","x2x........x2x","x3x........x1x","x2x........x1x",".x..........x.");
            case 6 -> pattern(b,0,0,p,".xxxx......xxxx.","x4432x....x2332x","x43226xxxx62211x","x32226766762111x","x66653266235666x","x21222377321121x",".xx3222772211xx.","...x32266211x...","...x32155111x...","...x32222211x...","...x43333221x...","...x22222211x...","...x15566551x...","...x26777762x...","....xxxxxxxx....");
            case 7 -> pattern(b,2,1,p,".xxxxxxxxxx.","x4333333322x","x7666556667x","x3322772221x","x3221552111x","x321xxxx211x","x32xx..xx11x","x32x....x21x","x66x....x66x","x37x....x72x","x32x....x21x","x21x....x11x",".xx......xx.");
            case 8 -> pattern(b,1,3,p,"..xxxx..xxxx..",".x3443xx3432x.",".x3221xx3221x.",".x6776xx6776x.",".x3221xx3221x.",".x3221xx3221x.","x43321xx22332x","x43221xx22231x","x11111xx11111x",".xxxxx..xxxxx.");
        }
        return b;
    }
    private static BufferedImage armor(int tier,boolean inner) {
        var b=new BufferedImage(64,32,BufferedImage.TYPE_INT_ARGB);
        var p=metal(tier);
        // Classic biped UV regions. Both arm and leg mirrors use the same left edge.
        if(!inner) {
            rect(b,8,0,16,8,p[2]);rect(b,8,0,8,1,p[4]);rect(b,11,0,2,8,p[6]);
            rect(b,0,8,32,8,p[2]);
            for(int i=0;i<32;i+=8) {
                pattern(b,i,8,p,"43333332","32266221","21777712","15566551","12211221","62100126","52100125","x111111x");
            }
            for(int i=9;i<=14;i++)for(int j=12;j<16;j++)b.setRGB(i,j,0);
            rect(b,10,11,4,1,p[1]);rect(b,11,10,2,2,p[7]);
        }
        rect(b,20,16,16,4,p[3]);rect(b,16,20,24,12,p[1]);
        for(int i:new int[]{20,32}) {
            if(inner) {
                pattern(b,i,26,p,"21222212","23333332","15566551","76677667","15566551","11111111");
            } else {
                pattern(b,i,20,p,"43322334","33611633","22766722","21277212","22177122","31166113","23255232","22211222","32222223","11111111","56677665","01166110");
            }
        }
        for(int i:new int[]{0,40}){
            if(i==40 && inner)continue;
            rect(b,i+4,16,8,4,p[3]);
            rect(b,i,20,16,12,p[1]);
            for(int side=0;side<4;side++){
                int u=i+side*4;
                if(i==40) pattern(b,u,20,p,"4332","3221","6776","5665","2112","2332","1221","1001","3553","2772","2111","1001");
                else if(inner) pattern(b,u,20,p,"5665","3322","2211","2211","3221","6776","1761","3221","2111","2332","2111","1001");
                else pattern(b,u,20,p,"2111","1001","1001","1001","1001","2112","4332","6776","5665","3221","2332","1000");
            }
        }
        return b;
    }

    private static BufferedImage pack(int tier) {
        var b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        int[] p=metal(tier);
        int hide=tier==0?0xA96638:tier==1?0x62437A:0x8B3E23;
        int leather=tier==0?0xDD9654:tier==1?0x9672A6:0xC86936;
        int trim=tier==0?0x744228:tier==1?0x362D55:0x562620;
        if(tier==3) {hide=0x20213E;leather=0x30536B;trim=0x0D1325;}
        rect(b,10,1,12,7,DARK);rect(b,11,2,10,5,p[2]);rect(b,13,3,6,4,DARK);
        rect(b,13,4,6,2,0x000000);for(int x=13;x<19;x++)b.setRGB(x,4,0);
        rect(b,4,8,24,20,DARK);rect(b,7,5,18,25,DARK);
        rect(b,1,14,30,12,DARK);
        for(int x:new int[]{2,26}){
            rect(b,x,15,4,10,trim);rect(b,x,15,4,3,leather);
            rect(b,x,17,4,2,p[5]);rect(b,x+1,17,2,1,p[7]);
            rect(b,x,20,3,4,hide);rect(b,x+1,20,1,4,leather);
        }
        rect(b,5,9,22,18,trim);rect(b,7,7,18,21,hide);
        rect(b,8,6,16,2,leather);rect(b,8,10,16,18,leather);
        rect(b,6,9,20,7,hide);rect(b,6,8,20,6,leather);
        rect(b,8,7,16,2,0xF1C182);rect(b,9,7,9,1,p[4]);
        rect(b,7,15,18,2,trim);rect(b,10,16,12,1,p[1]);
        for(int x:new int[]{8,21}){
            rect(b,x,6,3,15,DARK); rect(b,x+1,6,2,12,p[5]);rect(b,x+1,7,1,6,p[6]);
            rect(b,x-1,13,5,5,p[0]);rect(b,x,14,3,3,p[3]);rect(b,x+1,15,1,1,trim);
        }
        rect(b,7,20,18,7,trim);rect(b,8,19,16,9,DARK);
        rect(b,9,20,14,7,hide);rect(b,9,20,14,1,leather);rect(b,10,21,12,5,trim);
        rect(b,9,26,14,1,p[1]);rect(b,11,26,10,1,p[3]);
        for(int i=0;i<=tier;i++){int x=15-2*tier+4*i; rect(b,x,21,2,4,p[6]);rect(b,x,21,2,2,p[7]);}
        shape(b,DARK,11,11,16,7,21,11,16,16);
        shape(b,p[5],12,11,16,8,20,11,16,15);
        shape(b,p[6],13,11,16,8,19,11,16,14);
        rect(b,15,9,2,3,p[7]);pixel(b,15,10,p[4]);
        return b;
    }
    private static String exportPack(int tier,Path recipes) throws Exception {
        String id=new String[]{"increment_pack","infinite_pack","advanced_pack"}[tier];
        String ingot="increment_"+"i".repeat(tier+1);
        save("item/"+id,pack(tier));
        Files.writeString(ROOT.resolve("models/item/"+id+".json"),
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"mcmod:item/"+id+"\"}}\n");
        Files.writeString(recipes.resolve(id+".json"),"""
                {
                  "type": "%s",
                  "category": "equipment",
                  "pattern": ["III", "ICI", "III"],
                  "key": {"I": {"item":"mcmod:%s"}, "C": {"item":"%s"}},
                  "result": {"id":"mcmod:%s","count":1}
                }
                """.formatted(tier==0?"minecraft:crafting_shaped":"mcmod:upgrade_pack",ingot,
                    tier==0?"minecraft:chest":tier==1?"mcmod:increment_pack":"mcmod:infinite_pack",id));
        return id;
    }
    private static void exportEquipment() throws Exception {
        Path data=Path.of("src/main/resources/data/mcmod");
        Path recipes=Files.createDirectories(data.resolve("recipe"));
        Path unlocks=Files.createDirectories(data.resolve("advancement/recipes"));
        var sheet=new BufferedImage(1100,300,BufferedImage.TYPE_INT_RGB);
        var g=sheet.createGraphics();
        g.setColor(new Color(0x10191E)); g.fillRect(0,0,1100,300);
        for(int tier=0;tier<3;tier++) {
            String suffix="i".repeat(tier+1);
            String ingot="increment_"+suffix;
            save("models/armor/"+ingot+"_layer_1",armor(tier,false));
            save("models/armor/"+ingot+"_layer_2",armor(tier,true));
            g.drawImage(ingot(tier),2,100*tier+2,96,96,null);
            var known=new java.util.StringJoiner(", ");
            for(int k=0;k<PIECES.length;k++){
                String id="increment_"+PIECES[k]+"_"+suffix;
                var art=equipment(tier,k);
                save("item/"+id,art);
                g.drawImage(art,100*k+110,100*tier+10,80,80,null);
                Files.writeString(ROOT.resolve("models/item/"+id+".json"),
                        "{\"parent\":\"minecraft:item/"+(k<5?"handheld":"generated")+"\",\"textures\":{\"layer0\":\"mcmod:item/"+id+"\"}}\n");
                String stick=k<5?", \"S\": {\"item\":\"minecraft:stick\"}":"";
                String pattern=String.join("\", \"",RECIPES[k]);
                Files.writeString(recipes.resolve(id+".json"),"""
                        {
                          "type": "minecraft:crafting_shaped",
                          "category": "equipment",
                          "pattern": ["%s"],
                          "key": {"I": {"item":"mcmod:%s"}%s},
                          "result": {"id":"mcmod:%s","count":1}
                        }
                        """.formatted(pattern,ingot,stick,id));
                known.add("\"mcmod:"+id+"\"");
            }
            String bag=exportPack(tier,recipes);
            g.drawImage(pack(tier),1002,100*tier+2,96,96,null);
            known.add("\"mcmod:"+bag+"\"");
            Files.writeString(unlocks.resolve(ingot+".json"),"""
                    {
                      "criteria": {"got_ingot": {"trigger":"minecraft:inventory_changed",
                        "conditions":{"items":[{"items":"mcmod:%s"}]}}},
                      "rewards":{"recipes":[%s]}
                    }
                    """.formatted(ingot,known));
        }
        g.dispose();
        var dir=Files.createDirectories(Path.of("docs/screenshots/v4"));
        ImageIO.write(sheet,"png",dir.resolve("equipment.png").toFile());
    }
    private static BufferedImage compass(int frame) {
        var b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for(int x=0;x<32;x++) for(int y=0;y<32;y++) {
            double dx=x-15.5,dy=y-15.5,r=Math.hypot(dx,dy);
            if(r>14.75)continue;
            boolean bright=dx+dy<0;
            int c=r>13.55?DARK:r>12.25?(bright?0xFFE09A:0x9F4D35):
                    r>11.5?(bright?0xE49141:0x653649):r>10.5?DARK:r>9.5?0x277D83:
                    r>7.7?0x15384B:0x0E2137;
            if(r>7&&r<=10 && Math.abs(Math.sin(Math.atan2(dy,dx)*8))<.23) c=0x76CBBB;
            pixel(b,x,y,c);
        }
        for (int i=0;i<4;i++) {
            int u=new int[]{15,28,15,2}[i],v=new int[]{2,15,28,15}[i];
            rect(b,u-1,v-1,4,4,DARK);rect(b,u,v,2,2,0xFFE18F);
        }
        double angle=frame*2*Math.PI/32;
        for(int x=1;x<31;x++) for(int y=1;y<31;y++){
            double dx=x-15.5, dy=y-15.5;
            double across=dx*Math.cos(angle)+dy*Math.sin(angle);
            double along=dx*Math.sin(angle)-dy*Math.cos(angle);
            double limit=along>0?11.7:9.8;
            double width=4.85*(1-Math.abs(along)/limit);
            if(Math.abs(across)<width+.45)pixel(b,x,y,DARK);
            if(Math.abs(across)<width-.35) {
                int face=along>=0?(across<0?0xD9FFF6:0x3DE6C5):(across<0?0xF29152:0xBE5A35);
                pixel(b,x,y,face);
            }
        }
        shape(b,DARK,12,16,16,12,20,16,16,20);
        shape(b,0x66FFE2,13,16,16,13,19,16,16,19);
        rect(b,15,15,2,2,0xFFFFFF);
        return b;
    }

    private static void pattern(BufferedImage b,int x,int y,int[] p,String... rows) {
        for(int j=0;j<rows.length;j++) for(int i=0;i<rows[j].length();i++){
            char c=rows[j].charAt(i);
            if(c!='.')pixel(b,x+i,y+j,c=='x'?DARK:p[c-'0']);
        }
    }
    private static BufferedImage hunter(int tier) {
        var b=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        int[] p=PALETTES[tier];
        // North, south, edge and crown armor. The transparent second head layer projects the visor.
        rect(b,0,0,32,16,p[1]);rect(b,8,0,8,8,p[2]);rect(b,16,0,8,8,DARK);
        for(int u:new int[]{0,16,24}) pattern(b,u,8,p,"32232223","11111111","22100122","110xx011","x026620x","10033001","22100122","1x1111x1");
        pattern(b,8,8,p,"23433432","10244201","20x66x02","1xxxxxx1","067xx760","20x66x02","31011013","2x1xx1x2");
        pattern(b,40,8,p,".2.44.2.","..3223..","3..66..3","12....21","........","3......3","23....32",".1....1.");
        if(tier>0) {
            pattern(b,32,8,p,"..4..44.",".34.443.","..333...","...2....");
            pattern(b,48,8,p,".44..4..",".344.43.","...333..","....2...");
            pattern(b,40,0,p,"2......2","3..44..3","1..33..1","...22...","...22...","...33...","...44...","...55...");
        }
        if(tier>=2)pattern(b,40,8,p,"4.3663.4","34344343",".3.77.3.","2......2","........","4......4","34....43",".2....2.");
        rect(b,16,16,24,16,p[1]);
        pattern(b,20,20,p,"43x00x34","24311342","12433421","01x66x10","12677621","01x66x10","21x44x12","12322321","0x1001x0","33266233","22133122","1x1001x1");
        pattern(b,32,20,p,"33322333","11233211","10x22x01","01x66x10","1x2442x1","00166100","0x1221x0","1x1331x1","21x00x12","33244233","21011012","xx0xx0xx");
        for(int u:new int[]{16,28}) pattern(b,u,20,p,"3223","2112","1101","1000","2111","1001","2111","1001","2111","3333","2222","1001");
        for(int[] uv:new int[][]{{40,16},{32,48},{0,16},{16,48}}) {
            int x=uv[0],y=uv[1]; boolean arm=x>16;
            rect(b,x,y,16,16,p[1]);
            for(int u=0;u<4;u++){
                int a=x+u*4;
                if(arm) pattern(b,a,y+4,p,"3443","2332","1261","1021","01x0","1101","x00x","3223","2332","1661","10x1","x00x");
                else pattern(b,a,y+4,p,"1011","x01x","1001","2112","2332","1221","01x0","1661","3223","2112","1101","xxxx");
            }
            rect(b,x+4,y,4,4,p[3]);
        }
        return b;
    }
    private static void save(String file,BufferedImage img)throws Exception{
        Path f=ROOT.resolve("textures/"+file+".png");Files.createDirectories(f.getParent());
        ImageIO.write(img,"png",f.toFile());
    }
    private static void needles()throws Exception{
        var model=new StringBuilder("{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {\"layer0\": \"mcmod:item/increment_compass\"},\n  \"overrides\": [\n");
        for(int i=0;i<32;i++){
            String item="bearing_"+i;
            save("item/"+item,compass(i));
            Files.writeString(ROOT.resolve("models/item/"+item+".json"),
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"mcmod:item/"+item+"\"}}\n");
            model.append("    {\"predicate\":{\"mcmod:bearing\":").append((i+1)/32.0)
                    .append("},\"model\":\"mcmod:item/").append(item).append("\"}");
            if(i<31)model.append(",");
            model.append("\n");
        }
        Files.writeString(ROOT.resolve("models/item/increment_compass.json"),model.append("  ]\n}\n").toString());
    }
    private static void finalTier() throws Exception {
        save("item/final_ingot",ingot(3));
        Files.writeString(ROOT.resolve("textures/item/final_ingot.png.mcmeta"),
                "{\"animation\":{\"frametime\":2,\"interpolate\":true}}\n");
        save("item/final_pack",pack(3));
        save("models/armor/increment_final_layer_1",armor(3,false));
        save("models/armor/increment_final_layer_2",armor(3,true));
        for(int kind=0;kind<PIECES.length;kind++)save("item/final_"+PIECES[kind],equipment(3,kind));
    }
    public static void main(String[] args)throws Exception{
        finalTier();
        if(args.length>0 && args[0].equals("--final-only"))return;
        String[] items={"increment_i","increment_ii","increment_iii","increment_compass"};
        Files.writeString(ROOT.resolve("textures/item/increment_iii.png.mcmeta"),
                "{\"animation\":{\"frametime\":2,\"interpolate\":true}}\n");
        save("item/increment_domain",domain());
        if (args.length==1 && args[0].equals("--ingots")) {
            for(int i=0;i<3;i++) save("item/"+items[i],ingot(i));
            return;
        }
        String[] skins={"copper","rift","eclipse","charge"};
        for(int i=0;i<4;i++){
            save("item/"+items[i],i==3?compass(4):ingot(i));
            save("entity/"+skins[i],hunter(i));
            Files.writeString(ROOT.resolve("models/item/"+items[i]+".json"),
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"mcmod:item/"+items[i]+"\"}}\n");
        }
        needles();
        exportEquipment();
    }
}
