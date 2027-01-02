# MyBrowser 2.5beta5（预览版）

[![下载 APK](https://img.shields.io/badge/⬇_直接下载-MyBrowser--preview.apk-2f81f7?style=for-the-badge&logo=android)](https://github.com/shenghaile-bit/MyBrowser/releases/latest/download/MyBrowser-preview.apk)
[![Release](https://img.shields.io/github/v/release/shenghaile-bit/MyBrowser?include_prereleases&style=for-the-badge)](https://github.com/shenghaile-bit/MyBrowser/releases)

> **📦 安装包下载**：[点此下载 MyBrowser-preview.apk](https://github.com/shenghaile-bit/MyBrowser/releases/latest/download/MyBrowser-preview.apk)（2.5beta5 / versionCode 14，debug 签名，Android 7.0+ 直接安装）
> ｜ [查看全部版本与更新说明](https://github.com/shenghaile-bit/MyBrowser/releases)

基于系统 Chrome WebView 内核的极简浏览器，界面全部使用
**[LiquidGlass for Android](https://github.com/QWEA0/Liquid-Glass-Android)**（`com.github.QWEA0:liquidglass:v2.0.11`，MIT）玻璃组件，
默认配色为**白色为主、蓝色为辅**，支持莫奈取色（默认蓝白 / 系统壁纸 / 照片底页 / 自定义图片 / 手动调色板 / 网站图标）、
可调玻璃参数、照片底页、多标签并行、私密（无痕）浏览、账户与云同步预留，并内置**地址栏式极简液态玻璃视频播放器**。

- 成品：`MyBrowser-preview.apk`（已作为 Release 附件发布，可直接下载安装到 Android 7.0+ 设备）
- 界面预览：`MyBrowser-preview.png`（10 张 2.5beta5 拼图，含播放器与播放器设置）
- 包名：`com.mybrowser`　版本：**`2.5beta5`**（versionCode 14）　minSdk 24 / targetSdk 36　WebView 内核（跟随系统 Chrome）

## 安装与运行

```bash
adb install -r MyBrowser-preview.apk
```

首次打开为内置首页（应用图标 + 搜索胶囊 + 最近搜索 / 常用网站）；在地址框输入网址或搜索词回车即可访问。
访问页只在底部浮一枚小巧的网址胶囊，单击胶囊弹出「地址与工具」面板，双击胶囊会吸附到下边框收起成一个小圆按钮，点小圆重新展开。

## 2.0 新功能

1. **双线程切换网页（多标签）**：浏览页最多同时保留 8 个标签页（`List<WebPageView> tabs` + `activeTab`），
   每个标签拥有独立 WebView 与监听器，后台标签保持运行（不再在切换 / 回首页时 `onPause()`），切回时 `onResume()` 并强制重绘；
   - 地址胶囊内新增「标签」图标（仅在多于 1 个标签时出现，单标签时右移让位）；
   - 工具箱行 2 新增「标签页」（打开标签面板）与「新标签」（新建空白标签并弹出工具面板）；
   - 工具面板「标签页」列出每个标签的标题、URL 与当前标记（`●`），点击切换、右侧 × 关闭，「＋ 新建标签页」；
   - 从首页再次搜索或点网站 / 收藏时，若已有标签正在显示真实网页，会**新建标签**保留原页面，不会把原标签顶掉；
   - 标签数达到 8 个再新开时才回收最早的非当前标签，全部关闭后回到首页。
2. **搜索记录与访问记录**：新增 `HistoryStore`，记录搜索词（最多 200 条，忽略大小写去重）与访问过的 http/https 页面
   （最多 300 条，按 URL 去重更新标题与时间）；
   - 首页「最近搜索」在搜索框内下拉展开（最多 5 条），点击直接再次搜索；
   - 工具箱里直接集成「最近浏览」单行快捷入口（最多 4 条，点击回到该页面，「全部」打开完整列表），
     工具网格中的「浏览记录」打开 `HistoryContent`，分「访问记录 / 搜索记录」两页，可点击重访、单条删除或清空；
   - 历史随账号作用域隔离，登录后跟随账号同步。
3. **下载完成后可直接跳转**：新增 `DownloadProvider`（`content://com.mybrowser.files/downloads/<文件名>`，只读、带路径穿越校验），
   下载面板与「下载完成」通知点击任意已下载文件会先弹出玻璃确认窗口（`GlassDialog`），显示文件名、大小、APK 应用名与版本或 MIME；
   - 确认后 APK 以 `application/vnd.android.package-archive`、其他文件按 MIME，通过 `ACTION_VIEW` + `FLAG_GRANT_READ_URI_PERMISSION` 交给系统安装器 / 对应应用；
   - Android 8+ 若未授予「安装未知应用」，会先跳转系统 `ACTION_MANAGE_UNKNOWN_APP_SOURCES` 授权页（已声明 `REQUEST_INSTALL_PACKAGES`）。
4. **自定义网址栏**（设置 → 自定义网址栏，`BarSettings`）：胶囊宽度（屏幕占比 45% ~ 92%，默认 62%）、
   胶囊高度（38 ~ 60 dp，默认 44 dp）、是否显示刷新按钮、地址栏自动收起方式（缩小 / 隐藏 / 关闭），返回浏览器立即生效。
5. **自定义首页**（设置 → 自定义首页，`HomeSettings`）：显示/隐藏搜索框、常用网站、最近搜索；首页标题（显示在应用图标下方，留空则只显示图标）；
   自定义主页网址（启动应用或点「主页」时直接打开，留空使用内置首页）；自定义快捷网站（最多 12 个，优先于收藏显示，可逐个删除）。
6. **网页工具箱的液态玻璃效果**：网页内打开「地址与工具」面板时，默认采样当前活动标签页 `WebPageView` 本身，
   面板玻璃直接折射真实网页，不再透出底片；「设置 → 液态玻璃 → 工具箱跟随底片」开关仍可将采样源切回背景层 `bg`。
7. **屏蔽点击焦点白框**：主题增加 `android:defaultFocusHighlightEnabled=false`（`values-v26/styles.xml` 与 `AppTheme.Base`），
   `GlassSurface` 构造器单独关闭，并在 `MainActivity` / `SettingsActivity` / `AccountActivity` 重建界面后调用 `Ui.disableFocusHighlight(root)`
   递归关闭所有子控件的默认焦点高亮。
8. **账户系统（云服务预留）**：左上角账户入口 `ic_account` 与右上角设置按钮对称，首页点按进入独立的 `AccountActivity`。
   - 不强制注册，游客可正常使用全部功能；可随时注册账号（用户名 2 ~ 24 字符、不含空格，密码 4 ~ 64 位，可选昵称）；
   - `AccountManager` 存储在 `accounts` SharedPreferences 中，密码使用「随机盐 + 用户名 + 密码」的 SHA-256 哈希，常量时间比较，不保存明文；
   - 登录后收藏、搜索记录、访问记录按账号作用域（`bookmarks_<scope>` / `history_<scope>`，`scope = "u_" + 用户名哈希`）独立存储，
     登录时自动把游客数据合并入账号并从云端拉取；退出登录回到游客数据，账号数据保留在本机；
   - 账户页显示头像、昵称、`@username`、三项统计（收藏网址 / 搜索记录 / 访问记录）、同步时间，可「立即同步到云端」；
   - 云同步通过 `CloudService` 接口（`push(scope, payload)` / `pull(scope)`）解耦，当前为 `LocalCloudService`
     （写入本机 `filesDir/cloud/<scope>.json` 模拟云端），后续替换为真实服务端实现即可。
9. **加载进度集成进地址胶囊（2.0.1）**：去掉网页顶部那条横向进度条，改为在地址胶囊内部上沿绘制一条进度曲线（`ProgressCurve`）：
   已加载部分是较粗的波浪曲线、末端带跟随曲线落点的亮点，未加载部分保留极淡的底轨；进度增长时波峰沿胶囊向前流动，
   进度为 0 或加载完成（100）时曲线隐藏；胶囊吸附成小圆、自动收起或打开面板时曲线随胶囊一起隐藏，颜色实时跟随当前主题调色板。
10. **应用图标回归上一版（2.0.2）**：应反馈不喜欢 2.0 新绘的蓝色玻璃罗盘图标，桌面图标（`android:icon` / `android:roundIcon`）与首页中央的应用图标均改回上一版的 `drawable/ic_launcher`（深色圆底 + 青绿地球），原 `drawable-nodpi/ic_app_icon.png` 已删除。
11. **工具箱可滚动修复 + 最近搜索并入搜索框（2.0.3）**：
    - 工具箱（地址与工具面板）的圆角裁剪由自定义 `dispatchDraw` + `clipPath` 改为 `clipToOutline`（`ViewOutlineProvider`），
      修复内容超出面板高度、向下滑动后底部图标与标签被错误裁掉 / 显示不全的问题；
    - 面板高度下限提高到 470dp（2.0.4 进一步调整；高分辨率屏不再被 2MP 采样公式压到约 230dp），
      工具按钮收紧为 44dp、行距缩小，常见屏幕可一屏显示全部 12 个工具、最近浏览与底栏操作；
      内容仍超高时可正常滑动，并在滚动时短暂显示细滚动条作为提示；
    - 首页底部不再常驻“最近搜索”玻璃框，改为**搜索框内的下拉建议**：聚焦搜索框且输入为空时，在搜索框下方展开最近搜索卡片
      （最多 5 条 + 清空），点击词条直接再次搜索；输入文字、失焦或软键盘收起时自动收起；「设置 → 自定义首页 → 显示最近搜索」开关仍然生效。

12. **2.0.4 体验修复与新增**：
    - **点触光感可关闭、范围收紧**：点触时的白色光感只绘制在触点周围（半径取组件短边 55%，不再铺满整块矩形），
      并裁剪到玻璃的圆角轮廓内（`GlassSurface` 用 `Path` 圆角裁剪 + `isPointInGlassShape` 触点判定），
      大 R 角 / 胶囊外不再多出一圈白色曲面；设置 → 液态玻璃 →「点触光感」可一键关闭；
    - **全局浅 / 深色统一**：`SecureWebView` 改用 `ThemedContext`，把 WebView 的 `uiMode` 固定为浏览器当前主题
      （`prefers-color-scheme` 跟随浅色 / 深色设置而非系统），同时关闭 WebView 的算法暗化 / Force Dark
      （`setAlgorithmicDarkeningAllowed(false)` / `FORCE_DARK_OFF`，主题加 `android:forceDarkAllowed=false`）；
      网页底色也随主题变化（深色用主题表面色），网站图标取色只改主题色相、不再影响深浅；
    - **关闭液态玻璃（低性能模式）**：设置 → 液态玻璃 →「开启液态玻璃」开关，或工具箱底部「关闭液态玻璃」一键切换；
      关闭后所有玻璃退化为纯色半透明圆角片（`GlassSurface.drawGlassPlate`），不再采样 / 模糊 / 折射、不做动态背景与点触光感，
      状态保存在 `theme` SharedPreferences 的 `glass_enabled`；
    - **多标签加载修复**：切标签 / 回首页 / 新开标签均不再 `onPause()` WebView，`onStart` 恢复全部标签，切回时 `onTabShown()` 恢复并重绘
      （修复「双线程切过去白屏，点刷新才加载」）；从首页再次搜索 / 点网站 / 点收藏会新开标签，原标签及其页面保留；
    - **首页箭头去圆框**：首页搜索框右侧箭头与工具箱地址栏「前往」箭头改为纯 `ImageView` 图标，不再套一圈圆形玻璃框；
    - **浏览记录**：工具箱新增「最近浏览」快捷条与「浏览记录」工具入口，访问记录默认展示；网页标题晚于加载完成返回时也会补记；
    - **首页工具箱按钮**：首页常用网站框上方右侧新增玻璃工具箱按钮（`ic_toolbox`），点击直接弹出地址与工具面板。
13. **2.0.4 文件与测试**：新增 `core/ThemedContext.java`、`drawable/ic_toolbox.xml`；单元测试增至 **43 个**（`SmokeTest` 33 个）。
14. **2.0.5 跳转网页自动收起输入法**：新增统一的 `Ui.hideKeyboard(View)`（立即收一次 + 下一帧补收一次），
    在 `MainActivity.openUrl()` / `openUrlInNewTab()` / `goHome()` / `showSheet()` / `dismissSheet()` 与 `SheetHost.dismiss()` 中调用，
    并清除当前输入焦点：首页点搜索 / 收藏 / 最近搜索 / 网站快捷方式、工具箱输入网址点「前往」回车、关闭面板或回首页时，
    软键盘与搜索建议都会自动收起，不再停留在网页上方。单元测试增至 **45 个**（`SmokeTest` 35 个，新增
    `navigatingToPage_hidesSoftKeyboardAndClearsInputFocus`、`dismissingAddressSheet_hidesSoftKeyboard`）。

15. **2.0.6 浏览器自有视频播放器（液态玻璃全胶囊）**：
    - **入口**：工具箱第 3 行新增「视频」工具，自动扫描当前网页所有 `<video>`（含 `<source>`）：
      单个视频直接打开，多个视频弹出玻璃列表选择；网页视频点击全屏时由 `SecureWebView.onShowCustomView` 接管并从当前进度继续播放；
      直接访问 / 点击 `.mp4 / .m4v / .webm / .mkv / .mov / .3gp / .ogv / .flv / .ts / .m3u8` 链接也会直接交给播放器（`VideoUrls`）。
    - **全屏播放内核**：`VideoPlayerActivity` 使用 `TextureView + MediaPlayer` 全屏沉浸播放（系统栏隐藏、刘海屏适配、音频焦点、离开暂停并保存进度），
      支持 http/https/file，自动携带 Referer、Cookie 与 User-Agent，支持 HLS（m3u8）等系统解码格式。
    - **全胶囊液态玻璃控件**：返回、设置、下载、收藏、转发、倍速、快退 / 快进 10 秒全部是 `GlassKit` 液态玻璃胶囊；
      底部**通用进度条也是胶囊形**（`CapsuleSeekBar`：胶囊轨道 + 胶囊形渐变进度 + 缓冲进度 + 可拖动圆形滑块），嵌在玻璃胶囊里；
      中央播放 / 暂停为更大的玻璃胶囊。玻璃背景采样直接取自**当前视频帧**（`PlayerBackdrop` 按控件屏幕位置从最新画面裁切，
      实时刷新、不依赖 WebView 或静态底图），所以控件会真实地模糊与折射正在播放的画面；暂停时采样最后一帧，播放时约 10fps 跟随刷新。
    - **功能**：播放 / 暂停、±10 秒快进快退、双击左右两侧快退 / 快进、长按 2 倍速、进度拖动、0.5x~2x 倍速（胶囊循环切换 + 设置面板分段）、
      循环播放、记住播放进度并按视频地址续播、双击 / 长按开关、自动横屏、画面比例（适应 / 铺满 / 16:9 / 4:3）；
      **下载**接入浏览器 `DownloadStore`（系统下载管理器，与工具箱下载列表共用）；**收藏**写入浏览器书签（按账号作用域同步）；
      **转发**拉起系统分享面板（标题 + 视频地址）；内嵌流（`blob:` / `mediaSource:`）会明确提示不支持独立播放。
    - **液态玻璃开关与浏览器设置统一**：播放器设置面板里的「开启液态玻璃」直接读写 `ThemeManager.glassEnabled()`，
      与浏览器「设置 › 液态玻璃」共用同一个 `glass_enabled` 配置；任一处关闭，播放器与浏览器所有玻璃控件（含设置面板、按钮）同时切为纯色半透明低性能模式，重新打开同样同步。
    - **文件与测试**：新增 `core/VideoUrls.java`、`core/PlayerSettings.java`、`player/VideoPlayerActivity.java`、`player/PlayerBackdrop.java`、
      `player/CapsuleSeekBar.java` 与 6 个矢量图标（`ic_play / ic_pause / ic_fast_rewind / ic_fast_forward / ic_speed / ic_video`）；
      `SecureWebView` 增加视频链接拦截、全屏接管与 `scanVideos()`，`Sheets` 增加「视频」工具与 `videoList()`；
      单元测试增至 **57 个**（`LogicTest` 9、`SmokeTest` 38、`VideoPlayerTest` 8、`PlayerShotTest` 1、`ScreenshotTest` 1）。
16. **2.0.7 稳定性、形变动画、字体阴影与流媒体播放**：
    - **减少无故卡死（稳定性）**：定位到卡顿根因是液态玻璃库的「动态背景」——`setEnableDynamicBackground(true)` 会让每个玻璃控件在每次 `draw` 末尾
      再次 `invalidate()` 自己，形成 60fps 无限重绘，并反复抓取背景（含 WebView 画面）做全屏模糊。现改为 `setEnableDynamicBackground(false)`，
      改由按需刷新：滚动（`WebPageView.refreshPillGlass()`，≥60ms 节流 + `postOnAnimation` 合并）、面板滚动（`SheetHost.refreshGlassThrottled()`）、
      播放器画面更新（VSYNC 逐帧且仅控件可见时）、主题切换与形变动画时调用 `GlassKit.invalidateGlassTree(root)`；
      该方法会跳过 `GONE` 视图与内嵌玻璃片（`isEmbedded()`），不再整棵树反复重采样。「全局实时渲染」的观感保留，但空闲时不再空转重绘。
    - **共享元素形变动画（`ui/Morph.java`）**：点击玻璃按钮（`KIND_BUTTON / KIND_PILL`）时由 `GlassSurface.dispatchTouchEvent` 记录来源按钮，
      面板 / 对话框 / 播放器设置 / 二级页面从该按钮的真实位置与圆角开始，用自定义 `ViewOutlineProvider` 把轮廓（左下右上 + 圆角半径）
      连续插值展开成完整面板（`reveal`），关闭时反向收回按钮（`conceal`），不再只是简单的弹出淡入 / 滑出；找不到来源按钮时自动回退原有滑入动画。
      `MainActivity` 打开设置 / 账户时用 `ActivityOptions.makeScaleUpAnimation(src, …)` 从按钮位置放大进入新页面。
    - **组件按压与形变**：关闭玻璃库自带的 `setEnablePressEffect`，由 `GlassSurface.animatePress()` 自己做「纵向压扁 + 回弹」
      （按下 `scaleX 0.955 / scaleY 0.90` 100ms，松手 280ms `OvershootInterpolator(1.7)` 回弹）；`GlassTabs` 指示片滑动时横向拉伸（`sin(πf)*0.12`）再回弹；
      `GlassSwitch` 滑块 280ms 回弹并画成随位移压扁的椭圆；首页最近搜索建议从搜索框下沿展开 / 压扁收回；
      `WebPageView.setDocked` 胶囊纵向压扁收窄成小圆、展开时反向弹出，`setCollapsed` 改为非等比缩放；首页快捷网站 chip、最近搜索行用 `Morph.press(view)`。
    - **字体阴影**：新增 `Ui.applyTextShadow(TextView)`，按字号自动计算投影半径与下移距离（`radius = max(1.2, size*0.14)`、`dy = max(0.6, size*0.045)`），
      深色主题 `0x99000000`、浅色主题 `0x4D000000`，强调色 / 固定白色文字用 `0x80000000`；在 `Ui.text()` 创建时、`Ui.tintTree()` 重着色时
      以及首页 `EditText` 创建时统一调用，全应用文字（含输入框、标题、按钮、列表）都有柔和阴影。
    - **流媒体播放（Media3 ExoPlayer）**：播放内核由系统 `MediaPlayer` 换成 **AndroidX Media3 ExoPlayer 1.4.1**
      （`media3-exoplayer` + `media3-exoplayer-hls` + `media3-exoplayer-dash`），支持 HLS（`.m3u8`）、DASH（`.mpd`）与普通渐进式视频；
      `VideoUrls.sourceKindFor(url, mime)` 判定类型，`DefaultHttpDataSource` 自动带 Referer / Cookie / User-Agent、允许跨协议重定向（15s 连接 / 20s 读取超时）；
      类型解析失败时自动依次回退尝试其余容器类型（最多 3 种）；出错时给出细化中文提示（HTTP 403/404、网络、明文、解码器、容器无法解析等）。
    - **网页流地址嗅探**：`SecureWebView.shouldInterceptRequest` 只观察不拦截，记录页面加载过程中出现的 `.m3u8 / .m3u / .mpd / .mp4 / .m4v / .webm / .mkv / .mov / .flv`
      地址（跳过 `.ts / .m4s` 分片，`LinkedHashMap` 去重、最多 40 条，页面切换时清空）；`VideoUrls.merge()` 把 DOM 扫描结果与嗅探结果合并去重，
      视频列表里标为「嗅探到的流」，点击直接交给 ExoPlayer 播放——解决了此前「网页内嵌 MSE 播放器只能拿到 `blob:` 地址」而无法播放流媒体的问题。
    - **文件与测试**：新增 `ui/Morph.java`；改动 `GlassSurface / GlassKit / SheetHost / GlassDialog / GlassTabs / GlassSwitch / WebPageView / HomeView / Ui /
      MainActivity / SettingsActivity / VideoPlayerActivity / VideoUrls / SecureWebView / Sheets`；单元测试增至 **63 个**
      （`LogicTest` 9、`SmokeTest` 38、`VideoPlayerTest` 14、`PlayerShotTest` 1、`ScreenshotTest` 1），新增流类型识别、嗅探合并去重、
      MIME 参数传递、字体阴影、玻璃不再持续 `invalidate()`、`Morph` 记录最近来源等用例。
17. **2.5beta 播放器仿网址栏式 UI + 全局水滴过渡**：
    - **减少胶囊堆叠，播放器改为地址栏式极简布局**：主界面只保留 4 个玻璃件——左上角**圆形液态玻璃退出按钮**、
      顶部居中的**「当前播放内容」胶囊**（与地址胶囊同款：视频图标 + 标题单行省略，宽度约屏宽 58%）、
      底部**进度胶囊**、进度胶囊右侧的**圆形液态玻璃设置按钮**；原来中央的快退 / 播放 / 快进三个大胶囊与底部一排倍速 / 下载 / 收藏 / 转发胶囊全部撤掉。
    - **进度胶囊**（高 58dp，与地址栏胶囊同一套 `GlassKit.pill` 形态与圆角）：内部上排是快退 10 秒、播放 / 暂停、快进 10 秒三个**纯图标按钮**
      （不再各自套玻璃底，和网址栏右侧刷新 / 标签图标风格一致）；「当前时间 / 总时长」文字平时隐藏，仅在拖动进度条时浮现显示当前位置；下排是**曲线进度条**。
    - **曲线进度条**（新增 `player/CurveSeekBar.java`，替代原 `CapsuleSeekBar`）：与地址胶囊加载进度曲线（`ProgressCurve`）同一视觉语言——
      波浪曲线底轨、缓冲进度、主题色渐变已播放曲线、末端跟随曲线起伏的圆形滑块（拖动时带柔光），播放中波浪相位随进度流动；整条曲线可点按 / 拖动跳转。
    - **其余功能全部集成进设置面板**：面板新增「操作」分组（下载 / 收藏 / 转发三个内嵌玻璃按钮，收藏状态实时切换为「已收藏」），
      连同倍速分段、循环播放、记住播放进度、自动横屏、双击快进快退、长按 2 倍速、画面比例、液态玻璃开关、当前视频信息与清除进度一起；
      轻提示胶囊移到最上层，在设置面板内操作也能看到反馈；设置面板从右下角设置圆钮处以水滴形变展开 / 收回。
    - **全局水滴过渡动画（`ui/Morph.java`）**：面板 / 对话框 / 播放器设置 / 二级页面的共享元素形变改为仿 iOS 的水滴过渡——
      展开时轮廓先保持圆润（圆角贴近短边一半，呈水滴 / 胶囊形）快速铺开并轻微鼓胀（1.8%），最后一段才平滑收敛成面板自身圆角并落定；
      关闭时反向，面板先圆润地缩成一颗水珠再吸回来源按钮。新增可测的 `Morph.dropletRadiusAt(...)`，缓动前快后缓、全程只改轮廓与轻微缩放，不触发布局。
    - **文件与测试**：新增 `player/CurveSeekBar.java`（删除 `player/CapsuleSeekBar.java`）；改动 `ui/Morph.java`、`player/VideoPlayerActivity.java`、
      `app/build.gradle`（versionCode 10 / 2.5beta）及版本兜底字符串；单元测试增至 **64 个**（`VideoPlayerTest` 15 个，
      覆盖地址栏式布局与设置按钮位置、曲线进度条拖动、水滴圆角收敛等）。
18. **2.5beta2 细节打磨（播放器居中 / 更通透的胶囊 / 新标签页首页 / 文字阴影开关）**：
    - **进度胶囊按钮居中**：快退 10 秒、播放 / 暂停、快进 10 秒改为整体居中于进度胶囊（`FrameLayout` 居中按钮组 + 靠右时间），
      左右内边距对称，播放按钮中轴与胶囊中轴对齐；窄屏下时间显示仍靠右不挤压按钮。
    - **调大胶囊通透率**：`GlassKit.style()` 里胶囊 / 按钮的着色基底从 `0.42 / 0.40` 降到 `0.26 / 0.25`（卡片 `0.66 → 0.60`），
      通透度系数从 `0.55` 提到 `0.62`；内嵌玻璃片自绘透明度同步降低（`0.40 + material*0.30 - clarity*0.20` → `0.26 + material*0.26 - clarity*0.22`）；
      `GlassSettings.clarity` 默认值与「恢复默认玻璃参数」由 `0.35` 提高到 `0.45`。胶囊更清透、背景折射更明显。
    - **新标签页自动显示首页**：点击工具箱「新标签」或标签面板「＋ 新建标签页」时，`MainActivity.newTabAndOpenSheet()` 新建标签后
      立即切回内置首页并隐藏空白网页视图（如配置了自定义主页则直接打开自定义主页），不再停留在 `about:blank` 空白页；地址工具箱照常弹出。
    - **文字阴影开关**：`ThemeManager` 新增持久化开关 `textShadowEnabled()` / `setTextShadow(boolean)`（默认开启，偏好键 `text_shadow`）；
      `Ui.applyTextShadow()` 关闭时清除 `setShadowLayer(0,0,0,0)`；「设置 › 外观」新增「文字阴影」开关，切换后主界面、设置、面板与播放器文字立即生效（双向切换）。
    - **文件与测试**：改动 `VideoPlayerActivity`、`GlassKit`、`GlassSurface`、`GlassSettings`、`ThemeManager`、`Ui`、`SettingsActivity`、
      `Sheets`、`MainActivity`、`app/build.gradle`（versionCode 11 / 2.5beta2）；单元测试增至 **66 个**
      （新增播放器按钮居中、文字阴影开关、新标签页显示首页用例）。
19. **2.5beta3 二级界面稳定性 + 播放器时长按需显示 + 水滴动画全局化 + 液态渲染帧率与卡顿优化**：
    - **玻璃参数变化拆分通知通道**：`ThemeManager` 新增独立的 `GlassListener`，`glassChanged()` 只通知玻璃监听者并合并到约 60Hz（16ms 窗口；主 Looper 变化时自动重置挂起标记），
      不再触发全量 `notifyListeners()`——在设置页拖动模糊 / 折射 / 通透度滑块时，不会再让设置页整页重建、也不会让后台主界面反复 `applyTheme()` 重建首页与重着色全部文字；
      `saveGlass()` 同步改为 180ms 合并落盘（单次 `Editor.apply()` 批量写入 9 个键），避免拖动时每个触摸事件都写一次 `SharedPreferences`；`ThemeManager.get()` 增加无锁快路径。
    - **液态玻璃渲染帧率与卡顿优化**：
      - **渲染路径**：`GlassKit.style()` 对所有玻璃关闭 `enableDynamicBackground` 自循环与高质量模糊；**API 33+** 打开 `setUseHardwareBlurWhenPossible(true)`，
        背景源统一改为标准 `backdropSource` 后由库的 GPU 管线（AGSL RuntimeShader 镜头 / RenderEffect 硬件模糊）完成折射与模糊；
        低版本软件回退按 `globalDownsampleFactor = 0.5` 降采样（像素量 1/4）；内嵌与外层玻璃统一 `LAYER_TYPE_NONE`，不再各自占用独立硬件层纹理。
      - **播放器帧率**：`PlayerBackdrop` 新增隐藏的整屏 `FrameLayer`（`INVISIBLE`，挂在根布局第 0 层）作为所有播放器玻璃的 `backdropSource`，删除逐控件 `customBackdropCapture` 的 CPU 位图裁切；
        抓帧分辨率降到约 1/4 宽（最长边 ≤ 288px）；帧循环由固定 120ms（约 8fps）改为 `Choreographer` VSYNC 逐帧（14ms 最小间隔，约 60fps 上限，高刷屏隔帧），
        控件隐藏 / 打开设置面板时自动停帧；设置面板内部滚动时冻结面板玻璃重采样，停止 70ms 后解冻补画一次。
      - **按帧合并与冻结**：`GlassSurface` 滚动节流由固定 150ms 改为 `postOnAnimation` 每帧最多一次，并新增 `setBackdropFrozen()`；`WebPageView.refreshPillGlass()` 去掉 60ms 下限改为按帧合并；
        `SheetHost` 与播放器面板内部滚动时 `setBackdropFrozen(true)`、停止 70ms 后解冻；`GlassSurface` 点触光感缓存 `RadialGradient` 与圆角 `Path`。
      - **其他卡顿点**：设置页 / 账户页 `rebuildAll()` 改为 `requestRebuild()` 合并到下一帧，移除 `buildContent()` 后重复的 `GlassKit.refreshTheme(root)`，
        文字阴影 / 液态玻璃开关切换不再整页重建；`Morph.trackTouch()` 命中测试改用本地坐标递归，不再对每个节点 `getLocationOnScreen()` 分配数组；
        设置页预览停止滚动 60ms 即解冻刷新（原 160ms）。
    - **内嵌与外层玻璃的硬件层清理**：`GlassKit` 对**内嵌自绘 / 纯色玻璃**（设置页开关、滑块、分段、按钮、面板内控件等几十个）统一 `setLayerType(LAYER_TYPE_NONE)`；
      外层按钮 / 胶囊 / 面板也不再独立开层，直接画入父容器的显示列表；`GlassKit.refreshGlassParams()` 让内嵌玻璃参数变化只 `invalidate()` 重绘，不再走整棵树的重新采样。
    - **二级页面专项优化**：设置页 / 账户页 / 播放器顶栏返回圆钮改为 `setForceEmbedded(true)` 内嵌自绘，避免库在滚动时通过 `OnScrollChangedListener` 反复重采样顶栏；
      设置页液态玻璃实时预览在滚动时按帧合并重绘，停止滚动后立即完整刷新；`GlassSurface.drawGlassPlate()` 顶部柔光 `LinearGradient` 按高度 / 深浅缓存；
      `Ui.applyTextShadow()` 用 `R.id.tag_shadow` 缓存最近参数，参数未变不再重复 `setShadowLayer` + `invalidate()`；
      `SheetHost` 在面板内部列表滚动时冻结面板玻璃重采样（面板固定在屏上，内部滚动无需重采）；`MainActivity.onPause()` 后后台主题 / 玻璃变化只记脏标记，回到前台再补刷新。
    - **播放器不常驻显示时长**：进度胶囊内时间文本默认 `GONE`，日常播放不再每 250ms 更新文本；仅在按住 / 拖动曲线进度条时淡入显示「当前时间 / 总时长」，松手后立即隐藏。
    - **水滴过渡动画应用到全局**：`Morph` 新增 `trackTouch(Activity, MotionEvent)` 在 `dispatchTouchEvent` 记录任意普通可点击控件为形变来源（非玻璃控件附带按压形变），
      新增统一的 `Morph.enter() / Morph.exit()` 整页缩放淡入淡出（首页 ↔ 网页、标签切换、回首页）；主界面、设置、账户、播放器各 Activity 均接入水滴缩放转场
      （新增 `res/anim/droplet_in.xml`、`droplet_out.xml`、`droplet_fade_in.xml`、`droplet_fade_out.xml`）。
    - **文件与测试**：改动 `ThemeManager`、`GlassKit`、`GlassSurface`、`SheetHost`、`WebPageView`、`Ui`、`Morph`、`MainActivity`、`SettingsActivity`、`AccountActivity`、
      `PlayerBackdrop`、`VideoPlayerActivity`、`ids.xml`、`res/anim/droplet_*.xml`、`app/build.gradle`（versionCode 12 / 2.5beta3）；单元测试增至 **73 个**
      （`VideoPlayerTest` 23 个，新增玻璃变化走独立合并通道、玻璃统一无独立硬件层并启用 GPU / 降采样、播放器玻璃采样隐藏视频帧图层、
      设置面板滚动冻结与解冻、`Morph.trackTouch` 记录普通点击来源、播放器时长仅拖动显示等用例）。

20. **2.5beta4 播放界面组件大小自定义**：
    - **设置项**：`PlayerSettings` 新增持久化比例 `uiScale()` / `setUiScale()`（0.8~1.4，默认 1.0，偏好键 `ui_scale`，越界自动夹取）；
      播放器设置面板新增「界面 › 组件大小」滑块（80% ~ 140%，步进 5%，实时显示百分比），说明文字提示统一调节顶栏、底部进度胶囊、按钮与文字。
    - **按比例重建控件**：`VideoPlayerActivity` 把控件构建拆为 `buildStatusPill()` / `buildControls()` / `buildHintPill()`，所有 dp / 字号经 `sdp()` / `ssp()` 按比例换算；
      退出圆钮、当前播放标题胶囊、进度胶囊、快进 / 播放暂停 / 快进按钮、设置圆钮、曲线进度条、时间文字、状态与轻提示胶囊及边距全部随比例缩放；
      拖动滑块时 `scheduleChromeRebuild()` 合并 60ms 只重建最后一次，设置面板位于独立子层不受影响，重建不打断滑块拖动并保留控件可见状态与提示内容。
    - **稳定性**：`ThemeManager` 的玻璃通知与写盘合并改用 `removeCallbacks + 重新投递`，去掉挂起布尔标记，避免主 Looper 被重置后通知 / 保存被永久吞掉。
    - **文件与测试**：改动 `PlayerSettings`、`VideoPlayerActivity`、`ThemeManager`、`SettingsActivity`、`MainActivity`、`app/build.gradle`（versionCode 13 / 2.5beta4）；
      单元测试增至 **75 个**（`VideoPlayerTest` 25 个，新增组件大小比例持久化与夹取、设置面板滑块缩放控件且不关闭面板用例）。

21. **2.5beta5 Q 弹水滴动画 + 流畅性优化 + 私密浏览**：
    - **仿 iOS 水滴 Q 弹切换动画**：`Morph` 新增欠阻尼弹簧缓动 `Morph.spring()`（0 → 1 约 6.8% 过冲后回落收敛）与 `Morph.enterFrom()`；
      首页 ↔ 浏览页、标签左右切换（按切换方向轻滑 + 弹簧缩放 + 淡入）、面板 / 对话框 / 二级页面转场（`res/anim/droplet_in.xml`、`droplet_out.xml`、
      `droplet_fade_in.xml`、`droplet_fade_out.xml` 改为带 overshoot 的缩放 + 淡入淡出）统一走同一条 Q 弹曲线；
      水滴运动时带轻微的横向舒展 / 纵向压缩水感形变（`dropletWobble`），形变轮廓 `dropletSwell` 增加尾声二次余震，普通控件按压回弹 `Morph.press()` 与
      `GlassSurface` 按压缩放同步加强。
    - **私密（无痕）浏览**：首页底部工具箱按钮旁新增无痕圆钮，首页顶部显示「无痕浏览中」徽标（点击即可退出）；地址与工具面板新增「无痕 / 退出无痕」入口，
      标签页面板新增「私密浏览（无痕）」按钮。进入后新建隐藏的无痕标签（地址胶囊显示无痕图标），随后从首页搜索、输入网址或新建标签都在无痕标签内打开；
      无痕标签不写入访问记录与搜索记录，首页与工具箱隐藏最近搜索 / 最近浏览；退出无痕（或关闭最后一个无痕标签）时自动关闭全部无痕标签并调用
      `PrivacyPolicy.wipeWebData()` 清除 Cookie、本地存储、缓存、表单与 WebView 历史；无痕会话期间离开应用（`onStop`）同样强制清理。
    - **继续优化流畅性**：
      - 地址胶囊滚动重采样由每帧降为每两帧一次（约 30fps），停止滚动 90ms 后补画最后一帧，滚动时背景抓取开销减半；
      - `WebPageView.updateAddress()` 缓存当前域名 / 协议 / 无痕状态 / 调色板引用，内容未变时跳过 `setText` / 图标与着色更新；
      - `HomeView.refreshSites()` / `refreshRecent()` 按内容签名缓存，从二级页返回首页时未变化不再 `removeAllViews` 重建整排控件；
      - `MainActivity.onResume()` 仅在隐私策略 / 地址栏设置实际变化时才遍历全部标签重设 WebSettings 与请求布局，新增 `PrivacyPolicy.reload()` 让设置页里的隐私开关返回后立即生效。
    - **文件与测试**：改动 `Morph`、`MainActivity`、`HomeView`、`WebPageView`、`Sheets`、`PrivacyPolicy`、`res/anim/droplet_*.xml`、`SettingsActivity`、`app/build.gradle`
      （versionCode 14 / 2.5beta5）；单元测试增至 **78 个**（`SmokeTest` 41 个、`VideoPlayerTest` 26 个，新增私密浏览入口 / 搜索不记录 / 面板隐藏历史 / 退出清理、
      关闭最后无痕标签自动退出、Q 弹弹簧曲线过冲与收敛用例），截图增至 29 张（新增无痕首页与无痕工具箱截图）。

## 1.0 已有能力

- **首页**：应用图标（沿用上一版的 `ic_launcher`；2.0 试做的蓝色罗盘图标已撤回）、搜索胶囊（最近搜索在框内下拉展开、箭头无圆框）、常用网站玻璃框、工具箱按钮、左上账户 / 右上设置按钮。
- **设置独立二级界面**（`SettingsActivity`）：外观与莫奈取色、取色方式、液态玻璃（带实时预览 + 可调模糊/折射/边缘/通透/弹性/圆角/反光风格/高光/光晕/边缘高光）、
  自定义网址栏、自定义首页、搜索（内置 + 自定义引擎）、隐私与安全、关于。
- **莫奈取色**：蓝白（默认）/ 系统壁纸 / 图片取色 / 照片底页 / 手动调色板 / 随网站图标；实时显示四色色板、来源与种子色 HEX。
- **照片底页**：直接解码原图（上限 3840、质量 96、EXIF 旋转校正、罩层调淡），不再降采样成马赛克。
- **玻璃与稳定性**：
  - 网页容器 `webBox` 单独开硬件层，胶囊采样其父级 `WebPageView`，滚动时按需重采样（≥60ms 节流），避免 Chromium 重绘导致闪屏与卡顿；
  - 所有玻璃**关闭**库的 `setEnableDynamicBackground`（会无限重绘），改由滚动 / 播放 / 主题切换 / 形变动画时通过 `GlassKit.invalidateGlassTree` 按需刷新，空闲不空转；关闭传感器高光；
  - 嵌在玻璃内部的控件自动走「内嵌玻璃片」自绘，不采样空背景、不嵌套采样；
  - 面板打开前隐藏胶囊，关闭后淡入；面板显示时统一 `Ui.tintTree` 着色；
  - 回首页时不再暂停 WebView（仅应用退到后台 `onStop` 时统一暂停、`onStart` 恢复），并用 `pageSeq` 作废旧动画回调；
    再次加载前仍确保 `onResume()`，修复「回首页后再开网站 / 点收藏无反应」与多标签白屏。
- **双击吸附**：双击胶囊吸附到下边框，只露出 46dp 小圆（带向上箭头），点击小圆恢复胶囊；新页面 / 回首页自动恢复。
- **隐私从严**：支持一键**私密（无痕）浏览**（不记录历史与搜索、退出时清除数据，首页 / 工具栏 / 标签页均有入口）、通用 UA、DNT、禁止第三方 Cookie、默认关闭 Cookie、拦截 `file:/intent:/javascript:`、取消 SSL 错误与 HTTP 认证、屏蔽 WebRTC，
  摄像头 / 麦克风 / 定位逐次询问，可选「空白授权」。
- **全局字体**：`Fonts.java` 统一接管微软雅黑（内嵌 `assets/fonts/` 优先，否则命中系统 `Microsoft YaHei`，再退回系统默认字体）。

### 关于微软雅黑字体文件

Android 系统默认不带微软雅黑，字体来源按以下顺序生效：

1. **内嵌（推荐，100% 生效）**：把 `msyh.ttf`、`msyhbd.ttf`（或 `msyh.ttc`、`msyhbd.ttc`）放进
   `app/src/main/assets/fonts/` 后重新构建，`Fonts` 会自动加载；
2. 设备系统字体列表里有 `Microsoft YaHei` 时直接命中；
3. 两者都没有时只能退回系统默认字体（Android 的字体机制限制，无法凭空显示雅黑）。

## 构建

环境：JDK 17、Android SDK（platform 36、build-tools 36.0.0）。`local.properties` 里的 `sdk.dir` 改为本机 SDK 路径。
Gradle 通过 JitPack 拉取液态玻璃库（`settings.gradle` 已配置 `https://jitpack.io`）。

```bash
./gradlew assembleDebug          # 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # 逻辑测试 + Robolectric 冒烟测试 + 界面截图（app/build/screenshots）
```

> 若环境里 `~/.gradle/init.gradle` 有语法错误导致 Gradle 启动失败，可像本仓库开发时那样用
> `GRADLE_USER_HOME=<干净目录>` 绕过（与项目本身无关）。

## 代码结构

```
app/src/main/java/
├── com/mybrowser/
│   ├── App.java                  Application 入口
│   ├── MainActivity.java         主 Activity：首页 / 浏览页、多标签调度、返回手势、面板、下载跳转、账户同步
│   ├── SettingsActivity.java     设置二级界面（含自定义网址栏 / 自定义首页）
│   ├── AccountActivity.java      账户二级界面（登录 / 注册 / 已登录与同步）
│   ├── core/                     纯逻辑与持久化（不依赖界面）
│   │   ├── SearchEngine.java       搜索模板、网址/搜索词解析、isSearchText、危险 scheme 拦截
│   │   ├── EngineStore.java        搜索引擎选择与自定义引擎持久化
│   │   ├── MonetEngine.java        纯 Java HSL 莫奈取色算法
│   │   ├── MonetPalette.java       调色板数据
│   │   ├── ThemeManager.java       主题/取色/照片/玻璃参数/工具箱跟随底片 的唯一状态源
│   │   ├── GlassSettings.java      可调玻璃参数
│   │   ├── HomeSettings.java       自定义首页（显示开关、标题、主页网址、快捷网站 12 个）
│   │   ├── BarSettings.java        自定义网址栏（宽度 %、高度 dp、刷新按钮）
│   │   ├── BookmarkStore.java      收藏（按账号作用域隔离，支持 JSON 导入导出）
│   │   ├── HistoryStore.java       访问记录 + 搜索记录（按账号作用域隔离，支持 JSON 导入导出）
│   │   ├── AccountManager.java     本地账户（盐 + SHA-256 哈希、注册/登录/登出、云同步编排）
│   │   ├── CloudService.java       云服务接口 + LocalCloudService（本机文件模拟云）
│   │   ├── DownloadStore.java      下载记录、本地文件解析、content:// 打开意图、APK 名称与版本
│   │   ├── DownloadProvider.java   ContentProvider：只读提供已下载文件
│   │   ├── ThemedContext.java      让 WebView 的深浅色跟随浏览器主题（覆盖 uiMode）
│   │   ├── VideoUrls.java          视频链接识别、网页视频扫描脚本与结果解析、下载文件名 / MIME
│   │   ├── PlayerSettings.java     播放器设置（倍速、循环、自动横屏、续播、手势、画面比例、播放位置）
│   │   ├── ImageUtils.java         解码、取色种子、保存 JPEG
│   │   └── Prefs.java              SharedPreferences 轻封装
│   ├── privacy/
│   │   └── PrivacyPolicy.java      隐私策略开关、授权记录、空白授权、清除浏览数据
│   ├── web/
│   │   └── SecureWebView.java      WebView 封装：策略下发、DNT、WebRTC 封堵脚本、SSL/认证/协议拦截、视频链接 / 全屏接管
│   ├── player/
│   │   ├── VideoPlayerActivity.java 自有视频播放器（全屏沉浸、胶囊玻璃控件、快进 / 下载 / 收藏 / 转发 / 设置面板）
│   │   ├── PlayerBackdrop.java    以隐藏视频帧图层为背景源的液态玻璃采样（整屏图层 + 实时刷新）
│   │   └── CapsuleSeekBar.java    胶囊形播放进度条（轨道 / 渐变进度 / 缓冲 / 可拖动滑块）
│   └── ui/
│       ├── Fonts.java              全局字体（微软雅黑）
│       ├── GlassSurface.java       玻璃基类（内嵌玻璃片 / 低性能平涂、圆角裁剪点触光感、关闭焦点高亮）
│       ├── GlassButton.java        玻璃按钮
│       ├── GlassSlider.java        自绘滑块
│       ├── GlassSwitch.java        自绘开关
│       ├── GlassTabs.java          自绘分段选择
│       ├── GlassKit.java           玻璃工厂 + 参数映射 + 主题刷新 + backdrop 绑定
│       ├── BackgroundLayer.java    全屏背景层（莫奈纯色 / 照片底页）
│       ├── SheetBackdrop.java      工具箱面板的独立主题磨砂玻璃底
│       ├── HomeView.java           首页（应用图标、账户/设置/工具箱按钮、搜索胶囊、最近搜索、常用网站）
│       ├── WebPageView.java        访问页（全屏网页 + 网址胶囊 + 标签切换图标 + 双击吸附 + 滚动收起）
│       ├── ProgressCurve.java      地址胶囊内部的波浪形加载进度曲线
│       ├── SheetHost.java          底部弹层宿主
│       ├── Sheets.java             面板内容：地址与工具 / 标签页 / 收藏 / 搜索引擎 等
│       ├── HistoryContent.java     浏览记录面板（访问记录 / 搜索记录）
│       ├── DownloadsContent.java   下载管理面板
│       ├── GlassDialog.java        居中玻璃对话框
│       └── Ui.java                 尺寸、文字、图标、着色、焦点高亮屏蔽
```

### 关键设计

1. **状态集中**：`ThemeManager` 持有调色板、深浅色、照片、玻璃参数；修改后 `MainActivity.applyTheme()` 调用 `GlassKit.refreshTheme(root)`
   就地刷新界面。`HomeSettings` / `BarSettings` 每次回到首页或浏览页时重新加载并应用（`refreshHome()` / `applyBarSettings()`）。
2. **数据按账号作用域隔离**：`AccountManager.scope()` 为游客返回 `""`、登录用户返回 `"u_" + Integer.toHexString(username.hashCode())`；
   `BookmarkStore` / `HistoryStore` 以此拼接 SharedPreferences 名。`MainActivity.syncAccountAndStores()` 在 `onResume` 检测作用域变化：
   切到账号时合并游客数据并 `pullCloud`，切回游客时恢复游客数据。`CloudService` 只定义 `push/pull`，云端实现可整体替换。
3. **多标签模型**：`tabs` 列表按创建顺序保存 `WebPageView`，`activeTab` 指向当前可见页；`webPage` 始终等于当前活动页（兼容 1.0 代码与增量方法）。
   每个标签通过 `newWebListener(new WebPageView[]{page})` 绑定独立监听器，仅活动标签触发授权、下载确认、站点取色与提示。
   切标签 / 回首页不再暂停 WebView，`onTabShown()` 负责 `onResume + invalidate`；从首页调用 `openUrl()` 时若当前标签已有真实网页则转交 `openUrlInNewTab()`，
   `openUrlInNewTab` 达到 8 个上限时才回收最早的非当前标签。
4. **玻璃采样源**：`under（BackgroundLayer + SheetBackdrop + HomeView / WebPageView）→ overlay（面板、对话框）`。
   - 首页 / 设置页 / 账户页采样背景层 `bg`；
   - 访问页胶囊采样 `WebPageView`（`webBox` 开硬件层隔离 Chromium）；
   - 网页工具箱默认采样当前活动 `webPage`（真实网页液态玻璃），「工具箱跟随底片」开启时采样 `bg`，无页面时兜底 `SheetBackdrop`；
   - 首页面板与对话框采样 `under`；嵌入玻璃内的控件自绘「内嵌玻璃片」。
5. **隐私默认从严**：无痕访问、通用 UA、DNT、禁止第三方 Cookie、默认关闭 Cookie、拦截危险协议、取消 SSL 错误与 HTTP 认证、屏蔽 WebRTC。

## 常见二次开发入口

| 需求 | 位置 |
| --- | --- |
| 新增内置搜索引擎 | `SearchEngine.java` 枚举 + `EngineStore.all()` |
| 地址栏工具面板加一个按钮 | `Sheets.address()`，调用 `MainActivity` 上的公开方法 |
| 标签页数量上限 | `MainActivity.MAX_TABS` |
| 最近搜索建议（搜索框下拉） | `HomeView.refreshRecent()` / `updateSuggestVisibility()` |
| 工具箱最近浏览 / 液态玻璃开关 | `Sheets.address()` 内的 `recentVisits` 行与底栏 `foot` |
| 点触光感范围 / 关闭 | `GlassSurface.isPointInGlassShape()` / `isTouchGlowEnabled()`、`GlassSettings.glint` |
| 关闭液态玻璃（低性能模式） | `ThemeManager.setGlassEnabled()`、`GlassKit.styleFlat()`、`GlassSurface.drawGlassPlate(..., true)` |
| WebView 深浅色跟随浏览器 | `ThemedContext`、`SecureWebView` 的 `setAlgorithmicDarkeningAllowed(false)` |
| 面板滚动与圆角裁剪 | `SheetHost.MaxScroll`（`clipToOutline` + `MaxScroll.maxHeight`，下限 470dp） |
| 设置页加一项 | `SettingsActivity.buildContent()`；需要持久化的参数加到 `HomeSettings` / `BarSettings` / `ThemeManager` |
| 接入真实云端 | 实现 `CloudService` 并在 `AccountManager` 中替换 `LocalCloudService`（`syncNow` / `pullCloud` 已按 `scope` 读写） |
| 下载跳转行为调整 | `DownloadStore.openIntent()`、`MainActivity.launchDownload()`、`DownloadProvider` |
| 权限类型扩充 | `PrivacyPolicy.TYPE_*` 常量 + `typeOfWebResource()` + `MainActivity.askWebPermission()` |
| 网页内新隐私注入 | `SecureWebView.injectPrivacyScripts()` |
| 视频播放器入口 / 页面视频列表 | `MainActivity.openVideoPlayer()`、`Sheets.videoList()`、`SecureWebView.scanVideos()` / `sniffedUrls()` |
| 流类型判定 / 嗅探合并 | `VideoUrls.sourceKindFor(url, mime)`、`VideoUrls.sniffable(url)`、`VideoUrls.merge(...)` |
| 共享元素形变动画（水滴 Q 弹过渡） | `Morph.reveal / conceal / enter / enterFrom / exit / press / trackTouch / recentSource`、`Morph.spring()`、`Morph.dropletRadiusAt(...)`、`res/anim/droplet_*.xml` |
| 私密（无痕）浏览 | `MainActivity.enterPrivateMode()` / `exitPrivateMode()` / `togglePrivateMode()`、`WebPageView.setPrivate()`、`PrivacyPolicy.wipeWebData()` |
| 播放器进度胶囊 / 曲线进度条 / 设置圆钮 | `VideoPlayerActivity.buildUi()`（`progressPill`、`CurveSeekBar`、`settingsButton`）、`player/CurveSeekBar.java` |
| 文字阴影 / 文字阴影开关 | `Ui.applyTextShadow(TextView)`、`ThemeManager.textShadowEnabled()` / `setTextShadow(boolean)` |
| 玻璃按需刷新 | `GlassKit.invalidateGlassTree(View)`、`SheetHost.refreshGlassThrottled()`、`WebPageView.refreshPillGlass()` |
| 视频链接拦截与全屏接管 | `VideoUrls.looksLikeVideo()`、`SecureWebView.handleUrl()` / `onShowCustomView()` |
| 播放器画面比例 / 手势 / 倍速 | `PlayerBackdrop.displayRect()`、`VideoPlayerActivity.setupGestures()` / `setSpeed()` |
| 播放器玻璃背景采样 | `PlayerBackdrop.bind()` / `FrameLayer`（隐藏整屏视频帧图层作 backdropSource，VSYNC 逐帧刷新） |
| 播放器下载 / 收藏 / 转发 | `VideoPlayerActivity.downloadVideo()` / `toggleBookmark()` / `shareVideo()` |
| 播放界面组件大小自定义 | `PlayerSettings.uiScale()`、`VideoPlayerActivity.buildControls()` / `rebuildChrome()` |

## 测试说明

- 当前共 **78 个单元测试**：`LogicTest` 9 个（纯 Java 逻辑）、`SmokeTest` 41 个（Robolectric 启动主界面 / 设置与账户入口 / 蓝白默认配色 /
  取色来源切换 / 首页应用图标、工具箱按钮与常用网站 / 搜索箭头无圆框 / 地址胶囊尺寸与双击吸附 / 面板与对话框 / 回首页后再打开网站且保留旧标签 /
  跳转网页与关闭工具箱自动收起软键盘 /
  工具箱采样当前网页且可切换跟随底片 / 工具箱最近浏览与高度 / 多标签新建·切换·关闭且不暂停 WebView / 加载进度曲线位于胶囊内部 /
  最近搜索在搜索框内展开与收起 / 工具点触光感圆角裁剪与关闭 / 关闭液态玻璃低性能模式 / 网站取色不改变深浅模式 / WebView 主题化 Context /
  历史与搜索记录 / 下载 content:// 打开意图与跳转对话框 / 账户注册登录·作用域隔离·云同步 / 自定义首页与网址栏 / 设置页新分区 /
  视频链接与工具箱视频入口 / 页面视频列表 / 新建标签页直接显示首页而非空白页 / 私密浏览入口·搜索不记录·面板隐藏历史·退出清理与关闭最后无痕标签自动退出）、
  `VideoPlayerTest` 26 个（视频地址识别与扫描 JSON 解析 / 地址栏式极简布局（退出圆钮、当前播放胶囊、进度胶囊内快退·播放·快进居中于胶囊、时间默认隐藏仅拖动显示、曲线进度条、设置圆钮位置） /
  播放暂停·快退快进·设置内倍速分段·曲线进度条拖动 / 设置面板内下载·收藏·转发 / 液态玻璃开关与浏览器设置统一 / 单击显隐控件与双击快进 / 播放器设置持久化 /
  流类型识别（HLS / DASH / 渐进式）与可嗅探后缀 / 嗅探结果合并去重 / 播放意图携带 MIME / 文字阴影 / 文字阴影开关关闭与恢复 /
  玻璃控件不再持续 `invalidate()` / 水滴过渡圆角收敛 / `Morph` 记录最近点击来源并用于形变过渡 /
  玻璃变化走独立合并通道 / 内嵌玻璃不占独立硬件层 / 玻璃统一无独立硬件层且启用 GPU 与 0.5 降采样 / 播放器玻璃采样隐藏视频帧图层 / 设置面板滚动冻结与解冻 / 组件大小比例持久化与夹取 / 设置面板滑块缩放控件且不关闭面板 / `Morph.trackTouch` 记录普通可点击控件来源 / Q 弹弹簧曲线过冲与收敛）、
  `PlayerShotTest` 1 个（演示画面下生成播放器与播放器设置截图）、
  `ScreenshotTest` 1 个（生成 29 张界面截图到 `app/build/screenshots`）。
- Robolectric（JVM）里无法加载真机 `.so`，`GlassKit.setBlurOverrideForTesting(BlurMethod.BOX_BLUR)` 会让模糊/色差走纯 Java 管线；
  截图仅用于看配色与布局，玻璃的折射、色散、真实模糊需真机查看。
- 真机上没有原生库的设备（如 x86 模拟器）自动退回纯 Java 模糊与色差，不崩溃。

## 已知限制（2.0 预览版）

- 多标签上限 8 个（`MAX_TABS`），标签列表的标题依赖页面标题，Robolectric 截图里 ShadowWebView 不加载网页所以显示为 URL。
- 账户与云同步目前为**本机模拟云**（`LocalCloudService`），跨设备同步需替换为真实服务端；密码仅做本地加盐哈希，尚无找回密码流程。
- 「自定义首页」支持自定义主页网址；访问该网址时浏览器会照常加载它（与内置首页的显示开关互不冲突）。
- 网站自身设计的深色页面（例如深色主题站点）不会被强制改成浅色；这里只保证浏览器界面、WebView 默认底色与
  `prefers-color-scheme` 跟随全局浅 / 深色设置，并关闭内核自动暗化。
- 只使用系统 WebView（Chrome 内核），不内置内核；不支持扩展、网页上传文件（会被拒绝并提示）、密码管理。
- 没有服务端代理，**无法隐藏公网 IP**；应用内已做到减少可被指纹化的信息、阻止跨站跟踪与 WebRTC 泄漏公网 IP。
- 受 Android WebView 共享 Cookie / 本地存储机制限制，私密浏览退出时清理的是同一 WebView 配置下的全部 Cookie 与本地存储（包括后台保留的普通标签），而不是完全独立的内核进程。
- 下载通过系统 `DownloadManager` 保存到应用外部文件目录，卸载应用时一并删除。
- 本地渲染截图由 Robolectric 生成，WebView 区域在截图中为空白或灰色，真机正常显示网页。
- 视频播放器内核为 **Media3 ExoPlayer 1.4.1**：支持普通 http(s) 渐进式视频、HLS（`.m3u8`）与 DASH（`.mpd`），自动携带 Referer / Cookie / User-Agent，
  类型解析失败会自动回退尝试其他容器；仍以 `blob:` / `mediaSource:` 形式存在、且页面上没有出现真实流地址的网页内嵌流（MSE）
  无法脱离网页内核，会提示不可独立播放（若页面在加载时请求了 `.m3u8 / .mpd / .mp4` 等真实地址，可从视频列表的「嗅探到的流」直接播放）；
  下载 m3u8 / mpd 时系统下载管理器只会保存播放列表文件本身。
- 播放器玻璃通过隐藏的整屏视频帧图层采样画面：API 33+ 走库的 GPU 渲染管线（AGSL 镜头 / 硬件模糊），低版本回退到 0.5 降采样的软件管线；
  帧循环挂在 `Choreographer` 的 VSYNC 上（约 60fps 上限），控件隐藏 / 打开设置面板时停帧，空闲时不再持续重绘；
  对性能敏感的机器仍可在播放器设置或浏览器设置里关闭液态玻璃。
