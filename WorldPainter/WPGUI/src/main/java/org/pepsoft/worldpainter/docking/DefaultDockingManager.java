package org.pepsoft.worldpainter.docking;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.*;

import static org.pepsoft.worldpainter.docking.DockContext.DOCK_SIDE_EAST;
import static org.pepsoft.worldpainter.docking.DockContext.DOCK_SIDE_WEST;

/**
 * Plain Swing implementation of {@link DockingManager}. Frames are docked on the west or east side of the workspace.
 * Frames with the same side and index form a group, shown as tabs when there is more than one. Groups are stacked
 * vertically in order of index with draggable dividers between them, and the sides themselves can be resized or
 * collapsed. The layout (side widths, divider positions, selected tabs and where each frame is docked) can be saved and
 * restored.
 */
public class DefaultDockingManager implements DockingManager {
    public DefaultDockingManager(RootPaneContainer holder, Container contentContainer) {
        this.holder = holder;
        contentContainer.add(mainContainer, BorderLayout.CENTER);
        rebuild();
    }

    @Override
    public void addFrame(DockableFrame frame) {
        frames.put(frame.getKey(), frame);
        if (frame.side == -1) {
            Placement placement = savedPlacements.get(frame.getKey());
            if (placement != null) {
                frame.side = placement.side;
                frame.index = placement.index;
            } else {
                frame.side = normaliseSide(frame.getInitSide());
                frame.index = frame.getInitIndex();
            }
        }
        rebuild();
    }

    @Override
    public void removeFrame(String key) {
        DockableFrame frame = frames.remove(key);
        if (frame != null) {
            frame.side = -1;
            frame.index = -1;
            final Container parent = frame.getParent();
            if (parent != null) {
                parent.remove(frame);
            }
            rebuild();
        }
    }

    @Override
    public DockableFrame getFrame(String key) {
        return frames.get(key);
    }

    @Override
    public void showFrame(String key) {
        DockableFrame frame = frames.get(key);
        if (frame == null) {
            return;
        }
        final Component tab = tabOf(frame);
        if (tab != null) {
            ((JTabbedPane) tab.getParent()).setSelectedComponent(tab);
        }
        // Make sure the side the frame is on is not collapsed
        JSplitPane split = (frame.side == DOCK_SIDE_EAST) ? eastSplit : westSplit;
        if (split != null) {
            if ((frame.side == DOCK_SIDE_WEST) && (split.getDividerLocation() < MIN_VISIBLE_SIZE)) {
                split.setDividerLocation(sideWidth(DOCK_SIDE_WEST));
            } else if ((frame.side == DOCK_SIDE_EAST) && (split.getWidth() - split.getDividerLocation() < MIN_VISIBLE_SIZE)) {
                split.setDividerLocation(split.getWidth() - sideWidth(DOCK_SIDE_EAST) - split.getDividerSize());
            }
        }
    }

    @Override
    public void activateFrame(String key) {
        showFrame(key);
    }

    @Override
    public void dockFrame(String key, int side, int index) {
        DockableFrame frame = frames.get(key);
        if (frame != null) {
            frame.side = normaliseSide(side);
            frame.index = index;
            rebuild();
        }
    }

    @Override
    public Workspace getWorkspace() {
        return workspace;
    }

    @Override
    public JComponent getMainContainer() {
        return mainContainer;
    }

