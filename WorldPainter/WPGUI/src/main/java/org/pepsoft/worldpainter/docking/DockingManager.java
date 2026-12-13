package org.pepsoft.worldpainter.docking;

import javax.swing.*;
import java.io.IOException;
import java.io.InputStream;

/**
 * Arranges {@link DockableFrame}s around a central {@link Workspace}. This is the open source replacement, written for
 * the MCOS fork of WorldPainter, for the parts of the commercial JIDE Docking Framework API that WorldPainter uses.
 */
public interface DockingManager {
    void addFrame(DockableFrame frame);

    void removeFrame(String key);

    DockableFrame getFrame(String key);

    void showFrame(String key);

    void activateFrame(String key);

    void dockFrame(String key, int side, int index);

    Workspace getWorkspace();

    JComponent getMainContainer();

    /**
     * Serialise the current layout. The result can be passed to {@link #loadLayoutFrom(InputStream)} later.
     */
    byte[] getLayoutRawData();

    /**
     * Restore a layout previously obtained from {@link #getLayoutRawData()}. Data in any other format (such as layouts
     * saved by the JIDE Docking Framework) is ignored and the default layout is used instead.
     */
    void loadLayoutFrom(InputStream in);

    void resetToDefault();

    void setOutlineMode(int outlineMode);

    void setGroupAllowedOnSidePane(boolean groupAllowedOnSidePane);

    void setTabbedPaneCustomizer(TabbedPaneCustomizer customizer);

    interface TabbedPaneCustomizer {
        void customize(JTabbedPane tabbedPane);
    }

    int PARTIAL_OUTLINE_MODE = 0;
    int FULL_OUTLINE_MODE = 1;
    int TRANSPARENT_OUTLINE_MODE = 2;
    int MIX_OUTLINE_MODE = 3;
}
