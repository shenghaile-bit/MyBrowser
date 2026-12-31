package com.mybrowser;

import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.example.liquidglass.BlurMethod;
import com.mybrowser.player.VideoPlayerActivity;
import com.mybrowser.ui.GlassKit;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

/** 播放器界面截图（演示画面）：输出到 app/build/screenshots。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlayerShotTest {

    private static View root(VideoPlayerActivity a) {
        ViewGroup content = a.findViewById(android.R.id.content);
        return content.getChildAt(0);
    }

    private static void settle(VideoPlayerActivity a) {
        View root = root(a);
        int w = a.getResources().getDisplayMetrics().widthPixels;
        int h = a.getResources().getDisplayMetrics().heightPixels;
        for (int i = 0; i < 4; i++) {
            int ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY);
            int hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY);
            root.measure(ws, hs);
            root.layout(0, 0, w, h);
            root.getViewTreeObserver().dispatchOnPreDraw();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120));
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
    }

    private static void shot(VideoPlayerActivity a, String name) {
        try {
            settle(a);
            View root = root(a);
            Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            root.draw(canvas);
            File dir = new File("build/screenshots");
            dir.mkdirs();
            File f = new File(dir, name + ".png");
            try (FileOutputStream fos = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            System.out.println("SHOT_SAVED " + f.getAbsolutePath() + " " + bmp.getWidth() + "x" + bmp.getHeight());
            bmp.recycle();
        } catch (Throwable t) {
            System.out.println("SHOT_FAILED " + name + " : " + t);
            t.printStackTrace(System.out);
        }
    }

    private static <T extends View> T findByDesc(View root, String desc) {
        CharSequence cd = root.getContentDescription();
        if (cd != null && desc.contentEquals(cd)) return (T) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                T r = findByDesc(g.getChildAt(i), desc);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static View findText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findText(g.getChildAt(i), text);
                if (r != null) return r;
            }
        }
        return null;
    }

    @Test
    public void capture_player() {
        GlassKit.setBlurOverrideForTesting(BlurMethod.BOX_BLUR);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.putExtra(VideoPlayerActivity.EXTRA_DEMO, true);
        i.putExtra(VideoPlayerActivity.EXTRA_URL, "https://example.com/video/demo.mp4");
        i.putExtra(VideoPlayerActivity.EXTRA_TITLE, "演示视频：暮色海面");
        new com.mybrowser.core.PlayerSettings(org.robolectric.RuntimeEnvironment.getApplication()).setScaleMode(1);
        ActivityController<VideoPlayerActivity> c = Robolectric.buildActivity(VideoPlayerActivity.class, i);
        VideoPlayerActivity act = c.setup().get();
        shot(act, "30_player");


        View settings = findByDesc(root(act), "设置");
        System.out.println("settings btn = " + settings);
        if (settings != null) {
            settings.performClick();
            settle(act);
            shot(act, "31_player_settings");
        }
    }
}
