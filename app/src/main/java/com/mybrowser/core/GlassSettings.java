package com.mybrowser.core;

/**
 * 可调的液态玻璃参数（映射到 LiquidGlassView 的模糊 / 折射 / 厚度 / 通透度 / 色散 / 按压弹性等属性），
 * 由 ThemeManager 持久化并下发给所有玻璃组件。
 */
public final class GlassSettings {

    /** 模糊强度：0 = 清透薄玻璃，1 = 浓厚磨砂 */
    public float material = 0.45f;
    /** 折射强度，约 0 ~ 1.5 */
    public float refraction = 1.0f;
    /** 镜片边缘厚度（bevel），约 0.5 ~ 1.8 */
    public float thickness = 1.0f;
    /** 通透度：0 = 着色更实、更像毛玻璃，1 = 更通透的清水玻璃 */
    public float clarity = 0.45f;
    /** 面板 / 对话框圆角 dp */
    public float radius = 28f;
    /** 按压回弹弹性：0 ~ 1 */
    public float elasticity = 0.5f;
    /** 反光风格：SOFT（柔和）/ CRYSTAL（水晶色散）/ SUBTLE（细微） */
    public String reflection = "SOFT";
    /** 高光光晕：点触时的柔光 + 重力感应高光 */
    public boolean glint = true;
    /** 玻璃边缘高光描边 */
    public boolean highlight = true;

    public void reset() {
        material = 0.45f;
        refraction = 1.0f;
        thickness = 1.0f;
        clarity = 0.45f;
        radius = 28f;
        elasticity = 0.5f;
        reflection = "SOFT";
        glint = true;
        highlight = true;
    }
}
