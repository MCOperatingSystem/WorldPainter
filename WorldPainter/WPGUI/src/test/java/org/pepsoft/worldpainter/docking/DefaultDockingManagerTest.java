package org.pepsoft.worldpainter.docking;

import org.junit.Test;

import javax.swing.*;
import java.awt.*;
import java.io.ByteArrayInputStream;

import static org.junit.Assert.*;
import static org.pepsoft.worldpainter.docking.DockContext.DOCK_SIDE_EAST;
import static org.pepsoft.worldpainter.docking.DockContext.DOCK_SIDE_WEST;

public class DefaultDockingManagerTest {
    @Test
    public void framesAreGroupedAndLayoutSurvivesRoundTrip() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel content = new JPanel(new BorderLayout());
            DefaultDockingManager manager = new DefaultDockingManager(null, content);
            manager.addFrame(frame("tools", DOCK_SIDE_WEST, 1));
            manager.addFrame(frame("layers", DOCK_SIDE_WEST, 3));
            manager.addFrame(frame("terrain", DOCK_SIDE_WEST, 3));
            manager.addFrame(frame("brushes", DOCK_SIDE_EAST, 1));

            // Frames with the same side and index share a tabbed pane
            assertTrue(isTabbed(manager.getFrame("layers")));
            assertSame(group(manager.getFrame("layers")), group(manager.getFrame("terrain")));
            assertFalse(isTabbed(manager.getFrame("tools")));

            // Move a frame, save, reset and restore
            manager.dockFrame("terrain", DOCK_SIDE_EAST, 1);
            assertSame(group(manager.getFrame("terrain")), group(manager.getFrame("brushes")));
            byte[] layout = manager.getLayoutRawData();
            manager.resetToDefault();
            assertNotSame(group(manager.getFrame("terrain")), group(manager.getFrame("brushes")));
            manager.loadLayoutFrom(new ByteArrayInputStream(layout));
            assertSame(group(manager.getFrame("terrain")), group(manager.getFrame("brushes")));

            // Foreign (e.g. JIDE) layout data falls back to the default layout
            manager.loadLayoutFrom(new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}));
            assertSame(group(manager.getFrame("terrain")), group(manager.getFrame("layers")));

            manager.removeFrame("terrain");
            assertNull(manager.getFrame("terrain"));
            assertFalse(isTabbed(manager.getFrame("layers")));
        });
    }

    private static boolean isTabbed(DockableFrame frame) {
        return group(frame) instanceof JTabbedPane;
    }

    /** The tabbed pane holding the frame, or its own group panel. */
    private static Component group(DockableFrame frame) {
        Component component = frame;
        while (component != null) {
            if (component instanceof JTabbedPane) {
                return component;
            }
            if ((component.getParent() instanceof JSplitPane) || (component.getParent() == null)) {
                return component;
            }
            component = component.getParent();
        }
        return null;
    }

    private static DockableFrame frame(String key, int side, int index) {
        DockableFrame frame = new DockableFrame(key);
        frame.setTitle(key);
        frame.setInitSide(side);
        frame.setInitIndex(index);
        frame.add(new JLabel(key));
        return frame;
    }
}
