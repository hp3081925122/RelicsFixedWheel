package com.hp.relicsfixedwheel;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Relics: Fixed Wheel（1.20.1 Forge）客户端配置。
 */
public final class RFWConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue CAST_ON_RELEASE;
    public static final ForgeConfigSpec.BooleanValue SHOW_RING_BACKDROP;
    public static final ForgeConfigSpec.DoubleValue CURSOR_SENSITIVITY;
    public static final ForgeConfigSpec.DoubleValue DEADZONE_RADIUS;
    public static final ForgeConfigSpec.DoubleValue RADIUS_SCALE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Relics 固定圆盘轮盘配置").push("fixed_wheel");

        ENABLED = builder
                .comment("是否启用固定圆盘与视角锁定；关闭后自动回退到 Relics 原版顶部技能栏。")
                .define("enabled", true);

        CAST_ON_RELEASE = builder
                .comment("是否在松开轮盘键时自动触发当前选中的技能（若本次打开期间已用左键施法过，则松开时不会重复触发）。")
                .define("castOnRelease", false);

        SHOW_RING_BACKDROP = builder
                .comment("是否绘制半透明圆盘底环、扇区分隔线与选中扇区高亮。")
                .define("showRingBackdrop", true);

        CURSOR_SENSITIVITY = builder
                .comment("圆盘指针相对鼠标移动的灵敏度倍率（1.0 与系统原生鼠标速度一致）。")
                .defineInRange("cursorSensitivity", 1.0D, 0.2D, 4.0D);

        DEADZONE_RADIUS = builder
                .comment("圆盘中心死区半径（GUI 像素），指针位于死区内时不选中任何技能以防误触。")
                .defineInRange("deadzoneRadius", 16.0D, 4.0D, 48.0D);

        RADIUS_SCALE = builder
                .comment("固定圆盘整体半径缩放倍率。")
                .defineInRange("radiusScale", 1.0D, 0.6D, 1.6D);

        builder.pop();
        SPEC = builder.build();
    }

    private RFWConfig() {
    }

    public static boolean isEnabled() {
        try {
            return SPEC.isLoaded() ? ENABLED.get() : true;
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static boolean isCastOnRelease() {
        try {
            return SPEC.isLoaded() && CAST_ON_RELEASE.get();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static boolean isShowRingBackdrop() {
        try {
            return !SPEC.isLoaded() || SHOW_RING_BACKDROP.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static double getCursorSensitivity() {
        try {
            return SPEC.isLoaded() ? CURSOR_SENSITIVITY.get() : 1.0D;
        } catch (IllegalStateException ignored) {
            return 1.0D;
        }
    }

    public static double getDeadzoneRadius() {
        try {
            return SPEC.isLoaded() ? DEADZONE_RADIUS.get() : 16.0D;
        } catch (IllegalStateException ignored) {
            return 16.0D;
        }
    }

    public static double getRadiusScale() {
        try {
            return SPEC.isLoaded() ? RADIUS_SCALE.get() : 1.0D;
        } catch (IllegalStateException ignored) {
            return 1.0D;
        }
    }
}
