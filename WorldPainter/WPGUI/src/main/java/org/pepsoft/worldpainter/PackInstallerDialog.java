package org.pepsoft.worldpainter;

import org.pepsoft.util.DesktopUtils;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * MCOS build: lists community brush and object packs that may not be shipped inside WorldPainter. For each pack it
 * opens the author's own download page, and installs the file the user downloaded into their own WorldPainter folder:
 * brushes become a brush palette, objects go to a folder that the custom objects file chooser opens in.
 */
public final class PackInstallerDialog extends JDialog {
    public PackInstallerDialog(Window parent) {
        super(parent, "Get brush and object packs", ModalityType.APPLICATION_MODAL);
        final JPanel list = new JPanel(new GridBagLayout());
        list.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        final GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        c.gridx = 0;
        c.gridwidth = 3;
        list.add(new JLabel("<html>These packs are made by other people and can't be shipped inside WorldPainter.<br>"
                + "1. Press <b>Download page</b> and download the pack from its author.<br>"
                + "2. Press <b>Install downloaded file</b> and pick the .zip (or the folder you unpacked it to).</html>"), c);
        c.gridwidth = 1;
        for (Pack pack: PACKS) {
            c.gridy++;
            c.gridx = 0;
            c.weightx = 1.0;
            list.add(new JLabel("<html><b>" + pack.name + "</b><br>" + pack.kind.label + " by " + pack.author
                    + ((pack.note != null) ? ("<br><i>" + pack.note + "</i>") : "") + "</html>"), c);
            c.weightx = 0.0;
            c.gridx = 1;
            final JButton pageButton = new JButton("Download page");
            pageButton.addActionListener(e -> {
                try {
                    DesktopUtils.open(URI.create(pack.url).toURL());
                } catch (java.net.MalformedURLException ex) {
                    throw new RuntimeException(ex);
                }
            });
            list.add(pageButton, c);
            c.gridx = 2;
            final JButton installButton = new JButton("Install downloaded file...");
            installButton.addActionListener(e -> install(pack));
            list.add(installButton, c);
        }
        c.gridy++;
        c.gridx = 2;
        c.anchor = GridBagConstraints.EAST;
        final JButton closeButton = new JButton("Close");
        closeButton.addActionListener(e -> dispose());
        list.add(closeButton, c);
        setContentPane(new JScrollPane(list));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setLocationRelativeTo(parent);
    }

    private void install(Pack pack) {
        final JFileChooser chooser = new JFileChooser(new File(System.getProperty("user.home"), "Downloads"));
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setDialogTitle("Pick the downloaded " + pack.name + " (.zip or unpacked folder)");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        final File source = chooser.getSelectedFile();
        final File target = new File(new File(Configuration.getConfigDir(), pack.kind.folder), pack.name);
        try {
            final int count;
            if (source.isDirectory()) {
                count = copyFromFolder(source, target, pack.kind);
            } else if (source.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                count = copyFromZip(source, target, pack.kind);
            } else {
                JOptionPane.showMessageDialog(this, "That isn't a .zip file. If the pack came as another kind of archive,\n"
                        + "unpack it first and pick the unpacked folder.", "Can't Install", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (count == 0) {
                JOptionPane.showMessageDialog(this, "No " + pack.kind.label.toLowerCase(Locale.ROOT) + " were found in " + source.getName() + ".",
                        "Nothing Installed", JOptionPane.WARNING_MESSAGE);
            } else if (pack.kind == Kind.BRUSHES) {
                JOptionPane.showMessageDialog(this, "Installed " + count + " brushes. Restart WorldPainter to see them\n"
                        + "in their own palette next to Brushes.", "Installed", JOptionPane.INFORMATION_MESSAGE);
            } else {
                Configuration.getInstance().setCustomObjectsDirectory(target);
                JOptionPane.showMessageDialog(this, "Installed " + count + " objects in\n" + target + "\n\n"
                        + "To use them: Layers > + > Add a custom objects layer, then Add objects.\n"
                        + "The file picker opens in that folder.", "Installed", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Installing failed: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static int copyFromFolder(File dir, File target, Kind kind) throws IOException {
        int count = 0;
        final File[] files = dir.listFiles();
        if (files == null) {
            return 0;
        }
        for (File file: files) {
            if (file.isDirectory()) {
                count += copyFromFolder(file, (kind == Kind.OBJECTS) ? new File(target, file.getName()) : target, kind);
            } else if (kind.accepts(file.getName())) {
                target.mkdirs();
                Files.copy(file.toPath(), new File(target, file.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
        }
        return count;
    }

    private static int copyFromZip(File zip, File target, Kind kind) throws IOException {
        int count = 0;
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                final String path = entry.getName().replace('\\', '/');
                final String name = path.substring(path.lastIndexOf('/') + 1);
                if (entry.isDirectory() || path.contains("__MACOSX") || name.startsWith(".") || (! kind.accepts(name))) {
                    continue;
                }
                File dest = new File(target, name);
                if (kind == Kind.OBJECTS) {
                    // Keep the pack's own folders, but never write outside the target folder
                    final File candidate = new File(target, path).getCanonicalFile();
                    if (candidate.toPath().startsWith(target.getCanonicalFile().toPath())) {
                        dest = candidate;
                    }
                }
                dest.getParentFile().mkdirs();
                Files.copy(in, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
        }
        return count;
    }

    enum Kind {
        BRUSHES("Brushes", "brushes", ImageIO.getReaderFileSuffixes()),
        OBJECTS("Objects", "objects", new String[] {"bo2", "bo3", "schematic", "schem", "nbt"});

        Kind(String label, String folder, String[] extensions) {
            this.label = label;
            this.folder = folder;
            this.extensions = extensions;
        }

        boolean accepts(String name) {
            final String lowerCase = name.toLowerCase(Locale.ROOT);
            for (String extension: extensions) {
                if (lowerCase.endsWith("." + extension.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
            return false;
        }

        final String label, folder;
        final String[] extensions;
    }

    record Pack(String name, String author, Kind kind, String url, String note) {}

    static final Pack[] PACKS = {
        new Pack("Evman's Free Brush Pack", "Evmanz", Kind.BRUSHES,
                "https://www.planetminecraft.com/project/evman-s-free-brush-pack-44-high-quality-custom-brushes-world-painter/",
                "44 mountain, hill and terrain height brushes"),
        new Pack("Darth's Custom Object Pack", "Darth", Kind.OBJECTS,
                "https://www.planetminecraft.com/project/darths-custom-object-pack-126-objects-conquestreforged-weareconquest/",
                "Made for Conquest Reforged; objects using its blocks need that mod"),
        new Pack("Native Trees of Europe", "see download page", Kind.OBJECTS,
                "https://www.planetminecraft.com/project/native-trees-of-europe-template-repository-1779952/",
                null),
        new Pack("MCG Schematic Pack (trees, rocks and bushes)", "MCG", Kind.OBJECTS,
                "https://www.planetminecraft.com/project/mcg-schematic-pack-trees-rocks-amp-bushes/",
                null)
    };
}
