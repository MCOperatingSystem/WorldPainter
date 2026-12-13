package org.pepsoft.worldpainter.docking;

/**
 * Constants for {@link DockingManager}. Part of the open source docking implementation of the MCOS fork of
 * WorldPainter, which replaces the commercial JIDE Docking Framework with the subset of its API WorldPainter uses.
 */
public final class DockContext {
    private DockContext() {
        // Prevent instantiation
    }

    public static final int DOCK_SIDE_NORTH = 1;
    public static final int DOCK_SIDE_SOUTH = 2;
    public static final int DOCK_SIDE_EAST = 4;
    public static final int DOCK_SIDE_WEST = 8;

    public static final int STATE_HIDDEN = 0;
    public static final int STATE_FRAMEDOCKED = 1;
}
