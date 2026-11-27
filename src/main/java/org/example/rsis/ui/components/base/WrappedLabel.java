package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;

import javax.swing.JLabel;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/**
 * 주어진 폭에서 직접 줄을 나눠 그리는 여러 줄 라벨. 한글 설명문이 폭에 맞게 줄바꿈되도록 한다.
 * 띄어쓰기 단위로 나누고, 한 단어가 폭보다 길면 글자 단위로 나눈다.
 *
 * <p>Swing HTML은 CSS px를 포인트로 해석하고, {@code JTextArea}는 화면에 붙기 전에는 줄바꿈 높이를 계산하지 않아
 * 둘 다 결과가 일정하지 않다. 줄 높이는 {@link #setLineHeight}로 Figma 텍스트 스타일 값을 쓴다.
 */
public final class WrappedLabel extends JLabel {

    private int wrapWidth = 300;
    private int lineHeight = 22;
    private boolean following;

    public WrappedLabel() {
        setOpaque(false);
    }

    /**
     * 줄을 나눌 폭(논리 px). 폭이 바뀌면 다시 배치한다.
     *
     * @return 폭이 바뀌었으면 true. 부모가 아직 배치되지 않았으면 Swing이 부모 레이아웃 캐시를 지우지 않으므로,
     *         부모가 이 값을 보고 직접 {@code invalidateLayout}해야 한다.
     */
    public boolean setWrapWidth(int width) {
        if (width > 0 && width != wrapWidth) {
            wrapWidth = width;
            revalidate();
            repaint();
            return true;
        }
        return false;
    }

    /**
     * 배치된 폭을 따라 줄 나눔 폭을 바꾼다(카드 본문처럼 부모 폭에 맞춰 늘어나는 텍스트).
     * 폭이 바뀌면 부모 배치를 무효화해 다음 배치에서 높이가 맞춰진다.
     */
    public WrappedLabel followWidth() {
        following = true;
        return this;
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (following && setWrapWidth(width) && getParent() != null) {
            getParent().invalidate();
        }
    }

    public void setLineHeight(int lineHeight) {
        this.lineHeight = lineHeight;
        revalidate();
    }

    /** 현재 글꼴과 폭으로 나눈 줄. */
    public List<String> lines() {
        return wrap(getText(), getFontMetrics(getFont()), wrapWidth);
    }

    static List<String> wrap(String text, FontMetrics fm, int width) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return lines;
        }
        for (String paragraph : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(candidate) <= width) {
                    line.setLength(0);
                    line.append(candidate);
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                // 한 단어가 폭보다 길면 글자 단위로 나눈다.
                for (int i = 0; i < word.length(); i++) {
                    char ch = word.charAt(i);
                    if (!line.isEmpty() && fm.stringWidth(line.toString() + ch) > width) {
                        lines.add(line.toString());
                        line.setLength(0);
                    }
                    line.append(ch);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    @Override
    public Dimension getPreferredSize() {
        int count = Math.max(1, lines().size());
        return new Dimension(wrapWidth, count * lineHeight);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            g2.setFont(getFont());
            g2.setColor(getForeground());
            FontMetrics fm = g2.getFontMetrics();
            int y = 0;
            // 줄 나눔은 높이 계산과 같은 컴포넌트 메트릭으로 한다(안티앨리어싱 메트릭과 폭이 조금 달라 줄 수가 어긋나지 않게).
            for (String line : lines()) {
                g2.drawString(line, 0, y + (lineHeight - fm.getHeight()) / 2f + fm.getAscent());
                y += lineHeight;
            }
        } finally {
            g2.dispose();
        }
    }
}
