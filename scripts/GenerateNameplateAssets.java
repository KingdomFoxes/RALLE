import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/** Run with java scripts/GenerateNameplateAssets.java CourierPrime-Regular.ttf "Defeated Circles.gmd" Heliopolis.gmd.
 * Courier Prime lettering, layered Defeated Circles vortex rings, and Heliopolis storm maps. */
public class GenerateNameplateAssets {
    static final File ROOT = new File("src/main/resources/assets/ralle/textures");
    static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_";
    public static void main(String[] args) throws Exception {
        new File(ROOT, "nameplate").mkdirs();
        new File(ROOT, "font").mkdirs();
        if (args.length > 0 && !args[0].equals("-")) {
            var type = Font.createFont(Font.TRUETYPE_FONT, new File(args[0])).deriveFont(34f);
            var courier = new BufferedImage(9 * 22, 7 * 36, BufferedImage.TYPE_INT_ARGB);
            var ctx = new FontRenderContext(null, true, true);
            for (int i = 0; i < CHARS.length(); i++) {
                int x = i % 9 * 22, y = i / 9 * 36;
                var g = courier.createGraphics();
                g.setClip(x, y, 22, 36);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Shape glyph = type.createGlyphVector(ctx, CHARS.substring(i, i + 1)).getOutline(x + 1, y + 26);
                g.setColor(new Color(255, 242, 255));
                g.setStroke(new BasicStroke(.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(glyph);
                g.fill(glyph);
                g.dispose();
                for (int row = 0; row < 36; row++) courier.setRGB(x + 21, y + row, 0);
                courier.setRGB(x + 20, y, 0x01000000);
            }
            ImageIO.write(courier, "png", new File(ROOT, "font/nothings_okay.png"));

            var checker = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++)
                checker.setRGB(x, y, (x + y) % 2 == 0 ? 0x000000 : 0xdc00df);
            ImageIO.write(checker, "png", new File(ROOT, "nameplate/nothings_okay.png"));
        }

        if (args.length > 1) debris(new File(args[1]));
        if (args.length > 2) sandstorm(new File(args[2]));
    }

    private static String[] objects(File level) throws Exception {
        String xml = java.nio.file.Files.readString(level.toPath());
        int start = xml.indexOf("<k>k4</k><s>") + "<k>k4</k><s>".length();
        byte[] raw = java.util.Base64.getUrlDecoder().decode(xml.substring(start, xml.indexOf("</s>", start)));
        try (var in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(raw))) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split(";");
        }
    }

    private static java.util.Map<String, String> fields(String object) {
        String[] parts = object.split(",");
        var obj = new java.util.HashMap<String, String>();
        for (int i = 1; i < parts.length; i += 2) obj.put(parts[i - 1], parts[i]);
        return obj;
    }

    /** Groups 188 and 190 are coincident copies with opposite rotations.
     * Pack the three radial fuzz/shard depth tiers with preserved internal shard + fuzz detail:
     *   R = outer black fuzz/shard ring (col 6, zo=+1/+2, r~275..342)
     *   G = middle slate-periwinkle fuzz/shard ring (col 5/30, zo=-1, r~226..277)
     *   B = inner bright lavender-white fuzz/shard ring (col 5/30, zo=-2, r~167..205)
     *   A = tileable grain field for swirling vortex clouds */
    private static void debris(File level) throws Exception {
        var random = new Random(7349);
        BufferedImage[] sharp = new BufferedImage[3];
        BufferedImage[] soft = new BufferedImage[3];
        Graphics2D[] gSharp = new Graphics2D[3];
        Graphics2D[] gSoft = new Graphics2D[3];
        for (int i = 0; i < 3; i++) {
            sharp[i] = new BufferedImage(256, 256, BufferedImage.TYPE_BYTE_GRAY);
            soft[i] = new BufferedImage(256, 256, BufferedImage.TYPE_BYTE_GRAY);
            gSharp[i] = sharp[i].createGraphics();
            gSoft[i] = soft[i].createGraphics();
            gSharp[i].setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gSoft[i].setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }

        int pieces = 0;
        for (String object : objects(level)) {
            var obj = fields(object);
            if (!"192.188".equals(obj.get("57"))) continue;
            pieces++;
            int kind = Integer.parseInt(obj.get("1"));
            int zo = Integer.parseInt(obj.getOrDefault("25", "0"));
            String col = obj.getOrDefault("21", "");
            int tier = "6".equals(col) ? 0 : (zo >= -1 ? 1 : 2);

            double x = (Double.parseDouble(obj.get("2")) - 13365.) * .34;
            double y = (195. - Double.parseDouble(obj.get("3"))) * .34;
            double scale = Double.parseDouble(obj.get("128")) * .34;
            double rot = Math.toRadians(Double.parseDouble(obj.getOrDefault("6", "0")));

            var ls = (Graphics2D) gSharp[tier].create();
            ls.translate(128 + x, 128 + y);
            ls.rotate(rot);
            ls.scale(scale, scale);

            var lf = (Graphics2D) gSoft[tier].create();
            lf.translate(128 + x, 128 + y);
            lf.rotate(rot);
            lf.scale(scale, scale);

            if (kind == 1888) {
                // Soft cloudy halo ring (kept restrained so fuzz texture shines through).
                for (int r = 34; r > 0; r -= 3) {
                    lf.setColor(new Color(255, 255, 255, 6));
                    lf.fillOval(-r, -r, r * 2, r * 2);
                }
            } else if (kind == 693) {
                // Crisp angular slope shards with varied tone so overlapping pieces remain distinct.
                int v = 55 + random.nextInt(140);
                ls.setColor(new Color(v, v, v, 85));
                ls.fillPolygon(new int[]{-14, 14, 11}, new int[]{13, -14, 13}, 3);
            } else if (kind == 211) {
                int v = 45 + random.nextInt(125);
                ls.setColor(new Color(v, v, v, 75));
                ls.fillPolygon(new int[]{-11, 11, 12, -7}, new int[]{-11, -13, 10, 12}, 4);
            } else {
                // 1711-1714 GD fuzz clusters: organic feathered tufts + distinct scattered shards.
                for (int puff = 0; puff < 7; puff++) {
                    double px = random.nextGaussian() * 16;
                    double py = random.nextGaussian() * 16;
                    int pr = 8 + random.nextInt(10);
                    for (int r = pr; r > 1; r -= 2) {
                        lf.setColor(new Color(255, 255, 255, 9));
                        lf.fillOval((int) (px - r), (int) (py - r), r * 2, r * 2);
                    }
                }
                for (int k = 0; k < 18; k++) {
                    var shard = (Graphics2D) ls.create();
                    shard.translate(random.nextGaussian() * 17, random.nextGaussian() * 17);
                    shard.rotate(random.nextDouble() * Math.TAU);
                    double z = .18 + random.nextDouble() * .74;
                    shard.scale(z, z);
                    int shade = 95 + random.nextInt(160);
                    int alpha = 90 + random.nextInt(120);
                    shard.setColor(new Color(shade, shade, shade, alpha));
                    if ((k & 1) == 0) {
                        shard.fillPolygon(new int[]{-15, -6, 15, 4}, new int[]{7, -8, -1, 9}, 4);
                    } else {
                        shard.fillPolygon(new int[]{-13, 2, 14}, new int[]{8, -11, 7}, 3);
                    }
                    shard.dispose();
                }
            }
            ls.dispose();
            lf.dispose();
        }
        for (int i = 0; i < 3; i++) {
            gSharp[i].dispose();
            gSoft[i].dispose();
        }
        if (pieces != 384) throw new IllegalArgumentException("Expected the supplied Defeated Circles group 188");

        // Combine crisp shard detail with a subtle soft fuzz halo, avoiding flat saturation.
        int[][] packed = new int[3][256 * 256];
        for (int t = 0; t < 3; t++) {
            for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
                int sh = sharp[t].getRGB(x, y) & 255;
                int sf = soft[t].getRGB(x, y) & 255;
                // Preserve sharp ragged texture peaks alongside soft cloudy fuzz base.
                int val = Math.min(255, (int) (sh * 0.78 + sf * 0.48));
                packed[t][y * 256 + x] = val;
            }
        }

        // Pack into non-premultiplied RGBA: R=outer black, G=mid fuzz, B=inner fuzz, A=random grain.
        var out = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            int idx = y * 256 + x;
            int r = packed[0][idx];
            int g = packed[1][idx];
            int b = packed[2][idx];
            int a = random.nextInt(256);
            out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
        }
        ImageIO.write(out, "png", new File(ROOT, "nameplate/debris.png"));
    }

    /** Heliopolis 29% foreground sandy wind (Groups 51, 52, 53: 284x id=130 soft wispy clouds).
     * Each group tiles cleanly over 600 world units and races directly right-to-left with distinct speed and hue:
     *   R = Group 51 (68 puffs, scale 1.70-1.84, H=0deg,   -944.5 u/s)
     *   G = Group 52 (104 puffs, scale 1.27,     H=+41deg, -805.5 u/s)
     *   B = Group 53 (112 puffs, scale 1.07,     H=-34deg, -638.8 u/s)
     *   A = Tileable horizontally-streaked sand-wind turbulence field. */
    private static void sandstorm(File level) throws Exception {
        double[][] density = new double[3][512 * 128];
        int puffs = 0;
        for (String object : objects(level)) {
            var obj = fields(object);
            int layer = switch (obj.getOrDefault("57", "")) {
                case "51" -> 0;
                case "52" -> 1;
                case "53" -> 2;
                default -> -1;
            };
            if (layer < 0) continue;
            puffs++;
            double cx = Double.parseDouble(obj.get("2")) - 9400.0;
            double cy = Double.parseDouble(obj.get("3")) - 5100.0; // -50..435 in play space
            double scale = Double.parseDouble(obj.getOrDefault("128", "1.2"));
            // id=130 (d_cloud_01): wide soft horizontally-feathered multi-lobe cloud puff.
            double baseRx = 42.0 * scale;
            double baseRy = 18.0 * scale;
            double[][] lobes = {
                    {0.0, 0.0, 1.00, 0.95, 1.00},
                    {-0.52, -0.10, 0.78, 0.72, 0.72},
                    {0.54, -0.08, 0.80, 0.70, 0.70},
                    {-1.02, -0.18, 0.65, 0.45, 0.42},
                    {1.05, -0.16, 0.65, 0.45, 0.42}
            };
            double step = 600.0 / 512.0;
            for (double[] lobe : lobes) {
                double lx = cx + lobe[0] * baseRx;
                double ly = cy + lobe[1] * baseRy;
                double rx = baseRx * lobe[2];
                double ry = baseRy * lobe[3];
                double w = lobe[4];
                double radY = ry * 1.9;
                double radX = rx * 1.9;
                for (int y = 0; y < 128; y++) {
                    double wy = 420.0 - (y + 0.5) * 470.0 / 128.0;
                    double dy = wy - ly;
                    if (Math.abs(dy) > radY) continue;
                    int x0 = (int) Math.floor((lx - radX) / step);
                    int x1 = (int) Math.ceil((lx + radX) / step);
                    for (int x = x0; x <= x1; x++) {
                        double dx = (x + 0.5) * step - lx;
                        double d = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry);
                        if (d < 3.6) density[layer][512 * y + (x & 511)] += w * Math.exp(-1.55 * d);
                    }
                }
            }
        }
        if (puffs != 284) throw new IllegalArgumentException("Expected the 284 Heliopolis wind puffs (Groups 51-53), got " + puffs);

        // Build horizontally-streaked tileable sand-wind wisps in alpha channel.
        var rng = new Random(515253);
        double[] baseNoise = new double[512 * 128];
        for (int i = 0; i < baseNoise.length; i++) baseNoise[i] = rng.nextDouble();
        double[] wisps = new double[512 * 128];
        for (int y = 0; y < 128; y++) for (int x = 0; x < 512; x++) {
            double sum = 0, wsum = 0;
            for (int dy = -2; dy <= 2; dy++) {
                double wy = Math.exp(-(dy * dy) / 2.2);
                int yy = (y + dy) & 127;
                for (int dx = -18; dx <= 18; dx++) {
                    double wx = Math.exp(-(dx * dx) / 96.0);
                    double w = wx * wy;
                    sum += w * baseNoise[yy * 512 + ((x + dx) & 511)];
                    wsum += w;
                }
            }
            wisps[y * 512 + x] = sum / wsum;
        }
        double minW = Double.MAX_VALUE, maxW = -Double.MAX_VALUE;
        for (double v : wisps) { minW = Math.min(minW, v); maxW = Math.max(maxW, v); }

        double[] peaks = new double[3];
        for (int k = 0; k < 3; k++) {
            double[] copy = density[k].clone();
            java.util.Arrays.sort(copy);
            peaks[k] = Math.max(0.5, copy[(int) (copy.length * 0.99)]);
        }

        var out = new BufferedImage(512, 128, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 512 * 128; i++) {
            int r = (int) Math.round(255 * Math.min(1.0, Math.pow(density[0][i] / peaks[0], 0.85)));
            int g = (int) Math.round(255 * Math.min(1.0, Math.pow(density[1][i] / peaks[1], 0.85)));
            int b = (int) Math.round(255 * Math.min(1.0, Math.pow(density[2][i] / peaks[2], 0.85)));
            int a = (int) Math.round(255 * Math.clamp((wisps[i] - minW) / Math.max(1e-6, maxW - minW), 0.0, 1.0));
            out.setRGB(i % 512, i / 512, (a << 24) | (r << 16) | (g << 8) | b);
        }
        ImageIO.write(out, "png", new File(ROOT, "nameplate/heliopolis_wind.png"));
    }
}
