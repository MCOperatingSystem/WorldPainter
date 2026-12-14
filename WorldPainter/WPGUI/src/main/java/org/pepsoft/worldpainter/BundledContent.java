package org.pepsoft.worldpainter;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Brush packs and custom layers (trees, rocks, ...) that ship with the MCOS build of WorldPainter. They live in the
 * directory named by the {@code org.pepsoft.worldpainter.bundledDir} system property (set by the Linux launcher to
 * {@code /usr/share/worldpainter/bundled}), in a {@code brushes} folder with one folder per brush palette and a
 * {@code layers} folder with one folder per pack of {@code .layer} files. Credits and licences are in
 * {@code CREDITS.md} in that directory.
 */
public final class BundledContent {
    private BundledContent() {
        // Prevent instantiation
    }

    /**
     * The directory with the bundled brush palettes, or {@code null} if there is none.
     */
    public static File getBrushesDir() {
        return subdir("brushes");
    }

    /**
     * The bundled layer packs: one entry per folder of {@code .layer} files, sorted by name. Empty if there are none.
     */
    public static List<LayerPack> getLayerPacks() {
        final File layersDir = subdir("layers");
        if (layersDir == null) {
            return Collections.emptyList();
        }
        final File[] packDirs = layersDir.listFiles(File::isDirectory);
        if (packDirs == null) {
            return Collections.emptyList();
        }
        Arrays.sort(packDirs);
        final List<LayerPack> packs = new ArrayList<>();
        for (File packDir: packDirs) {
            final File[] layerFiles = packDir.listFiles(f -> f.isFile() && f.getName().toLowerCase().endsWith(".layer"));
            if ((layerFiles != null) && (layerFiles.length > 0)) {
                Arrays.sort(layerFiles, Comparator.comparing(f -> f.getName().toLowerCase()));
                packs.add(new LayerPack(packDir.getName(), Arrays.asList(layerFiles)));
            }
        }
        return packs;
    }

    /**
     * The credits file of the bundled content, or {@code null} if there is none.
     */
    public static File getCreditsFile() {
        final File dir = getBundledDir();
        final File credits = (dir != null) ? new File(dir, "CREDITS.md") : null;
        return ((credits != null) && credits.isFile()) ? credits : null;
    }

    /**
     * The display name of a layer file: its name without the {@code .layer} extension.
     */
    public static String getLayerName(File layerFile) {
        final String name = layerFile.getName();
        return name.substring(0, name.length() - ".layer".length());
    }

    private static File getBundledDir() {
        if (! bundledDirResolved) {
            bundledDir = findBundledDir();
            bundledDirResolved = true;
            if (bundledDir != null) {
                logger.info("Bundled brushes and layers: " + bundledDir);
            } else {
                logger.warn("No bundled brushes and layers found");
            }
        }
        return bundledDir;
    }

    private static File findBundledDir() {
        // 1. Set by the launcher
        final String path = System.getProperty("org.pepsoft.worldpainter.bundledDir");
        if ((path != null) && new File(path).isDirectory()) {
            return new File(path);
        }
        // 2. Next to the jars (e.g. /usr/share/worldpainter/lib/*.jar -> /usr/share/worldpainter/bundled), in case
        //    WorldPainter was started some other way than through the launcher
        try {
            File dir = new File(BundledContent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
            for (int i = 0; (dir != null) && (i < 3); i++, dir = dir.getParentFile()) {
                final File candidate = new File(dir, "bundled");
                if (new File(candidate, "brushes").isDirectory()) {
                    return candidate;
                }
            }
        } catch (RuntimeException | java.net.URISyntaxException e) {
            logger.debug("Could not determine location of WorldPainter jar", e);
        }
        // 3. The standard install location
        final File standard = new File("/usr/share/worldpainter/bundled");
        return standard.isDirectory() ? standard : null;
    }

    private static File subdir(String name) {
        final File dir = getBundledDir();
        final File subdir = (dir != null) ? new File(dir, name) : null;
        return ((subdir != null) && subdir.isDirectory()) ? subdir : null;
    }

    private static File bundledDir;
    private static boolean bundledDirResolved;
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(BundledContent.class);

    public static final class LayerPack {
        LayerPack(String name, List<File> layerFiles) {
            this.name = name;
            this.layerFiles = layerFiles;
        }

        public final String name;
        public final List<File> layerFiles;
    }
}
