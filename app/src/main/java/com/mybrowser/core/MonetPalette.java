package com.mybrowser.core;

/**
 * 一套由单个“种子色”推导出的莫奈（Material You 风格）调色板。
 * 纯数据对象，不依赖 Android，便于单元测试与复用。
 */
public final class MonetPalette {

    public int seed;
    public boolean dark;

    public int primary, onPrimary, primaryContainer, onPrimaryContainer;
    public int secondary, onSecondary, tertiary, onTertiary;
    public int surface, surfaceVariant, onSurface, onSurfaceVariant, outline;
    public int danger, scrim;

    /** 莫奈风格壁纸：三段底色 + 三团径向光晕（ARGB） */
    public int bgTop, bgMid, bgBottom;
    public int glowA, glowB, glowC;
}
