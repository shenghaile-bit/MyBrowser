package com.mybrowser.web;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Message;
import android.view.View;
import android.webkit.ClientCertRequest;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.mybrowser.core.ThemedContext;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.privacy.PrivacyPolicy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 基于系统 Chrome 内核（Android System WebView）的安全 WebView：
 * - 所有隐私开关来自 PrivacyPolicy，可在运行时重新应用
 * - 非 http(s) 协议一律拦截；SSL 错误直接取消；HTTP 认证取消
 * - 摄像头 / 麦克风 / 定位授权全部交给宿主弹窗询问
 * - 页面开始加载时注入脚本屏蔽 WebRTC，防止真实 IP 泄露
 */
public class SecureWebView extends WebView {

    public interface Listener {
        void onPageStarted(String url);

        void onPageFinished(String url, String title);

        void onTitle(String title);

        void onProgress(int progress);

        void onFavicon(Bitmap icon);

        /** 网页请求摄像头 / 麦克风等权限，由宿主询问用户后调用 request.grant / deny。 */
        void onPermissionRequest(PermissionRequest request);

        /** 网页请求定位，由宿主询问用户后调用 callback.invoke。 */
        void onGeoRequest(String origin, GeolocationPermissions.Callback callback);

        void onDownload(String url, String userAgent, String contentDisposition, String mime, String contentLength);

        void onLoadError(String url, String description);

        void onSslError(String url, String description);

        /** 被拦截的操作提示（非网页协议、身份认证请求等） */
        void onBlocked(String detail);

        /** 渲染进程崩溃，宿主需要重建 WebView。 */
        void onRendererGone();

        /** 用户点开了明确的视频链接（.mp4 / .m3u8 等），交给浏览器自有播放器。 */
        void onVideoRequest(String url);

        /** 网页视频请求全屏播放：由自有播放器接管（url / 标题 / 网页内播放到的位置）。 */
        void onVideoFullscreen(String url, String title, long positionMs);
    }

    private static final int MAX_SNIFFED = 40;

    private final PrivacyPolicy policy;
    private final Listener listener;
    private final LinkedHashMap<String, Boolean> sniffed = new LinkedHashMap<>();
    private String lastTitle = "";

