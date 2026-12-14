package org.pepsoft.worldpainter.docking;

import javax.swing.*;
import java.awt.*;

/**
 * A panel which can be docked to one side of the workspace by a {@link DockingManager}. Frames with the same side and
 * index are shown as tabs in one group; groups on the same side are stacked vertically in order of their index.
 */
public class DockableFrame extends JPanel implements Scrollable {
    public DockableFrame(String key) {
        super(new BorderLayout());
        this.key = key;
        title = key;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTabTitle() {
        return (tabTitle != null) ? tabTitle : title;
    }

    public void setTabTitle(String tabTitle) {
        this.tabTitle = tabTitle;
    }

    public void setSideTitle(String sideTitle) {
        // Not used by this implementation
    }

    public Icon getFrameIcon() {
        return frameIcon;
    }

    public void setFrameIcon(Icon frameIcon) {
        this.frameIcon = frameIcon;
    }

    public int getInitSide() {
        return initSide;
    }

    public void setInitSide(int initSide) {
        this.initSide = initSide;
    }

    public int getInitIndex() {
        return initIndex;
    }

    public void setInitIndex(int initIndex) {
        this.initIndex = initIndex;
    }

    public void setInitMode(int initMode) {
        // Frames are always docked in this implementation
    }

    public int getDockedWidth() {
        return dockedWidth;
    }

    public void setDockedWidth(int dockedWidth) {
        this.dockedWidth = dockedWidth;
    }

    public int getDockedHeight() {
        return dockedHeight;
    }

    public void setDockedHeight(int dockedHeight) {
        this.dockedHeight = dockedHeight;
    }

    // The following JIDE settings have no equivalent in this implementation and are accepted for compatibility only

    public void setAutohideWidth(int autohideWidth) {}
    public void setUndockedBounds(Rectangle undockedBounds) {}
    public void setHidable(boolean hidable) {}
    public void setAvailableButtons(int availableButtons) {}
    public void setShowContextMenu(boolean showContextMenu) {}
    public void setAutohideWhenActive(boolean autohideWhenActive) {}
    public void setMaximizable(boolean maximizable) {}

    // Scrollable: the docking manager puts each frame in a vertical scroll pane, so that panels taller than the space
    // available (for instance the Layers panel on a small screen) can still be reached

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 16;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(((orientation == SwingConstants.VERTICAL) ? visibleRect.height : visibleRect.width) - 16, 16);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        // Fill the viewport when it is taller than the frame needs, scroll when it is shorter
        return (getParent() instanceof JViewport) && (getParent().getHeight() > getPreferredSize().height);
    }

    // Side and index the frame is currently docked at; may differ from the initial ones
    int side = -1, index = -1;

    private String key, title, tabTitle;
    private Icon frameIcon;
    private int initSide = DockContext.DOCK_SIDE_WEST, initIndex, dockedWidth, dockedHeight;

    public static final int BUTTON_CLOSE = 1;
    public static final int BUTTON_AUTOHIDE = 2;
    public static final int BUTTON_FLOATING = 4;
    public static final int BUTTON_MAXIMIZE = 8;
    public static final int BUTTON_HIDE_AUTOHIDE = 16;
}
