package org.example.rsis.ui.theme;

import javax.swing.LookAndFeel;
import javax.swing.UIDefaults;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.plaf.metal.OceanTheme;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * 첫 화면을 만들기 전에 Swing 기본값({@link UIManager})에 앱 테마를 적용한다. EDT에서 호출한다.
 *
 * <p>OS마다 모양이 달라지지 않도록 크로스플랫폼 Metal을 바탕으로 두고 서체·색상을 덮어쓴다.
 * 메뉴·대화상자·목록 같은 기본 위젯도 Pretendard와 역할별 색상을 쓰게 된다.
 */
public final class AppThemeDefaults {

    private AppThemeDefaults() {
    }

    public static void install(AppTheme theme) {
        UIManager.put("swing.boldMetal", Boolean.FALSE);
        LookAndFeel current = UIManager.getLookAndFeel();
        if (!(current instanceof MetalLookAndFeel)) {
            try {
                MetalLookAndFeel.setCurrentTheme(new OceanTheme());
                UIManager.setLookAndFeel(new MetalLookAndFeel());
            } catch (UnsupportedLookAndFeelException e) {
                throw new IllegalStateException("Metal LookAndFeel을 적용할 수 없습니다", e);
            }
        }
        applyFonts(theme.type());
        applyColors(theme.palette());
    }

    private static void applyFonts(AppTypography type) {
        FontUIResource body = new FontUIResource(type.body().font());
        UIDefaults defaults = UIManager.getDefaults();
        List<Object> fontKeys = new ArrayList<>();
        for (Object key : defaults.keySet()) {
            if (key instanceof String name && name.endsWith(".font")) {
                fontKeys.add(key);
            }
        }
        fontKeys.forEach(key -> UIManager.put(key, body));
        UIManager.put("Label.font", body);
        UIManager.put("ToolTip.font", new FontUIResource(type.caption().font()));
        UIManager.put("TitledBorder.font", new FontUIResource(type.label().font()));
    }

    private static void applyColors(AppPalette p) {
        Color canvas = p.surface().canvas();
        Color panel = p.surface().panel();
        Color text = p.text().primary();
        Color muted = p.text().muted();
        Color selection = p.surface().selected();
        Color soft = p.action().soft();
        Color border = p.border().subtle();

        put("Panel.background", canvas);
        put("Panel.foreground", text);
        put("Label.foreground", text);
        put("Label.disabledForeground", muted);
        put("Viewport.background", canvas);
        put("ScrollPane.background", canvas);
        put("Separator.foreground", border);
        put("Separator.background", canvas);
        put("ToolTip.background", p.surface().inverse());
        put("ToolTip.foreground", p.text().inverse());

        for (String prefix : List.of("TextField", "PasswordField", "FormattedTextField", "TextArea", "EditorPane", "TextPane")) {
            put(prefix + ".background", panel);
            put(prefix + ".foreground", text);
            put(prefix + ".caretForeground", text);
            put(prefix + ".selectionBackground", soft);
            put(prefix + ".selectionForeground", text);
            put(prefix + ".inactiveForeground", muted);
            put(prefix + ".inactiveBackground", p.surface().disabled());
        }
        for (String prefix : List.of("List", "Table", "Tree", "ComboBox")) {
            put(prefix + ".background", panel);
            put(prefix + ".foreground", text);
            put(prefix + ".selectionBackground", selection);
            put(prefix + ".selectionForeground", text);
        }
        put("Tree.textBackground", panel);
        put("Tree.textForeground", text);
        put("Table.gridColor", border);
        put("TableHeader.background", p.surface().subtle());
        put("TableHeader.foreground", p.text().secondary());

        for (String prefix : List.of("CheckBox", "RadioButton", "ToggleButton", "Button")) {
            put(prefix + ".background", canvas);
            put(prefix + ".foreground", text);
            put(prefix + ".focus", p.border().focus());
        }
        put("Button.select", soft);
        put("Button.disabledText", muted);

        put("OptionPane.background", panel);
        put("OptionPane.messageForeground", text);
        put("Menu.background", panel);
        put("Menu.foreground", text);
        put("MenuBar.background", panel);
        put("MenuItem.background", panel);
        put("MenuItem.foreground", text);
        put("MenuItem.selectionBackground", selection);
        put("MenuItem.selectionForeground", text);
        put("PopupMenu.background", panel);

        // 스크롤바는 RsisScrollBarUI가 그린다(화살표 없음, 투명 트랙, 알약 썸).
        UIManager.put("ScrollBarUI", RsisScrollBarUI.class.getName());
        UIManager.put("ScrollBar.width", AppMetrics.SCROLLBAR);
        put("ScrollBar.background", canvas);
        put("ScrollBar.track", canvas);
        put(RsisScrollBarUI.THUMB_KEY, p.border().control());
        put(RsisScrollBarUI.THUMB_ACTIVE_KEY, p.text().muted());
        put("ScrollBar.thumbHighlight", p.border().control());
        put("ScrollBar.thumbShadow", p.border().control());
        put("ProgressBar.foreground", p.action().primary());
        put("ProgressBar.background", p.surface().disabled());
    }

    private static void put(String key, Color color) {
        UIManager.put(key, new ColorUIResource(color));
    }
}