    public SecureWebView(Context c, PrivacyPolicy policy, Listener listener) {
        // WebView 内部按 Context 的 uiMode 决定 prefers-color-scheme，这里让它跟随浏览器主题而非系统深色模式
        super(ThemedContext.wrap(c));
        this.policy = policy;
        this.listener = listener;
        init();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void init() {
        setBackgroundColor(0xFFFFFFFF);
        setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebView.setWebContentsDebuggingEnabled(false);
        applyPolicy();

        setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl() == null ? null : request.getUrl().toString());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                lastTitle = "";
                clearSniffed();
                listener.onPageStarted(url);
                injectPrivacyScripts();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                // 只观察、不拦截：网页播放器（包括 MSE / hls.js / dash.js）实际发出的 m3u8 / mpd / mp4 请求
                // 会被记录下来，供「页面视频」列表直接交给自有播放器。请求照常放行。
                try {
                    if (request != null && request.getUrl() != null) {
                        String u = request.getUrl().toString();
                        if (VideoUrls.sniffable(u)) recordSniffed(u);
                    }
                } catch (Throwable ignored) {
                }
                return null;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                listener.onPageFinished(url, lastTitle);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    listener.onLoadError(String.valueOf(request.getUrl()), String.valueOf(error.getDescription()));
                }
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                // 旧系统（API < 23）只回调这个版本
                if (Build.VERSION.SDK_INT < 23) listener.onLoadError(failingUrl, description);
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                listener.onSslError(error == null ? "" : error.getUrl(), "证书校验失败，已阻止访问");
            }

            @Override
            public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host, String realm) {
                handler.cancel();
                listener.onBlocked("已拦截来自 " + host + " 的身份认证请求");
            }

            @Override
            public void onReceivedClientCertRequest(WebView view, ClientCertRequest request) {
                request.cancel();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                listener.onRendererGone();
                return true;
            }
        });

        setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                listener.onProgress(newProgress);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                lastTitle = title == null ? "" : title;
                listener.onTitle(lastTitle);
            }

            @Override
            public void onReceivedIcon(WebView view, Bitmap icon) {
                if (icon != null) listener.onFavicon(icon);
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                // 不调用 super（默认会直接拒绝或自动处理），交给宿主弹窗询问
                post(() -> listener.onPermissionRequest(request));
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                listener.onGeoRequest(origin, callback);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> filePathCallback,
                                             FileChooserParams params) {
                listener.onBlocked("预览版暂不支持网页上传文件");
                return false;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                return false;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                // 网页视频点全屏：先退出网页自己的全屏回调，再由自有播放器接管当前视频与进度
                if (callback != null) {
                    try {
                        callback.onCustomViewHidden();
                    } catch (Throwable ignored) {
                    }
                }
                evaluateJavascript(VideoUrls.JS_ACTIVE, value -> {
                    VideoUrls.Video v = VideoUrls.parseSingle(value);
                    if (v != null) {
                        listener.onVideoFullscreen(v.src,
                                v.title == null || v.title.isEmpty() ? lastTitle : v.title, v.currentMs);
                    }
                });
            }
        });

        setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimetype, long contentLength) {
                listener.onDownload(url, userAgent, contentDisposition, mimetype,
                        contentLength < 0 ? "" : String.valueOf(contentLength));
            }
        });
    }

    /** 按当前隐私策略重新配置 WebView（设置面板改动后调用）。 */
    @SuppressLint("SetJavaScriptEnabled")
    public void applyPolicy() {
        WebSettings s = getSettings();
        s.setJavaScriptEnabled(policy.javascript);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(false);
        // 打开定位开关但通过 onGeolocationPermissionsShowPrompt 逐次授权，默认拒绝
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.setSafeBrowsingEnabled(true);
        }
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setTextZoom(100);
        s.setDefaultTextEncodingName("utf-8");
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        try {
            s.setSaveFormData(false);
        } catch (Throwable ignored) {
        }
        // 关闭 WebView 的自动深色 / 算法暗化：网页保持自身原始配色，深浅色统一由浏览器主题控制，
        // 避免进入某些网址后网页被系统或内核自动渲染成深色
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                s.setAlgorithmicDarkeningAllowed(false);
            } else if (Build.VERSION.SDK_INT >= 29) {
                //noinspection deprecation
                s.setForceDark(WebSettings.FORCE_DARK_OFF);
            }
        } catch (Throwable ignored) {
        }

        if (policy.genericUa) {
            s.setUserAgentString(PrivacyPolicy.genericUserAgent(s.getUserAgentString()));
        } else {
            s.setUserAgentString(null); // null = 恢复系统默认 UA
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(policy.allowCookie);
        cm.setAcceptThirdPartyCookies(this, false);
    }

    /** 加载网址，附带 DNT 请求头。 */
    public void load(String url) {
        Map<String, String> headers = new HashMap<>();
        if (policy.dnt) headers.put("DNT", "1");
        loadUrl(url, headers);
    }

    /** 返回当前正在显示的标题（可能为空）。 */
    public String pageTitle() {
        return lastTitle;
    }

    /** 扫描当前页面里的所有 video 元素，回调 evaluateJavascript 的原始 JSON 结果。 */
    public void scanVideos(ValueCallback<String> callback) {
        evaluateJavascript(VideoUrls.JS_SCAN, callback);
    }

    /** 当前页面嗅探到的真实媒体地址（按出现顺序、已去重）。 */
    public List<String> sniffedUrls() {
        synchronized (sniffed) {
            return new ArrayList<>(sniffed.keySet());
        }
    }

    /** 当前页面嗅探到的真实媒体地址，包装成播放器可用的视频条目。 */
    public List<VideoUrls.Video> sniffedVideos() {
        List<VideoUrls.Video> out = new ArrayList<>();
        List<String> urls = sniffedUrls();
        for (String u : urls) {
            VideoUrls.Video v = new VideoUrls.Video();
            v.src = u;
            v.title = lastTitle;
            v.mime = VideoUrls.mimeOf(u);
            v.sniffed = true;
            out.add(v);
        }
        return out;
    }

    public void clearSniffed() {
        synchronized (sniffed) {
            sniffed.clear();
        }
    }

    /** 记录一条嗅探结果；重复地址只保留一次，超出上限时丢弃最早的。 */
    private void recordSniffed(String url) {
        synchronized (sniffed) {
            if (sniffed.containsKey(url)) return;
            sniffed.put(url, Boolean.TRUE);
            while (sniffed.size() > MAX_SNIFFED) {
                String first = sniffed.keySet().iterator().next();
                sniffed.remove(first);
            }
        }
    }

    private boolean handleUrl(String url) {
        if (url == null) return true;
        String scheme;
        try {
            scheme = Uri.parse(url).getScheme();
        } catch (Exception e) {
            return true;
        }
        if (scheme == null) return true;
        String s = scheme.toLowerCase(Locale.ROOT);
        if (s.equals("http") || s.equals("https") || s.equals("about")) {
            // 直接点开视频文件链接（.mp4 / .m3u8 / .webm 等）：不在 WebView 里展示黑屏，交给自有播放器
            if (!s.equals("about") && VideoUrls.looksLikeVideo(url) && VideoUrls.isPlayable(url)) {
                listener.onVideoRequest(url);
                return true;
            }
            return false;
        }
        listener.onBlocked("已拦截非网页协议：" + s);
        return true;
    }

    /** 注入脚本：封堵 WebRTC 相关对象，避免通过候选地址泄露真实 IP。 */
    private void injectPrivacyScripts() {
        if (!policy.blockWebRtc) return;
        String js = "(function(){try{"
                + "var names=['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','webkitRTCDataChannel','RTCIceCandidate'];"
                + "for(var i=0;i<names.length;i++){try{Object.defineProperty(window,names[i],{value:undefined,writable:false,configurable:false});}catch(e){try{window[names[i]]=undefined;}catch(x){}}}"
                + "}catch(e){}})();";
        evaluateJavascript(js, null);
    }
}
