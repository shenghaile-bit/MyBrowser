package com.mybrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.SearchEngine;

import org.junit.Test;

/** 纯 Java 逻辑测试：莫奈取色与输入解析，不依赖 Android 运行时。 */
public class LogicTest {

    @Test
    public void hsl_roundTripRed() {
        int red = MonetEngine.hsl(0, 1f, 0.5f);
        assertEquals(0xFFFF0000, red);
        float[] hsl = MonetEngine.toHsl(0xFFFF0000);
        assertEquals(0f, hsl[0], 0.01f);
        assertEquals(1f, hsl[1], 0.01f);
        assertEquals(0.5f, hsl[2], 0.01f);
    }

    @Test
    public void palette_darkAndLightAreOpaqueAndDistinct() {
        MonetPalette light = MonetEngine.palette(0xFF5FD3C4, false);
        MonetPalette dark = MonetEngine.palette(0xFF5FD3C4, true);
        assertEquals(0xFF, light.primary >>> 24);
        assertEquals(0xFF, dark.primary >>> 24);
        assertTrue("浅色主题主色应比深色主题深", brightness(light.primary) < brightness(dark.primary));
        assertTrue("浅色主题文字应较深", brightness(light.onSurface) < brightness(light.surface));
        assertTrue("深色主题文字应较浅", brightness(dark.onSurface) > brightness(dark.surface));
        assertNotNull(light.bgTop);
        // 背景光晕必须带透明度
        assertTrue((light.glowA >>> 24) > 0 && (light.glowA >>> 24) < 255);
    }

    @Test
    public void seedFromPixels_picksDominantColor() {
        int[] px = new int[400];
        for (int i = 0; i < px.length; i++) {
            px[i] = i < 300 ? 0xFFE23B3B : 0xFF808080; // 3/4 红 + 1/4 灰
        }
        int seed = MonetEngine.seedFromPixels(px);
        float[] hsl = MonetEngine.toHsl(seed);
        boolean reddish = hsl[0] < 20f || hsl[0] > 340f;
        assertTrue("应从红色像素提取到红色系种子，实际 hue=" + hsl[0], reddish);
        assertTrue(hsl[1] >= 0.45f);
    }

    @Test
    public void seedFromPixels_grayscaleFallsBackToDefault() {
        int[] px = new int[] {0xFF808080, 0xFF202020, 0xFFF0F0F0};
        assertEquals(MonetEngine.DEFAULT_SEED, MonetEngine.seedFromPixels(px));
    }

    @Test
    public void resolve_urlAndSearch() {
        SearchEngine g = SearchEngine.GOOGLE;
        assertEquals("https://example.com", SearchEngine.resolve("example.com", g));
        assertEquals("https://example.com/a/b?c=1", SearchEngine.resolve("example.com/a/b?c=1", g));
        assertEquals("http://localhost:8080", SearchEngine.resolve("localhost:8080", g));
        assertEquals("https://192.168.1.1", SearchEngine.resolve("192.168.1.1", g));
        assertEquals("https://dup.com", SearchEngine.resolve("https://dup.com", g));
        assertEquals("http://plain.com", SearchEngine.resolve("http://plain.com", g));
        assertEquals("about:blank", SearchEngine.resolve("about:blank", g));
    }

    @Test
    public void resolve_blocksDangerousSchemes() {
        assertNull(SearchEngine.resolve("javascript:alert(1)", SearchEngine.GOOGLE));
        assertNull(SearchEngine.resolve("file:///etc/passwd", SearchEngine.GOOGLE));
        assertNull(SearchEngine.resolve("intent://x#Intent;end", SearchEngine.GOOGLE));
        assertNull(SearchEngine.resolve("data:text/html,hi", SearchEngine.GOOGLE));
        assertNull(SearchEngine.resolve("  ", SearchEngine.GOOGLE));
        assertNull(SearchEngine.resolve(null, SearchEngine.GOOGLE));
    }

    @Test
    public void resolve_plainWordsGoToSearch() {
        String url = SearchEngine.resolve("hello world", SearchEngine.GOOGLE);
        assertTrue(url, url.startsWith("https://www.google.com/search?q=hello+world"));
        String bing = SearchEngine.resolve("3.14", SearchEngine.BING);
        assertTrue(bing, bing.startsWith("https://www.bing.com/search?q=3.14"));
        String baidu = SearchEngine.resolve("天气预报", SearchEngine.BAIDU);
        assertTrue(baidu, baidu.startsWith("https://www.baidu.com/s?wd="));
    }

    @Test
    public void customEngineTemplate() {
        SearchEngine custom = new SearchEngine("custom", "自定义", "https://search.example.org/?query=%s", "自");
        assertEquals("https://search.example.org/?query=%E6%B5%8B%E8%AF%95", custom.searchUrl("测试"));
    }

    @Test
    public void withAlpha_setsAlphaByte() {
        int c = MonetEngine.withAlpha(0xFF112233, 0.5f);
        assertEquals(0x80, c >>> 24);
        assertEquals(0x112233, c & 0xFFFFFF);
    }

    private static int brightness(int c) {
        return ((c >> 16) & 0xFF) * 3 + ((c >> 8) & 0xFF) * 6 + (c & 0xFF) * 1;
    }
}
