package org.pepsoft.worldpainter.docking;

import javax.swing.*;
import java.awt.*;

/**
 * The central area of a {@link DockingManager}, around which the dockable frames are arranged.
 */
public class Workspace extends JPanel {
    Workspace() {
        super(new BorderLayout());
    }
}
