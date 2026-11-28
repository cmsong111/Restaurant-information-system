package org.example.rsis.ui.theme;

import java.awt.Dimension;

/**
 * Figma {@code RSIS · Dimensions} 컬렉션의 간격·모서리·컨트롤 크기(논리 픽셀).
 * Windows 배율(150% 등)은 JDK HiDPI 처리에 맡기고 여기서는 100% 기준 값만 둔다.
 */
public final class AppMetrics {

    public static final int SPACE_XS = 4;
    public static final int SPACE_SM = 8;
    public static final int SPACE_MD = 12;
    public static final int SPACE_LG = 16;
    public static final int SPACE_XL = 24;
    public static final int SPACE_2XL = 32;
    public static final int SPACE_3XL = 48;
    public static final int ADMIN_EDITOR_WIDTH = 440;

    public static final int RADIUS_SM = 6;
    public static final int RADIUS_MD = 10;
    public static final int RADIUS_LG = 14;
    public static final int RADIUS_PILL = 999;

    public static final int CONTROL = 40;
    public static final int CONTROL_SMALL = 32;
    public static final int NAV_ROW = 40;
    public static final int STORE_ROW = 72;
    public static final int INPUT_MULTILINE = 96;
    public static final int MAP_VIEW_HEIGHT = 320;
    public static final int MAP_PREVIEW_HEIGHT = 180;
    public static final int DIALOG_WIDTH = 480;
    public static final int STARTUP_DIALOG_WIDTH = 676;
    public static final int STARTUP_DIALOG_HEIGHT = 380;
    public static final int DIALOG_ACTION_WIDTH = 140;
    public static final int AUTH_BRAND_WIDTH = 440;
    public static final int AUTH_INPUT_ICON = 16;
    public static final int SIDEBAR_WIDTH = 224;
    /** Figma 29 컴팩트(창 폭 1024~1279, 150% 배율 1080p 포함) 사이드바 폭. */
    public static final int SIDEBAR_COMPACT_WIDTH = 184;
    /** 이 창 폭 미만이면 컴팩트 레이아웃(Figma 29 표준 데스크톱 ≥ 1280). */
    public static final int COMPACT_BREAKPOINT = 1280;

    /** 사이드바 항목 사이 간격과 상태 점 크기(Figma {@code Widget/SidebarItem}). */
    public static final int NAV_GAP = 6;
    public static final int NAV_DOT = 7;
    public static final int INFO_DOT = 10;
    /** 앱 마크(로고) 한 변(Figma {@code AppMark}). */
    public static final int APP_MARK = 36;
    /** 앱 마크와 제목 사이 간격(Figma {@code AppBrand} gap). */
    public static final int BRAND_GAP = 10;
    /** 키보드 포커스 링 두께(Figma {@code RSIS/Focus/Ring} spread). */
    public static final int FOCUS_RING = 3;

    /** 드롭다운 팝업(Figma {@code Swing/ComboBox} Open의 {@code PopupMenu}): 안쪽 여백·옵션 간격·옵션 좌우 여백. 옵션 높이는 {@link #CONTROL_SMALL}. */
    public static final int DROPDOWN_PADDING = 6;
    public static final int DROPDOWN_OPTION_GAP = 2;
    public static final int DROPDOWN_OPTION_PADDING_X = 10;
    /** 옵션이 많을 때 팝업 최대 높이(옵션 약 10개). */
    public static final int DROPDOWN_MAX_HEIGHT = 360;

    /** 스크롤바 두께와 썸 안쪽 여백(Figma 스펙 없음 — 화살표 없는 얇은 알약 썸). */
    public static final int SCROLLBAR = 10;
    public static final int SCROLLBAR_INSET = 2;

    /** Figma 1440×920 콘텐츠에 운영체제 창 테두리와 제목 표시줄 높이를 더한다. */
    public static final Dimension WINDOW_PREFERRED = new Dimension(1440, 960);
    public static final Dimension WINDOW_MINIMUM = new Dimension(1024, 680);

    private AppMetrics() {
    }
}
