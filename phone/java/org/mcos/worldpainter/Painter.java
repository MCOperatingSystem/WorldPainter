// SPDX-License-Identifier: GPL-3.0-only
package org.mcos.worldpainter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.pepsoft.minecraft.Constants;
import org.pepsoft.util.ProgressReceiver;
import org.pepsoft.util.SubProgressReceiver;
import org.pepsoft.util.undo.UndoManager;
import org.pepsoft.worldpainter.*;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.biomeschemes.CustomBiomeManager;
import org.pepsoft.worldpainter.exporting.WorldExporter;
import org.pepsoft.worldpainter.heightMaps.*;
import org.pepsoft.worldpainter.importing.HeightMapImporter;
import org.pepsoft.worldpainter.layers.*;
import org.pepsoft.worldpainter.history.HistoryEntry;
import org.pepsoft.worldpainter.layers.exporters.ExporterSettings;
import org.pepsoft.worldpainter.layers.exporters.ResourcesExporter.ResourcesExporterSettings;
import org.pepsoft.worldpainter.plugins.PlatformManager;
import org.pepsoft.worldpainter.themes.SimpleTheme;
import org.pepsoft.worldpainter.themes.impl.fancy.FancyTheme;
import org.pepsoft.worldpainter.AbstractTool;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;

import static org.pepsoft.worldpainter.Constants.*;
import static org.pepsoft.worldpainter.Dimension.Anchor.NORMAL_DETAIL;
import static org.pepsoft.worldpainter.exporting.WorldExportSettings.EXPORT_EVERYTHING;

/**
 * WorldPainter without its windows, for the phone app. One order per line on standard input, as JSON
 * ({"do": "stroke", ...}); the answer is a line of JSON ({"ok": ...}, {"problem": words for the person} or
 * {"wrong": what went wrong}) or "#LENGTH" and that many bytes. A long order tells {"progress": 0.5} meanwhile,
 * and stops when the line "stop" comes.
 */
public final class Painter extends AbstractTool {
    /** Something the person can do something about. */
    static final class Problem extends Exception {
        Problem(String text) { super(text); }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int WATER = 62;
    private static volatile boolean stop;
    private static PrintStream out;

    private World2 world;
    private Dimension map;
    private UndoManager undo;
    private int undos, redos;
    private final Set<Point> touched = new LinkedHashSet<>();
    private Point last;
    private static volatile long busy;
    private float flat;
    private final CustomBiomeManager biomes = new CustomBiomeManager();

