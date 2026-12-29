import dev.ender3721.mcmod.Economy.Line;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;

/** Run after compileJava with: java -cp build/classes/java/main tools/GenerateMills.java */
public class GenerateMills {
    static final Path ROOT = Path.of("src/main/resources");
    static final String ASSET = "assets/mcmod/";
    static final int DARK = 0x152630, STEEL = 0x375565, EDGE = 0x739197, COPPER = 0xC07643;
    static final String[] GLYPHS = {
        "0011100/0111110/1110111/1111111/1011111/1111011/1111111",
        "0001000/0011100/0111110/0011100/0111110/1111111/0001000",
        "0001000/0101010/0111110/0001000/1101011/0111110/0001000",
        "0011100/1111011/1100011/0011110/1100101/1110101/1111011",
        "0011100/0111110/1101110/1011111/1111111/0111110/0011100",
        "0000000/0011110/0111111/1100011/1111110/0111100/0000000",
        "0001000/0011000/0110000/1111111/0000110/0001100/0001000",
        "0001000/0001000/0011100/1111111/0011100/0001000/0001000",
        "0111110/1101011/1111111/0111110/0111110/0011100/0001000",
        "0011100/0111110/1101011/1101011/1101011/0111110/0011100",
        "0111110/1100001/1011101/1010101/1011111/1100000/0111110"
    };

    static int shade(int c, double k) {
        int v = 0;
        for (int i = 0; i < 24; i += 8) v |= Math.clamp((int) ((c >> i & 255) * k), 0, 255) << i;
        return v;
    }

    static BufferedImage plate(int base, int edge) {
        BufferedImage p = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int d = Math.min(Math.min(x, 15 - x), Math.min(y, 15 - y));
                double light = 1 + (Math.floorMod(x * 19 + y * 43 + x * y, 11) - 5) * .017;
                int c = switch (d) {
                    case 0 -> DARK;
                    case 1 -> shade(edge, (x + y < 16) ? 1.17 : .72);
                    case 2 -> shade(base, .72);
                    default -> base;
                };
                p.setRGB(x, y, shade(c, light));
            }
        }
        return p;
    }

    static void rect(BufferedImage p, int x, int y, int w, int h, int color) {
        for (int i = x; i < x+w; i++) for (int j = y; j < y+h; j++) p.setRGB(i, j, color);
    }

    static void image(String name, BufferedImage p) throws IOException {
        Path file = ROOT.resolve(ASSET + "textures/block/" + name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(p, "PNG", file.toFile());
    }

    static void json(String name, String json) throws IOException {
        Path file = ROOT.resolve(name + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.strip() + "\n");
    }

    static void glyph(Line line) throws IOException {
        BufferedImage front = plate(DARK, STEEL);
        int c = line.color;
        String[] rows = GLYPHS[line.ordinal()].split("/");
        for (int i = 0; i < 7; i++) for (int j = 0; j < 7; j++) {
            if (rows[j].charAt(i) == '1') front.setRGB(i+4, j+4, shade(c, 1.18 - j * .08));
        }
        for (int x = 4; x <= 10; x += 2) front.setRGB(x, 12, shade(c, 1.25));
        for (int x : new int[]{2,13}) for (int y : new int[]{2,13}) front.setRGB(x, y, 0xEBA867);
        image(line.id + "_panel", front);

        BufferedImage cap = plate(STEEL, COPPER);
        for (int y=2; y<14; y++) for (int x=2; x<14; x++) {
            double dist = Math.hypot(x - 7.5, y - 7.5);
            boolean tooth = Math.abs(x - 7.5) < 1 || Math.abs(y - 7.5) < 1 || Math.abs(x - 7.5) == Math.abs(y - 7.5);
            int color = dist < 2.5 ? shade(c, 1.18) : dist < 3.6 ? DARK :
                    dist < 4.75 || (tooth && dist < 5.8) ? shade(c, .75 + (15 - y) * .028) : DARK;
            cap.setRGB(x, y, color);
        }
        image(line.id + "_cap", cap);
    }

    static String box(String from, String to, String texture) {
        var faces = new StringJoiner(", ");
        for (String dir : new String[]{"north", "east", "south", "west", "up", "down"}) {
            String tex = texture.equals("body") && (dir.equals("up") || dir.equals("down")) ? "frame" : texture;
            faces.add("\"" + dir + "\":{\"uv\":[0,0,16,16],\"texture\":\"#" + tex + "\"}");
        }
        return "    {\"from\":[" + from + "],\"to\":[" + to + "],\"faces\":{" + faces + "}}";
    }

    public static void main(String[] args) throws IOException {
        BufferedImage frame = plate(STEEL, EDGE);
        for (int i=0; i<3; i++) {
            rect(frame, 3, 4+i*3, 10, 2, DARK);
            rect(frame, 3, 4+i*3, 10, 1, 0x56727A);
        }
        image("mill_frame", frame);
        image("mill_copper", plate(COPPER, 0xFEBD74));
        var parts = new StringJoiner(",\n");
        parts.add(box("0,0,0", "16,2,16", "frame"));
        parts.add(box("1,2,1", "15,14,15", "body"));
        for (int x : new int[]{0,13}) for (int z : new int[]{0,13}) {
            parts.add(box(x + ",2," + z, (x+3) + ",14," + (z+3), "copper"));
        }
        parts.add(box("0,14,0", "16,15,16", "frame"));
        parts.add(box("1,15,1", "15,16,15", "cap"));
        json(ASSET + "models/block/mill", """
                {
                  "parent": "minecraft:block/block",
                  "textures": {"particle":"mcmod:block/mill_frame","frame":"mcmod:block/mill_frame","copper":"mcmod:block/mill_copper"},
                  "elements": [
                %s
                  ]
                }""".formatted(parts));
        for (Line line : Line.values()) {
            String id = line.blockId();
            glyph(line);
            json(ASSET + "blockstates/" + id, """
                    {"variants":{"":{"model":"mcmod:block/%s"}}}""".formatted(id));
            json(ASSET + "models/block/" + id, """
                    {"parent":"mcmod:block/mill","textures":{"body":"mcmod:block/%s_panel","cap":"mcmod:block/%s_cap"}}"""
                    .formatted(line.id, line.id));
            json(ASSET + "models/item/" + id, """
                    {"parent":"mcmod:block/%s"}""".formatted(id));
            json("data/mcmod/loot_table/blocks/" + id, """
                    {"type":"minecraft:block","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"mcmod:%s"}],
                      "conditions":[{"condition":"minecraft:survives_explosion"}]}]}""".formatted(id));
        }
        String ids = Arrays.stream(Line.values()).map(line -> "\"mcmod:" + line.blockId() + "\"").collect(Collectors.joining(",\n    "));
        json("data/minecraft/tags/block/mineable/pickaxe", "{\n  \"replace\":false,\n  \"values\":[\n    " + ids + "\n  ]\n}");
    }
}
