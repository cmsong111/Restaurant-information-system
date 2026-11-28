package org.example.rsis.ui.components.base;

import org.example.rsis.ui.theme.AppMetrics;

import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.awt.Rectangle;

/** 뷰포트의 너비에 맞춰 다시 배치되는 세로 스크롤 콘텐츠. */
public final class ViewportPanel extends JPanel implements Scrollable {
    public ViewportPanel(LayoutManager layout) {
        super(layout);
    }

    @Override public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return AppMetrics.SPACE_LG;
    }

    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        int extent = orientation == SwingConstants.VERTICAL ? visible.height : visible.width;
        return Math.max(AppMetrics.SPACE_LG, extent - AppMetrics.SPACE_LG);
    }

    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
}
