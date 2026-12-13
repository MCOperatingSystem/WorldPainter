package org.pepsoft.worldpainter.docking;

/**
 * A window which hosts a {@link DockingManager}.
 */
public interface DockableHolder {
    DockingManager getDockingManager();
}
