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
            assertTrue(manager.getFrame("layers").getParent() instanceof JTabbedPane);
            assertSame(manager.getFrame("layers").getParent(), manager.getFrame("terrain").getParent());
            assertFalse(manager.getFrame("tools").getParent() instanceof JTabbedPane);

            // Move a frame, save, reset and restore
            manager.dockFrame("terrain", DOCK_SIDE_EAST, 1);
            assertSame(manager.getFrame("terrain").getParent(), manager.getFrame("brushes").getParent());
            byte[] layout = manager.getLayoutRawData();
            manager.resetToDefault();
            assertNotSame(manager.getFrame("terrain").getParent(), manager.getFrame("brushes").getParent());
            manager.loadLayoutFrom(new ByteArrayInputStream(layout));
            assertSame(manager.getFrame("terrain").getParent(), manager.getFrame("brushes").getParent());

            // Foreign (e.g. JIDE) layout data falls back to the default layout
            manager.loadLayoutFrom(new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}));
            assertSame(manager.getFrame("terrain").getParent(), manager.getFrame("layers").getParent());

            manager.removeFrame("terrain");
            assertNull(manager.getFrame("terrain"));
            assertFalse(manager.getFrame("layers").getParent() instanceof JTabbedPane);
        });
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