    @Override
    public byte[] getLayoutRawData() {
        Properties props = new Properties();
        if (westSplit != null) {
            props.setProperty("west.width", Integer.toString(westSplit.getDividerLocation()));
        }
        if (eastSplit != null) {
            props.setProperty("east.width", Integer.toString(eastSplit.getWidth() - eastSplit.getDividerLocation() - eastSplit.getDividerSize()));
        }
        for (Map.Entry<Integer, List<JSplitPane>> entry: groupSplits.entrySet()) {
            List<JSplitPane> splits = entry.getValue();
            for (int i = 0; i < splits.size(); i++) {
                props.setProperty(sideName(entry.getKey()) + ".divider." + i, Integer.toString(splits.get(i).getDividerLocation()));
            }
        }
        for (DockableFrame frame: frames.values()) {
            props.setProperty("frame." + frame.getKey(), sideName(frame.side) + "," + frame.index);
            if (isSelectedTab(frame)) {
                props.setProperty("selected." + sideName(frame.side) + "." + frame.index, frame.getKey());
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(MAGIC);
            props.store(new OutputStreamWriter(out, StandardCharsets.UTF_8), null);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void loadLayoutFrom(InputStream in) {
        Properties props;
        try {
            byte[] data = in.readAllBytes();
            if ((data.length < MAGIC.length) || (! Arrays.equals(Arrays.copyOf(data, MAGIC.length), MAGIC))) {
                // Not our format, for instance a layout saved by the JIDE Docking Framework
                resetToDefault();
                return;
            }
            props = new Properties();
            props.load(new InputStreamReader(new ByteArrayInputStream(data, MAGIC.length, data.length - MAGIC.length), StandardCharsets.UTF_8));
        } catch (IOException e) {
            resetToDefault();
            return;
        }
        savedPlacements.clear();
        for (String name: props.stringPropertyNames()) {
            if (name.startsWith("frame.")) {
                String[] parts = props.getProperty(name).split(",");
                try {
                    savedPlacements.put(name.substring(6), new Placement(parseSide(parts[0]), Integer.parseInt(parts[1])));
                } catch (RuntimeException e) {
                    // Ignore malformed entry
                }
            }
        }
        for (DockableFrame frame: frames.values()) {
            Placement placement = savedPlacements.get(frame.getKey());
            if (placement != null) {
                frame.side = placement.side;
                frame.index = placement.index;
            } else {
                frame.side = normaliseSide(frame.getInitSide());
                frame.index = frame.getInitIndex();
            }
        }
        layoutProperties = props;
        rebuild();
    }

    @Override
    public void resetToDefault() {
        savedPlacements.clear();
        layoutProperties = null;
        for (DockableFrame frame: frames.values()) {
            frame.side = normaliseSide(frame.getInitSide());
            frame.index = frame.getInitIndex();
        }
        westWidth = -1;
        eastWidth = -1;
        // Start from scratch: new split panes and default group heights
        groupSplits.clear();
        previousGroupDividers.clear();
        westSplit = null;
        eastSplit = null;
        rebuild();
    }

    @Override
    public void setOutlineMode(int outlineMode) {
        // Not applicable; frames are moved without drag outlines
    }

    @Override
    public void setGroupAllowedOnSidePane(boolean groupAllowedOnSidePane) {
        // Not applicable
    }

    @Override
    public void setTabbedPaneCustomizer(TabbedPaneCustomizer customizer) {
        // Tabs are always placed on top in this implementation, which works better with the narrow side panels
    }

    private void rebuild() {
        // Remember the current side widths so that adding or removing frames does not change them
        if ((westSplit != null) && (westSplit.getWidth() > 0) && (westSplit.getDividerLocation() > 0)) {
            westWidth = westSplit.getDividerLocation();
        }
        if ((eastSplit != null) && (eastSplit.getWidth() > 0)) {
            eastWidth = eastSplit.getWidth() - eastSplit.getDividerLocation() - eastSplit.getDividerSize();
        }
        Map<Integer, String> selectedKeys = new HashMap<>();
        for (DockableFrame frame: frames.values()) {
            if (isSelectedTab(frame)) {
                selectedKeys.put(groupId(frame.side, frame.index), frame.getKey());
            }
        }

        // Keep the heights of the groups too
        // (only from split panes that have been laid out; several rebuilds can happen before that)
        for (Map.Entry<Integer, List<JSplitPane>> entry: groupSplits.entrySet()) {
            final List<JSplitPane> splits = entry.getValue();
            for (int i = 0; i < splits.size(); i++) {
                final JSplitPane split = splits.get(i);
                if ((split.getHeight() > 0) && (split.getDividerLocation() > 0)) {
                    previousGroupDividers.put(sideName(entry.getKey()) + ".divider." + i, split.getDividerLocation());
                }
            }
        }
        groupSplits.clear();
        final Component west = createSide(DOCK_SIDE_WEST, selectedKeys);
        final Component east = createSide(DOCK_SIDE_EAST, selectedKeys);
        final boolean reused = (west != null) && (east != null) && (westSplit != null) && (eastSplit != null);
        if (reused) {
            // Same structure as before: keep the split panes, so the sides keep their exact widths
            final int westLocation = westSplit.getDividerLocation(), eastLocation = eastSplit.getDividerLocation();
            westSplit.setLeftComponent(west);
            eastSplit.setRightComponent(east);
            westSplit.setDividerLocation(westLocation);
            eastSplit.setDividerLocation(eastLocation);
        } else {
            mainContainer.removeAll();
            Component centre = workspace;
            eastSplit = null;
            westSplit = null;
            if (east != null) {
                eastSplit = createHorizontalSplit(centre, east, 1.0);
                centre = eastSplit;
            }
            if (west != null) {
                westSplit = createHorizontalSplit(west, centre, 0.0);
                centre = westSplit;
            }
            mainContainer.add(centre, BorderLayout.CENTER);
        }
        mainContainer.revalidate();
        mainContainer.repaint();

        // Divider locations can only be set reliably once the components have been laid out
        final Properties props = layoutProperties;
        final boolean sides = (props != null) || ! reused;
        SwingUtilities.invokeLater(() -> applyDividerLocations(props, sides));
    }

    private void applyDividerLocations(Properties props, boolean sides) {
        if (sides && (westSplit != null)) {
            int width = intProperty(props, "west.width", (westWidth > 0) ? westWidth : sideWidth(DOCK_SIDE_WEST));
            westSplit.setDividerLocation(width);
        }
        if (sides && (eastSplit != null)) {
            int width = intProperty(props, "east.width", (eastWidth > 0) ? eastWidth : sideWidth(DOCK_SIDE_EAST));
            eastWidth = width;
            final JSplitPane split = eastSplit;
            if (split.getWidth() > 0) {
                split.setDividerLocation(split.getWidth() - width - split.getDividerSize());
            } else {
                // Not laid out yet; place the divider as soon as it has its size
                split.addComponentListener(new java.awt.event.ComponentAdapter() {
                    @Override
                    public void componentResized(java.awt.event.ComponentEvent e) {
                        if (split.getWidth() > 0) {
                            split.removeComponentListener(this);
                            split.setDividerLocation(split.getWidth() - width - split.getDividerSize());
                        }
                    }
                });
            }
        }
        for (Map.Entry<Integer, List<JSplitPane>> entry: groupSplits.entrySet()) {
            List<JSplitPane> splits = entry.getValue();
            for (int i = 0; i < splits.size(); i++) {
                JSplitPane split = splits.get(i);
                // Give each group at least some room, since panels such as Tool Settings are empty until a tool is chosen
                final String key = sideName(entry.getKey()) + ".divider." + i;
                int defaultLocation = previousGroupDividers.containsKey(key)
                        ? previousGroupDividers.get(key)
                        : Math.max(split.getTopComponent().getPreferredSize().height, MIN_GROUP_HEIGHT);
                split.setDividerLocation(intProperty(props, key, defaultLocation));
            }
        }
        if (props != null) {
            for (String name: props.stringPropertyNames()) {
                if (name.startsWith("selected.")) {
                    showFrame(props.getProperty(name));
                }
            }
            layoutProperties = null;
        }
    }

    private Component createSide(int side, Map<Integer, String> selectedKeys) {
        SortedMap<Integer, List<DockableFrame>> groups = new TreeMap<>();
        for (DockableFrame frame: frames.values()) {
            if (frame.side == side) {
                groups.computeIfAbsent(frame.index, i -> new ArrayList<>()).add(frame);
            }
        }
        if (groups.isEmpty()) {
            return null;
        }
        List<Component> groupComponents = new ArrayList<>();
        for (Map.Entry<Integer, List<DockableFrame>> entry: groups.entrySet()) {
            groupComponents.add(createGroup(entry.getValue(), selectedKeys.get(groupId(side, entry.getKey()))));
        }
        // Stack the groups vertically, the last one getting any extra space
        List<JSplitPane> splits = new ArrayList<>();
        Component result = groupComponents.get(groupComponents.size() - 1);
        for (int i = groupComponents.size() - 2; i >= 0; i--) {
            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, true, groupComponents.get(i), result);
            split.setResizeWeight(0.0);
            split.setBorder(null);
            splits.add(0, split);
            result = split;
        }
        groupSplits.put(side, splits);
        return result;
    }

    private Component createGroup(List<DockableFrame> frames, String selectedKey) {
        if (frames.size() == 1) {
            DockableFrame frame = frames.get(0);
            JPanel panel = new JPanel(new BorderLayout());
            JLabel header = new JLabel(frame.getTitle(), frame.getFrameIcon(), SwingConstants.LEADING);
            header.setFont(header.getFont().deriveFont(Font.BOLD));
            Color lineColour = UIManager.getColor("Separator.foreground");
            header.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, (lineColour != null) ? lineColour : Color.GRAY), new EmptyBorder(2, 4, 2, 4)));
            panel.add(header, BorderLayout.NORTH);
            panel.add(wrap(frame), BorderLayout.CENTER);
            panel.setMinimumSize(new Dimension(0, header.getPreferredSize().height));
            return panel;
        } else {
            JTabbedPane tabbedPane = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.WRAP_TAB_LAYOUT);
            for (DockableFrame frame: frames) {
                final JScrollPane tab = wrap(frame);
                tabbedPane.addTab(frame.getTabTitle(), frame.getFrameIcon(), tab, frame.getToolTipText());
                if (frame.getKey().equals(selectedKey)) {
                    tabbedPane.setSelectedComponent(tab);
                }
            }
            tabbedPane.setMinimumSize(new Dimension(0, 0));
            return tabbedPane;
        }
    }

    private static JScrollPane wrap(DockableFrame frame) {
        final JScrollPane scrollPane = new JScrollPane(frame, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(null);
        scrollPane.setMinimumSize(new Dimension(0, 0));
        return scrollPane;
    }

    /**
     * The tab of a tabbed pane that holds the frame, or {@code null} if the frame is not in a tabbed pane.
     */
    private static Component tabOf(DockableFrame frame) {
        Component component = frame;
        while (component != null) {
            final Container parent = component.getParent();
            if (parent instanceof JTabbedPane) {
                return component;
            }
            component = parent;
        }
        return null;
    }

    private static boolean isSelectedTab(DockableFrame frame) {
        final Component tab = tabOf(frame);
        return (tab != null) && (((JTabbedPane) tab.getParent()).getSelectedComponent() == tab);
    }

    private JSplitPane createHorizontalSplit(Component left, Component right, double resizeWeight) {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, true, left, right);
        split.setResizeWeight(resizeWeight);
        split.setOneTouchExpandable(true);
        split.setBorder(null);
        return split;
    }

    private int sideWidth(int side) {
        int width = 0;
        for (DockableFrame frame: frames.values()) {
            if (frame.side == side) {
                width = Math.max(width, Math.max(frame.getDockedWidth(), frame.getPreferredSize().width));
            }
        }
        // Leave room for a vertical scroll bar
        Object scrollBarWidth = UIManager.get("ScrollBar.width");
        return width + ((scrollBarWidth instanceof Integer) ? (Integer) scrollBarWidth : 16) + 8;
    }

    private static int intProperty(Properties props, String name, int defaultValue) {
        if (props != null) {
            String value = props.getProperty(name);
            if (value != null) {
                try {
                    return Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    // Fall through
                }
            }
        }
        return defaultValue;
    }

    private static int groupId(int side, int index) {
        return side * 1000 + index;
    }

    private static int normaliseSide(int side) {
        return (side == DOCK_SIDE_EAST) ? DOCK_SIDE_EAST : DOCK_SIDE_WEST;
    }

    private static String sideName(int side) {
        return (side == DOCK_SIDE_EAST) ? "east" : "west";
    }

    private static int parseSide(String name) {
        return name.equals("east") ? DOCK_SIDE_EAST : DOCK_SIDE_WEST;
    }

    @SuppressWarnings({"FieldCanBeLocal", "unused"}) // Kept for API parity with JIDE
    private final RootPaneContainer holder;
    private final JPanel mainContainer = new JPanel(new BorderLayout());
    private final Workspace workspace = new Workspace();
    private final Map<String, DockableFrame> frames = new LinkedHashMap<>();
    private final Map<String, Placement> savedPlacements = new HashMap<>();
    private final Map<Integer, List<JSplitPane>> groupSplits = new HashMap<>();
    private final Map<String, Integer> previousGroupDividers = new HashMap<>();
    private JSplitPane westSplit, eastSplit;
    private int westWidth = -1, eastWidth = -1;
    private Properties layoutProperties;

    private static final byte[] MAGIC = "#WPDOCK1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int MIN_VISIBLE_SIZE = 20;
    private static final int MIN_GROUP_HEIGHT = 150;

    private static final class Placement {
        Placement(int side, int index) {
            this.side = side;
            this.index = index;
        }

        final int side, index;
    }
}