    public static void main(String[] args) throws Exception {
        out = new PrintStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 1 << 16), false, "UTF-8");
        System.setOut(System.err);
        LinkedBlockingQueue<String> orders = new LinkedBlockingQueue<>();
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null; ) if (line.equals("stop")) stop = true; else orders.add(line);
            } catch (IOException e) {
                // (the app is gone)
            }
            Runtime.getRuntime().halt(0);
        });
        reader.setDaemon(true);
        reader.start();
        initialisePlatform();
        Painter painter = new Painter();
        say(Collections.singletonMap("ok", "ready"));
        Thread watch = new Thread(() -> {
            // an order that takes very long: where it is goes to the log (java.log in the app's files), once
            for (long told = 0; ; ) {
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
                long since = busy;
                if (since == 0 || since == told || System.nanoTime() - since < 25_000_000_000L) continue;
                told = since;
                Thread.getAllStackTraces().forEach((thread, trace) -> {
                    System.err.println(thread);
                    for (StackTraceElement at : trace) System.err.println("    at " + at);
                });
            }
        });
        watch.setDaemon(true);
        watch.start();
        while (true) {
            busy = 0;
            JsonNode order = JSON.readTree(orders.take());
            stop = false;
            busy = System.nanoTime();
            try {
                Object answer = Painter.class.getDeclaredMethod(order.get("do").asText(), JsonNode.class).invoke(painter, order);
                if (answer instanceof byte[]) {
                    out.print("#" + ((byte[]) answer).length + "\n");
                    out.write((byte[]) answer);
                    out.flush();
                } else say(Collections.singletonMap("ok", answer));
            } catch (InvocationTargetException e) {
                Throwable t = e.getCause();
                if (t instanceof Problem) say(Collections.singletonMap("problem", t.getMessage()));
                else if (t instanceof ProgressReceiver.OperationCancelled) say(Collections.singletonMap("ok", null));
                else {
                    t.printStackTrace();
                    say(Collections.singletonMap(t instanceof OutOfMemoryError ? "problem" : "wrong",
                            t instanceof OutOfMemoryError ? "This map is too big for this phone's memory." : t.toString()));
                }
            }
        }
    }

    private static synchronized void say(Object what) throws IOException {
        out.write(JSON.writeValueAsBytes(what));
        out.write('\n');
        out.flush();
    }

    // ---- maps ---------------------------------------------------------------------------------

    /** A new map: name, look (island, hills, mountains or flat), ground (a theme below), size (tiles of 128 blocks), round, seed. */
    Object make(JsonNode o) throws Problem {
        long seed = o.path("seed").asLong();
        int size = Math.max(2, Math.min(40, o.path("size").asInt(8)));
        String look = o.path("look").asText("island"), ground = o.path("ground").asText("green");
        Platform platform = DefaultPlugin.JAVA_ANVIL_26_1;
        int min = platform.minZ, max = platform.standardMaxHeight;
        Terrain top = ground.equals("desert") ? Terrain.DESERT : ground.equals("mesa") ? Terrain.MESA : ground.equals("mushroom") ? Terrain.MYCELIUM
                : ground.equals("rock") ? Terrain.STONE_MIX : Terrain.GRASS;
        Random random = new Random(seed);
        HeightMapTileFactory factory;
        if (look.equals("island")) factory = island(seed, top, min, max, size * TILE_SIZE / 2, random);
        else {
            HeightMap heights = look.equals("flat") ? new ConstantHeightMap(WATER + 2)
                    : look.equals("hills") ? new SumHeightMap(new ConstantHeightMap(WATER - 12), new NoiseHeightMap(50, 1.5, 3, random.nextLong()))
                    : new SumHeightMap(new SumHeightMap(new ConstantHeightMap(WATER - 2), new NoiseHeightMap(20, 1, 1, random.nextLong())),
                        new ProductHeightMap(new NoiseHeightMap(1f, 3, 1, random.nextLong()), new NoiseHeightMap(240, 5, 5, random.nextLong())));
            factory = new HeightMapTileFactory(seed, heights, min, max, false, SimpleTheme.createDefault(top, min, max, WATER, ! look.equals("flat"), true));
        }
        world = new World2(platform, seed, factory);
        world.addHistoryEntry(HistoryEntry.WORLD_CREATED);
        if (look.equals("island")) {
            // (what FancyTheme puts on slopes)
            world.setMixedMaterial(0, mix("Dirt/Gravel", org.pepsoft.minecraft.Material.DIRT));
            world.setMixedMaterial(1, mix("Stone/Gravel", org.pepsoft.minecraft.Material.STONE));
            for (int i = 0; i < 2; i++) Terrain.setCustomMaterial(i, world.getMixedMaterial(i));
        }
        map = world.getDimension(NORMAL_DETAIL);
        map.setEventsInhibited(true);
        try {
            boolean round = o.path("round").asBoolean() && ! look.equals("island");
            int start = -size / 2, radius = size * TILE_SIZE / 2;
            for (int x = start; x < start + size; x++) {
                for (int y = start; y < start + size; y++) {
                    Tile tile = map.getTileFactory().createTile(x, y);
                    if (ground.equals("snow") || round) {
                        for (int xx = 0; xx < TILE_SIZE; xx++) for (int yy = 0; yy < TILE_SIZE; yy++) {
                            if (ground.equals("snow")) tile.setBitLayerValue(Frost.INSTANCE, xx, yy, true);
                            if (round && Math.hypot((x - start) * TILE_SIZE + xx + .5 - radius, (y - start) * TILE_SIZE + yy + .5 - radius) > radius)
                                tile.setBitLayerValue(org.pepsoft.worldpainter.layers.Void.INSTANCE, xx, yy, true);
                        }
                    }
                    map.addTile(tile);
                }
                progress((x - start + 1f) / size);
            }
            defaults();
            map.setBorder(look.equals("island") ? Dimension.Border.ENDLESS_WATER : round ? Dimension.Border.ENDLESS_VOID : null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            map.setEventsInhibited(false);
        }
        world.setName(o.path("name").asText("My world"));
        return opened();
    }

    private static MixedMaterial mix(String name, org.pepsoft.minecraft.Material most) {
        return new MixedMaterial(name, new MixedMaterial.Row[] {new MixedMaterial.Row(most, 750, 1.0f), new MixedMaterial.Row(org.pepsoft.minecraft.Material.GRAVEL, 250, 1.0f)},
                1, null, 1.0f);
    }

    /** WorldPainter's own example island (TileFactoryFactory), for every size. */
    private static HeightMapTileFactory island(long seed, Terrain top, int min, int max, int radius, Random random) {
        float part = radius / 768f;
        int coast = Math.max(20, Math.round(50 * part)), land = Math.round(radius * .82f) - coast;
        // (bays and headlands instead of a circle)
        HeightMap shape = new DisplacementHeightMap("Coast", new NinePatchHeightMap("Continent", 0, land, coast, 24),
                new NoiseHeightMap((float) (Math.PI * 4), 2.2 * part, 2, random.nextLong()), new NoiseHeightMap(land * .28f, 1.6 * part, 2, random.nextLong()));
        HeightMap ground = new SumHeightMap(new SumHeightMap(new ConstantHeightMap("Ocean Floor", WATER - 22), shape),
                new ProductHeightMap("Hills", new NoiseHeightMap(1f, 10 * part, 1, random.nextLong()), new NoiseHeightMap(20f, 1, 2, random.nextLong())));
        HeightMap height = new ProductHeightMap(new ProductHeightMap(new NoiseHeightMap(1f, Math.max(2, 10 * part), 1, random.nextLong()), new NinePatchHeightMap(0, land, Math.round(200 * part), 1f)),
                new NoiseHeightMap(Math.min(256f, 110 + 146 * part), Math.max(2, 5 * part), 5, random.nextLong()));
        HeightMap all = new MaximisingHeightMap(ground, new DisplacementHeightMap("Mountains", height,
                new NoiseHeightMap((float) (Math.PI * 2), 2.5, 1, random.nextLong()), new NoiseHeightMap(25f, 2.5, 1, random.nextLong())));
        return new HeightMapTileFactory(seed, all, min, max, false, new FancyTheme(min, max, WATER, all, top));
    }

    /** The desktop app's settings for a new map. */
    private void defaults() {
        Configuration config = Configuration.getInstance();
        Dimension from = config.getDefaultTerrainAndLayerSettings();
        for (Map.Entry<Layer, ExporterSettings> e : from.getAllLayerSettings().entrySet()) map.setLayerSettings(e.getKey(), e.getValue().clone());
        ((ResourcesExporterSettings) map.getLayerSettings(Resources.INSTANCE)).setMinimumLevel(config.getDefaultResourcesMinimumLevel());
        map.setSubsurfaceMaterial(from.getSubsurfaceMaterial());
        map.setTopLayerMinDepth(from.getTopLayerMinDepth());
        map.setTopLayerVariation(from.getTopLayerVariation());
        map.setCoverSteepTerrain(from.isCoverSteepTerrain());
        map.setGenerator(config.getDefaultGenerator());
        map.setExportSettings(config.getDefaultExportSettings());
        world.setMapFeatures(true);
        world.setGameType(GameType.CREATIVE);
        world.setAllowCheats(true);
    }

    /** A map from a picture where bright is high: file, name, low and high (heights), size (blocks along the longest side). */
    Object picture(JsonNode o) throws Exception {
        BufferedImage image = ImageIO.read(new File(o.get("file").asText()));
        if (image == null) throw new Problem("WorldPainter can't read that picture. Try a PNG or JPEG.");
        int most = Math.max(image.getWidth(), image.getHeight());
        int want = Math.max(128, Math.min(5120, o.path("size").asInt(most)));
        int w = Math.max(1, Math.round((float) image.getWidth() * want / most)), h = Math.max(1, Math.round((float) image.getHeight() * want / most));
        // (heights as whole numbers from 0 to 65535, smoothly between the picture's own dots)
        BufferedImage grey = new BufferedImage(w, h, BufferedImage.TYPE_USHORT_GRAY);
        int iw = image.getWidth(), ih = image.getHeight();
        boolean deep = image.getRaster().getSampleModel().getSampleSize(0) == 16;
        float[] in = new float[iw * ih];
        int[] line = new int[iw * image.getRaster().getNumBands()];
        for (int y = 0; y < ih; y++) {
            if (deep) image.getRaster().getPixels(0, y, iw, 1, line);
            int bands = image.getRaster().getNumBands();
            for (int x = 0; x < iw; x++) {
                if (deep) in[y * iw + x] = line[x * bands];
                else {
                    int c = image.getRGB(x, y);
                    in[y * iw + x] = ((c >> 16 & 255) * .299f + (c >> 8 & 255) * .587f + (c & 255) * .114f) * 257;
                }
            }
        }
        for (int y = 0; y < h; y++) {
            float sy = Math.max(0, Math.min(ih - 1.001f, (y + .5f) * ih / h - .5f));
            int y0 = (int) sy, y1 = Math.min(ih - 1, y0 + 1);
            for (int x = 0; x < w; x++) {
                float sx = Math.max(0, Math.min(iw - 1.001f, (x + .5f) * iw / w - .5f));
                int x0 = (int) sx, x1 = Math.min(iw - 1, x0 + 1);
                float a = in[y0 * iw + x0] * (1 - sx + x0) + in[y0 * iw + x1] * (sx - x0), b = in[y1 * iw + x0] * (1 - sx + x0) + in[y1 * iw + x1] * (sx - x0);
                grey.getRaster().setSample(x, y, 0, Math.round(a * (1 - sy + y0) + b * (sy - y0)));
            }
        }
        Platform platform = DefaultPlugin.JAVA_ANVIL_26_1;
        int low = Math.max(-60, Math.min(300, o.path("low").asInt(40))), high = Math.max(low + 1, Math.min(318, o.path("high").asInt(140)));
        HeightMapImporter importer = new HeightMapImporter();
        String name = o.path("name").asText("My world");
        importer.setHeightMap(new TransformingHeightMap(name, BitmapHeightMap.build().withName(name).withImage(grey).withFile(new File(o.get("file").asText())).now(), 1f, 1f, -w / 2, -h / 2, 0f));
        importer.setImageFile(new File(o.get("file").asText()));
        importer.setImageLowLevel(0);
        importer.setImageHighLevel(65535);
        importer.setWorldLowLevel(low);
        importer.setWorldHighLevel(high);
        importer.setWorldWaterLevel(WATER);
        importer.setMinHeight(platform.minZ);
        importer.setMaxHeight(platform.standardMaxHeight);
        importer.setTileFactory(TileFactoryFactory.createNoiseTileFactory(o.path("seed").asLong(), Terrain.GRASS, platform.minZ, platform.standardMaxHeight, 58, WATER, false, true, 20, 1.0));
        importer.setName(name);
        importer.setPlatform(platform);
        world = importer.importToNewWorld(NORMAL_DETAIL, new Progress());
        map = world.getDimension(NORMAL_DETAIL);
        defaults();
        world.setName(name);
        return opened();
    }

    /** Opens a .world file. */
    Object open(JsonNode o) throws Exception {
        WorldIO io = new WorldIO();
        try (InputStream in = new BufferedInputStream(new FileInputStream(o.get("file").asText()))) {
            io.load(in);
        } catch (UnloadableWorldException | IOException e) {
            e.printStackTrace();
            throw new Problem("That file isn't a WorldPainter map, or it's damaged.");
        }
        World2 w = io.getWorld();
        Dimension d = w.getDimension(NORMAL_DETAIL);
        if (d == null) throw new Problem("That map has no overworld, so it can't be opened on a phone.");
        world = w;
        map = d;
        for (int i = 0; i < Terrain.CUSTOM_TERRAIN_COUNT; i++) Terrain.setCustomMaterial(i, world.getMixedMaterial(i));
        return opened();
    }

    /** Writes the map to a .world file, which the desktop app opens too. */
    Object save(JsonNode o) throws Exception {
        File to = new File(o.get("file").asText()), part = new File(to.getPath() + ".part");
        if (o.has("name")) world.setName(o.get("name").asText());
        new WorldIO(world).save(new BufferedOutputStream(new FileOutputStream(part)));
        if (! part.renameTo(to)) throw new IOException("rename");
        return true;
    }

    private Object opened() {
        undo = new UndoManager(12);
        undo.setStopAtClasses(PropertyChangeListenerStub.class);
        map.registerUndoManager(undo);
        undo.clear();
        undos = redos = 0;
        last = null;
        return info(null);
    }

    /** (listeners aren't part of what's undone) */
    private interface PropertyChangeListenerStub { }

    Object info(JsonNode o) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", world.getName());
        m.put("x", map.getLowestX());
        m.put("y", map.getLowestY());
        m.put("w", map.getWidth());
        m.put("h", map.getHeight());
        m.put("tiles", map.getTileCount());
        m.put("spawn", new int[] {world.getSpawnPoint().x, world.getSpawnPoint().y});
        m.put("around", map.getBorder() == null ? "land" : map.getBorder().name().contains("WATER") ? "sea" : "nothing");
        m.put("undo", undos);
        m.put("redo", redos);
        m.put("version", world.getPlatform().displayName);
        return m;
    }

    /** What's at one block. */
    Object at(JsonNode o) {
        int x = o.get("x").asInt(), y = o.get("y").asInt();
        if (! map.isTilePresent(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS)) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("height", map.getIntHeightAt(x, y));
        m.put("ground", map.getTerrainAt(x, y).getName());
        m.put("water", Math.max(0, map.getWaterLevelAt(x, y) - map.getIntHeightAt(x, y)));
        return m;
    }

    Object spawn(JsonNode o) {
        world.setSpawnPoint(new Point(o.get("x").asInt(), o.get("y").asInt()));
        return info(null);
    }

    Object around(JsonNode o) {
        String what = o.get("what").asText();
        map.setBorder(what.equals("sea") ? Dimension.Border.ENDLESS_WATER : what.equals("nothing") ? Dimension.Border.ENDLESS_VOID : null);
        map.setBorderLevel(WATER);
        return info(null);
    }

    // ---- looking ------------------------------------------------------------------------------

    /** A square of the map as PNG, 128 dots wide: x, y (in squares) and out (0: a dot is a block, 1: two blocks...). */
    byte[] look(JsonNode o) throws IOException {
        int out = o.get("out").asInt(), n = 1 << out, x = o.get("x").asInt() * n, y = o.get("y").asInt() * n, size = TILE_SIZE / n;
        TileRenderer renderer = new TileRenderer(map, ColourScheme.DEFAULT, biomes, -out, true, null);
        renderer.setContourLines(o.path("lines").asBoolean() && out < 2);
        renderer.addHiddenLayers(Collections.singleton(Biome.INSTANCE));
        BufferedImage image = new BufferedImage(TILE_SIZE, TILE_SIZE, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            Tile tile = map.getTile(x + i, y + j);
            if (tile != null) renderer.renderTile(tile, image, i * size, j * size);
        }
        ByteArrayOutputStream to = new ByteArrayOutputStream();
        ImageIO.write(image, "png", to);
        return to.toByteArray();
    }

    /** The whole map as a picture of at most "size" dots. */
    byte[] whole(JsonNode o) throws IOException {
        int most = o.path("size").asInt(512), out = 0;
        while (out < 7 && Math.max(map.getWidth(), map.getHeight()) * (TILE_SIZE >> out) > most) out++;
        int size = TILE_SIZE >> out;
        TileRenderer renderer = new TileRenderer(map, ColourScheme.DEFAULT, biomes, -out, true, null);
        renderer.setContourLines(false);
        renderer.addHiddenLayers(Collections.singleton(Biome.INSTANCE));
        BufferedImage image = new BufferedImage(map.getWidth() * size, map.getHeight() * size, BufferedImage.TYPE_INT_ARGB);
        for (Tile tile : map.getTiles()) renderer.renderTile(tile, image, (tile.getX() - map.getLowestX()) * size, (tile.getY() - map.getLowestY()) * size);
        ByteArrayOutputStream to = new ByteArrayOutputStream();
        ImageIO.write(image, "png", to);
        return to.toByteArray();
    }

    /** The colour of each kind of ground, for the buttons. */
    Object grounds(JsonNode o) {
        List<Object> all = new ArrayList<>();
        for (Terrain t : Terrain.PICK_LIST) {
            // (the colour most of it has)
            long r = 0, g = 0, b = 0;
            for (int i = 0; i < 64; i++) {
                int c = t.getColour(1, i * 7, i * 13, 80, 80, DefaultPlugin.JAVA_ANVIL_26_1, ColourScheme.DEFAULT);
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
            }
            all.add(new Object[] {t.name(), t.getName(), String.format("#%02x%02x%02x", r / 64, g / 64, b / 64)});
        }
        return all;
    }

    // ---- painting -----------------------------------------------------------------------------

    /**
     * A part of a finger's way over the map: tool, points [x, y, x, y...], size (radius in blocks), power (0 to 1), first (the finger just
     * came down), what (a ground or layer), off (take it away). Returns the tiles that changed.
     */
    Object stroke(JsonNode o) throws Problem {
        String tool = o.get("tool").asText();
        int r = Math.max(1, Math.min(400, o.path("size").asInt(16)));
        float power = (float) Math.max(.02, Math.min(1, o.path("power").asDouble(.5)));
        JsonNode points = o.get("points");
        if (o.path("first").asBoolean()) {
            map.armSavePoint();
            undos = Math.min(11, undos + 1);
            redos = 0;
            last = null;
            flat = map.getHeightAt(points.get(0).asInt(), points.get(1).asInt());
        }
        touched.clear();
        Terrain ground = tool.equals("ground") ? Terrain.valueOf(o.get("what").asText()) : null;
        Layer layer = tool.equals("layer") ? layer(o.get("what").asText()) : null;
        boolean off = o.path("off").asBoolean();
        map.setEventsInhibited(true);
        try {
            for (int i = 0; i + 1 < points.size(); i += 2) {
                Point p = new Point(points.get(i).asInt(), points.get(i + 1).asInt());
                Point from = last == null ? p : last;
                double far = from.distance(p);
                int steps = Math.max(1, (int) Math.ceil(far / Math.max(1, r / 3.0)));
                for (int s = 1; s <= steps; s++)
                    dab(tool, from.x + (int) Math.round((p.x - from.x) * (double) s / steps), from.y + (int) Math.round((p.y - from.y) * (double) s / steps), r, power, ground, layer, off);
                last = p;
            }
        } finally {
            map.setEventsInhibited(false);
        }
        return changed();
    }

    private Object changed() {
        List<int[]> tiles = new ArrayList<>();
        for (Point p : touched) tiles.add(new int[] {p.x, p.y});
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tiles", tiles);
        m.put("undo", undos);
        m.put("redo", redos);
        return m;
    }

    private static Layer layer(String name) {
        switch (name) {
            case "forest": return DeciduousForest.INSTANCE;
            case "pine": return PineForest.INSTANCE;
            case "jungle": return Jungle.INSTANCE;
            case "swamp": return SwampLand.INSTANCE;
            case "snow": return Frost.INSTANCE;
            case "river": return River.INSTANCE;
            case "caves": return Caves.INSTANCE;
            case "caverns": return Caverns.INSTANCE;
            case "chasms": return Chasms.INSTANCE;
            case "ores": return Resources.INSTANCE;
            case "void": return org.pepsoft.worldpainter.layers.Void.INSTANCE;
            default: throw new IllegalArgumentException(name);
        }
    }

    private void dab(String tool, int cx, int cy, int r, float power, Terrain ground, Layer layer, boolean off) {
        int min = map.getMinHeight(), max = map.getMaxHeight() - 1, w = r * 2 + 1;
        // (a pixel more, for the shadows of the squares next to it)
        for (int x = cx - r - 1 >> TILE_SIZE_BITS; x <= cx + r + 1 >> TILE_SIZE_BITS; x++) for (int y = cy - r - 1 >> TILE_SIZE_BITS; y <= cy + r + 1 >> TILE_SIZE_BITS; y++)
            if (map.isTilePresent(x, y)) touched.add(new Point(x, y));
        float[] smooth = tool.equals("smooth") ? averages(cx, cy, r) : null;
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
            double d = Math.sqrt(dx * dx + dy * dy) / (r + .5);
            int x = cx + dx, y = cy + dy;
            if (d > 1 || ! map.isTilePresent(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS)) continue;
            float soft = (float) (Math.cos(d * Math.PI) / 2 + .5);
            switch (tool) {
                case "raise": case "lower": case "smooth": case "flat": {
                    float now = map.getHeightAt(x, y), to;
                    if (tool.equals("raise")) to = now + soft * power * Math.max(1.5f, Math.min(6, r / 12f));
                    else if (tool.equals("lower")) to = now - soft * power * Math.max(1.5f, Math.min(6, r / 12f));
                    else if (tool.equals("smooth")) to = now + (smooth[(dy + r) * w + dx + r] - now) * soft * (.3f + power * .7f);
                    else to = now + (flat - now) * Math.min(1, soft * 2) * (.15f + power * .5f);
                    height(x, y, Math.max(min, Math.min(max, to)));
                    break;
                }
                case "ground":
                    // (thin at the edge when it's painted lightly)
                    if (power >= .99f || d < .3 || chance(x, y) < soft * power * 2) map.setTerrainAt(x, y, ground);
                    break;
                case "water":
                    if (off) map.setWaterLevelAt(x, y, min);
                    else if (map.getWaterLevelAt(x, y) < Math.round(flat)) map.setWaterLevelAt(x, y, Math.round(flat));
                    break;
                case "layer": {
                    Layer.DataSize size = layer.getDataSize();
                    if (size == Layer.DataSize.NIBBLE) {
                        int now = map.getLayerValueAt(layer, x, y);
                        int to = off ? Math.min(now, Math.round(15 * (1 - soft) * (1 - power))) : Math.max(now, Math.round(15 * power * Math.min(1, soft * 1.6f)));
                        if (to != now) map.setLayerValueAt(layer, x, y, to);
                    } else map.setBitLayerValueAt(layer, x, y, ! off);
                    break;
                }
                default: throw new IllegalArgumentException(tool);
            }
        }
    }

    private static float chance(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xffff) / 65536f;
    }

    /** Around each block of the brush, the average height of its surroundings. */
    private float[] averages(int cx, int cy, int r) {
        int k = Math.max(1, Math.min(8, r / 6)), w = r * 2 + 1, W = w + k * 2;
        double[] sums = new double[(W + 1) * (W + 1)];
        for (int j = 0; j < W; j++) {
            double row = 0;
            for (int i = 0; i < W; i++) {
                int x = cx - r - k + i, y = cy - r - k + j;
                float h = map.getHeightAt(x, y);
                // (beyond the edge of the map: as if it goes on like the brush's middle)
                row += h < map.getMinHeight() ? flat : h;
                sums[(j + 1) * (W + 1) + i + 1] = sums[j * (W + 1) + i + 1] + row;
            }
        }
        float[] all = new float[w * w];
        int n = k * 2 + 1;
        for (int j = 0; j < w; j++) for (int i = 0; i < w; i++)
            all[j * w + i] = (float) ((sums[(j + n) * (W + 1) + i + n] - sums[j * (W + 1) + i + n] - sums[(j + n) * (W + 1) + i] + sums[j * (W + 1) + i]) / (n * n));
        return all;
    }

    private Tile before, after;

    /** Changes a height, and the ground with it (sand at the sea, rock on mountains) where nobody painted it. */
    private void height(int x, int y, float to) {
        Tile tile = map.getTileForEditing(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS);
        int xx = x & TILE_SIZE_MASK, yy = y & TILE_SIZE_MASK;
        float now = tile.getHeight(xx, yy);
        if (Math.abs(to - now) < 1 / 256f) return;
        TileFactory factory = map.getTileFactory();
        if (Math.round(to) != Math.round(now) && factory instanceof HeightMapTileFactory) {
            if (before == null || before.getX() != tile.getX() || before.getY() != tile.getY() || before.getMinHeight() != tile.getMinHeight() || before.getMaxHeight() != tile.getMaxHeight()) {
                before = new Tile(tile.getX(), tile.getY(), tile.getMinHeight(), tile.getMaxHeight());
                after = new Tile(tile.getX(), tile.getY(), tile.getMinHeight(), tile.getMaxHeight());
            }
            before.setHeight(xx, yy, now);
            before.setWaterLevel(xx, yy, tile.getWaterLevel(xx, yy));
            factory.applyTheme(before, xx, yy);
            if (before.getTerrain(xx, yy) == tile.getTerrain(xx, yy)) {
                after.setHeight(xx, yy, to);
                after.setWaterLevel(xx, yy, tile.getWaterLevel(xx, yy));
                factory.applyTheme(after, xx, yy);
                if (after.getTerrain(xx, yy) != tile.getTerrain(xx, yy)) tile.setTerrain(xx, yy, after.getTerrain(xx, yy));
                boolean was = before.getBitLayerValue(Frost.INSTANCE, xx, yy), will = after.getBitLayerValue(Frost.INSTANCE, xx, yy);
                if (was != will && tile.getBitLayerValue(Frost.INSTANCE, xx, yy) == was) tile.setBitLayerValue(Frost.INSTANCE, xx, yy, will);
            }
        }
        tile.setHeight(xx, yy, to);
    }

    /** Fills the hollow at x, y with water up to a level, or empties the water there (level missing). */
    Object pour(JsonNode o) throws Problem {
        int x = o.get("x").asInt(), y = o.get("y").asInt();
        boolean dry = ! o.has("level");
        if (! map.isTilePresent(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS)) throw new Problem("Tap on the map.");
        int min = map.getMinHeight(), level = dry ? min : o.get("level").asInt();
        if (! dry && map.getIntHeightAt(x, y) >= level) throw new Problem("The ground here is at " + map.getIntHeightAt(x, y) + ". Choose a higher water level, or lower the ground first.");
        if (dry && map.getWaterLevelAt(x, y) <= map.getIntHeightAt(x, y)) throw new Problem("There's no water here.");
        if (! dry && map.getWaterLevelAt(x, y) >= level) throw new Problem("The water here is already that high.");
        map.armSavePoint();
        undos = Math.min(11, undos + 1);
        redos = 0;
        touched.clear();
        map.setEventsInhibited(true);
        try {
            ArrayDeque<int[]> next = new ArrayDeque<>();
            next.add(new int[] {x, y});
            while (! next.isEmpty()) {
                int[] p = next.poll();
                if (! map.isTilePresent(p[0] >> TILE_SIZE_BITS, p[1] >> TILE_SIZE_BITS)) continue;
                int h = map.getIntHeightAt(p[0], p[1]), w = map.getWaterLevelAt(p[0], p[1]);
                if (dry ? w <= h : h >= level || w >= level) continue;
                map.setWaterLevelAt(p[0], p[1], level);
                for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) if (map.isTilePresent(p[0] + i >> TILE_SIZE_BITS, p[1] + j >> TILE_SIZE_BITS))
                    touched.add(new Point(p[0] + i >> TILE_SIZE_BITS, p[1] + j >> TILE_SIZE_BITS));
                next.add(new int[] {p[0] + 1, p[1]});
                next.add(new int[] {p[0] - 1, p[1]});
                next.add(new int[] {p[0], p[1] + 1});
                next.add(new int[] {p[0], p[1] - 1});
            }
        } finally {
            map.setEventsInhibited(false);
        }
        return changed();
    }

    Object undo(JsonNode o) { return back(false); }
    Object redo(JsonNode o) { return back(true); }

    private Object back(boolean forward) {
        touched.clear();
        if (forward ? redos > 0 && undo.redo() : undos > 0 && undo.undo()) {
            undos += forward ? 1 : -1;
            redos += forward ? -1 : 1;
            for (Tile t : map.getTiles()) touched.add(new Point(t.getX(), t.getY()));
        } else if (forward) redos = 0; else undos = 0;
        return changed();
    }

    // ---- Minecraft ----------------------------------------------------------------------------

    /** The Minecraft versions it can export for, newest first: [id, name]. */
    Object versions(JsonNode o) {
        List<String[]> all = new ArrayList<>();
        for (Platform p : DefaultPlugin.DEFAULT_JAVA_PLATFORMS) if (fits(p)) all.add(0, new String[] {p.id, p.displayName});
        return all;
    }

    /** The version the map was made for, and the ones since Minecraft 1.18 that are high and deep enough. */
    private boolean fits(Platform p) {
        if (p == world.getPlatform()) return true;
        return p.minZ < 0 && Arrays.stream(p.minHeights).anyMatch(h -> h == map.getMinHeight()) && Arrays.stream(p.maxHeights).anyMatch(h -> h == map.getMaxHeight());
    }

    /** Makes the Minecraft world in the folder "to": version, mode (creative or survival), cheats. */
    Object export(JsonNode o) throws Exception {
        // (from a copy: exporting changes the map a little)
        File copy = File.createTempFile("export", ".world");
        try {
            new WorldIO(world).save(new BufferedOutputStream(new FileOutputStream(copy)));
            WorldIO io = new WorldIO();
            io.load(new BufferedInputStream(new FileInputStream(copy)));
            World2 w = io.getWorld();
            Platform platform = DefaultPlugin.DEFAULT_JAVA_PLATFORMS.stream().filter(p -> p.id.equals(o.get("version").asText())).findFirst().orElseThrow(IllegalArgumentException::new);
            w.setPlatform(platform);
            boolean creative = ! o.path("mode").asText().equals("survival");
            w.setGameType(creative ? GameType.CREATIVE : GameType.SURVIVAL);
            w.setAllowCheats(o.path("cheats").asBoolean(creative));
            File to = new File(o.get("to").asText());
            to.mkdirs();
            WorldExporter exporter = PlatformManager.getInstance().getExporter(w, EXPORT_EVERYTHING);
            Progress progress = new Progress();
            exporter.export(to, w.getName(), null, progress);
            progress.done("export");
        } finally {
            copy.delete();
        }
        return new File(o.get("to").asText()).list();
    }

    private static void progress(float part) throws IOException { say(Collections.singletonMap("progress", part)); }

    private static final class Progress implements ProgressReceiver {
        private int told = -1;
        private volatile Throwable wrong;

        /** The work of other threads: throws what went wrong in them. */
        void done(String what) throws Exception {
            checkForCancellation();
            if (wrong instanceof OutOfMemoryError) throw (Error) wrong;
            if (wrong != null) throw new Exception(what, wrong);
        }


        @Override public void setProgress(float part) throws OperationCancelled {
            checkForCancellation();
            synchronized (this) {
                if ((int) (part * 200) == told) return;
                told = (int) (part * 200);
            }
            try { progress(part); } catch (IOException e) { throw new UncheckedIOException(e); }
        }
        @Override public void exceptionThrown(Throwable t) { t.printStackTrace(); if (wrong == null) wrong = t; }
        @Override public void done() { }
        @Override public void setMessage(String text) throws OperationCancelled { checkForCancellation(); }
        @Override public void checkForCancellation() throws OperationCancelled { if (stop) throw new OperationCancelled("stopped"); }
        @Override public void reset() { }
        @Override public void subProgressStarted(SubProgressReceiver sub) { }
    }
}
