package com.hp.relicsfixedwheel.client;

import com.hp.relicsfixedwheel.RFWConfig;
import com.hp.relicsfixedwheel.RelicsFixedWheel;
import com.hp.relicsfixedwheel.mixin.ActiveAbilitiesClientHandlerAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.hurts.sskirillss.relics.api.relic_containers.AbilityReference;
import it.hurts.sskirillss.relics.api.relics.abilities.activation.AbilityActivationStage;
import it.hurts.sskirillss.relics.client.handlers.ActiveAbilitiesClientHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.InputEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 固定圆盘主动技能轮盘核心控制器。
 * 负责视角锁定期间的鼠标增量接管、固定圆盘极角布局、圆盘底环与高亮扇区渲染以及左键/松开施法状态机。
 */
public final class FixedWheelManager {
    private static final Minecraft MC = Minecraft.getInstance();

    private static final double CARD_HALF_WIDTH = 20.0D;
    private static final double CARD_HALF_HEIGHT = 24.0D;
    private static final int CURSOR_SIZE = 12;

    private static final double OPEN_DURATION_SECONDS = 0.14D;
    private static final double CLOSE_DURATION_SECONDS = 0.10D;

    private static boolean open;
    private static boolean closing;
    private static long openStartedNanos;
    private static long closeStartedNanos;
    private static double closeStartedProgress = 1.0D;

    private static double cursorX;
    private static double cursorY;
    private static int lastSelectedIndex = -1;
    private static boolean wasLeftMouseDown;
    private static boolean castedByClickThisOpen;
    private static AbilityReference castingReference;

    private FixedWheelManager() {
    }

    /**
     * 判断当前是否应当锁死角色视角转动。
     * 在按下轮盘键的瞬间即生效，避免打开首帧出现视角晃动。
     */
    public static boolean isCameraLocked() {
        if (!RFWConfig.isEnabled() || MC.player == null || MC.screen != null) {
            return false;
        }
        if (open) {
            return true;
        }
        if (ActiveAbilitiesClientHandler.isAbilityListKeyDown()) {
            return !ActiveAbilitiesClientHandler.gatherReferences().isEmpty();
        }
        return false;
    }

    /**
     * 消费来自 MouseHandler#turnPlayer 的原生鼠标增量并转换为圆盘内的虚拟光标位置。
     */
    public static void consumeMouseDelta(double rawDx, double rawDy) {
        if (!open && !ActiveAbilitiesClientHandler.isAbilityListKeyDown()) {
            return;
        }
        double guiScale = Math.max(1.0D, MC.getWindow().getGuiScale());
        double sensitivity = RFWConfig.getCursorSensitivity();
        cursorX += (rawDx / guiScale) * sensitivity;
        cursorY += (rawDy / guiScale) * sensitivity;

        List<AbilityReference> references = ActiveAbilitiesClientHandler.gatherReferences();
        double maxRadius = computeWheelRadius(references.size()) + 30.0D;
        double dist = Math.hypot(cursorX, cursorY);
        if (dist > maxRadius && dist > 1.0E-4D) {
            double scale = maxRadius / dist;
            cursorX *= scale;
            cursorY *= scale;
        }
    }

    /**
     * 强制清空所有状态（切换世界、关闭配置开关或打开其他界面时调用）。
     */
    public static void forceReset() {
        if (castingReference != null) {
            ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.END);
            castingReference = null;
        }
        open = false;
        closing = false;
        openStartedNanos = 0L;
        closeStartedNanos = 0L;
        closeStartedProgress = 1.0D;
        cursorX = 0.0D;
        cursorY = 0.0D;
        lastSelectedIndex = -1;
        wasLeftMouseDown = false;
        castedByClickThisOpen = false;
    }

    /**
     * 每客户端刻同步轮盘开关状态与长按施法状态机。
     */
    public static void onClientTick() {
        if (MC.player == null || MC.screen != null) {
            if (open || closing || castingReference != null) {
                forceReset();
                ActiveAbilitiesClientHandlerAccessor.invokeResetAnimations();
            }
            return;
        }

        List<AbilityReference> references = ActiveAbilitiesClientHandler.gatherReferences();
        if (references.isEmpty()) {
            if (open || closing || castingReference != null) {
                forceReset();
                ActiveAbilitiesClientHandlerAccessor.invokeResetAnimations();
            }
            return;
        }

        boolean keyDown = ActiveAbilitiesClientHandler.isAbilityListKeyDown();
        if (keyDown && !open) {
            startOpen();
        } else if (!keyDown && open) {
            startClose(references);
            return;
        }

        if (open) {
            int selectedIndex = getSelectedIndex(references.size());
            lastSelectedIndex = selectedIndex;
            ActiveAbilitiesClientHandlerAccessor.invokeUpdateHoverAnimations(references, selectedIndex);
            handleCasting(references, selectedIndex);
        }
    }

    /**
     * 轮盘打开或收起过渡时拦截鼠标按键事件，防止误触发左键挥刀或右键交互。
     */
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (MC.screen != null || (!open && !closing)) {
            return;
        }
        event.setCanceled(true);
    }

    /**
     * 轮盘打开或收起过渡时取消交互键与挥手动画。
     */
    public static void onMouseInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (MC.screen != null || (!open && !closing)) {
            return;
        }
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    /**
     * 轮盘打开时支持鼠标滚轮顺/逆时针切换选中扇区，并拦截原版快捷栏滚动。
     */
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!open || MC.screen != null) {
            return;
        }
        event.setCanceled(true);

        List<AbilityReference> references = ActiveAbilitiesClientHandler.gatherReferences();
        int count = references.size();
        if (count <= 0) {
            return;
        }

        double delta = event.getScrollDeltaY();
        if (delta == 0.0D) {
            return;
        }
        int stepDir = delta > 0.0D ? -1 : 1;
        int current = getSelectedIndex(count);
        int next = current < 0 ? (stepDir > 0 ? 0 : count - 1) : Math.floorMod(current + stepDir, count);

        // 将虚拟指针直接吸附至目标扇区的方向，便于滚轮与鼠标混合操作
        double angle = getSlotAngle(next, count);
        double snapDist = Math.max(RFWConfig.getDeadzoneRadius() + 18.0D, computeWheelRadius(count) * 0.72D);
        cursorX = Math.cos(angle) * snapDist;
        cursorY = Math.sin(angle) * snapDist;
        lastSelectedIndex = next;
    }

    /**
     * 绘制固定圆盘底环、高亮扇区、全部 Relics 原生技能卡片、选中标题与中心光标。
     */
    public static void render(GuiGraphics guiGraphics, float partialTick) {
        if (MC.player == null || MC.screen != null) {
            return;
        }
        if (!open && !closing) {
            return;
        }

        List<AbilityReference> references = ActiveAbilitiesClientHandler.gatherReferences();
        if (references.isEmpty()) {
            forceReset();
            return;
        }

        double progress = getAnimationProgress();
        if (closing && progress <= 0.001D) {
            closing = false;
            closeStartedNanos = 0L;
            closeStartedProgress = 1.0D;
            ActiveAbilitiesClientHandlerAccessor.invokeResetAnimations();
            return;
        }

        float eased = (float) easeOutCubic(progress);
        float alpha = Mth.clamp(eased, 0.0F, 1.0F);
        int count = references.size();
        int centerX = MC.getWindow().getGuiScaledWidth() / 2;
        int centerY = MC.getWindow().getGuiScaledHeight() / 2;

        double targetRadius = computeWheelRadius(count);
        double animatedRadius = targetRadius * (0.78D + 0.22D * eased);
        float cardScale = computeCardScale(count, targetRadius) * (0.72F + 0.28F * eased);
        int selectedIndex = open ? getSelectedIndex(count) : lastSelectedIndex;

        // 1. 绘制半透明圆盘底环、扇区分隔线与选中扇区高亮
        if (RFWConfig.isShowRingBackdrop()) {
            double innerRadius = Math.max(20.0D, RFWConfig.getDeadzoneRadius() + 4.0D) * (0.8D + 0.2D * eased);
            double outerRadius = animatedRadius + 28.0D * computeCardScale(count, targetRadius);
            renderWheelBackdrop(guiGraphics, centerX, centerY, innerRadius, outerRadius, count, selectedIndex, alpha);
        }

        // 2. 以圆心为中心固定顺时针排布全部 Relics 技能卡片（无旋转、无翻页）
        for (int i = 0; i < count; i++) {
            double angle = getSlotAngle(i, count);
            double cardCenterX = centerX + Math.cos(angle) * animatedRadius;
            double cardCenterY = centerY + Math.sin(angle) * animatedRadius;
            boolean selected = (i == selectedIndex);
            ActiveAbilitiesClientHandlerAccessor.invokeRenderAbility(
                    guiGraphics,
                    references.get(i),
                    cardCenterX - CARD_HALF_WIDTH,
                    cardCenterY - CARD_HALF_HEIGHT,
                    selected,
                    cardScale,
                    alpha
            );
        }

        // 3. 在圆盘下方居中显示当前选中技能名称（复用 Relics 原生标题格式化）
        if (selectedIndex >= 0 && selectedIndex < count) {
            int titleY = (int) Math.round(centerY + animatedRadius + 36.0D);
            int maxTitleY = MC.getWindow().getGuiScaledHeight() - 18;
            ActiveAbilitiesClientHandlerAccessor.invokeRenderSelectedTitle(
                    guiGraphics,
                    references.get(selectedIndex),
                    centerX,
                    Math.min(titleY, maxTitleY)
            );
        }

        // 4. 绘制虚拟光标指针（打开态显示）
        if (open) {
            renderCursor(guiGraphics, centerX + (int) Math.round(cursorX), centerY + (int) Math.round(cursorY), alpha);
        }
    }

    private static void startOpen() {
        open = true;
        closing = false;
        openStartedNanos = System.nanoTime();
        closeStartedNanos = 0L;
        closeStartedProgress = 1.0D;
        cursorX = 0.0D;
        cursorY = 0.0D;
        lastSelectedIndex = -1;
        wasLeftMouseDown = isLeftMouseDown();
        castedByClickThisOpen = false;
        ActiveAbilitiesClientHandlerAccessor.invokeResetAnimations();
        RelicsFixedWheel.LOGGER.debug("[FixedWheel] Opened wheel (sensitivity={}, guiScale={}, deadzone={})",
                RFWConfig.getCursorSensitivity(), MC.getWindow().getGuiScale(), RFWConfig.getDeadzoneRadius());
    }

    private static void startClose(List<AbilityReference> references) {
        int finalSelected = getSelectedIndex(references.size());
        lastSelectedIndex = finalSelected;

        if (castingReference != null) {
            ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.END);
            castingReference = null;
        } else if (RFWConfig.isCastOnRelease()
                && !castedByClickThisOpen
                && finalSelected >= 0
                && finalSelected < references.size()) {
            AbilityReference target = references.get(finalSelected);
            ActiveAbilitiesClientHandlerAccessor.invokePulseCard(target);
            ActiveAbilitiesClientHandlerAccessor.invokePlayAbilityCastSound();
            ActiveAbilitiesClientHandler.sendActivation(target, AbilityActivationStage.START);
        }

        closeStartedProgress = getAnimationProgress();
        closeStartedNanos = System.nanoTime();
        open = false;
        closing = true;
        wasLeftMouseDown = false;
        castedByClickThisOpen = false;
    }

    /**
     * 处理圆盘打开期间的左键点击与长按施法（完整支持 START / TICK / END 生命周期）。
     */
    private static void handleCasting(List<AbilityReference> references, int selectedIndex) {
        boolean leftDown = isLeftMouseDown();
        if (!leftDown) {
            if (castingReference != null) {
                ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.END);
                castingReference = null;
            }
            wasLeftMouseDown = false;
            return;
        }

        if (selectedIndex < 0 || selectedIndex >= references.size()) {
            if (castingReference != null) {
                ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.END);
                castingReference = null;
            }
            wasLeftMouseDown = true;
            return;
        }

        AbilityReference hovered = references.get(selectedIndex);
        if (castingReference == null) {
            if (!wasLeftMouseDown) {
                castingReference = hovered;
                castedByClickThisOpen = true;
                ActiveAbilitiesClientHandlerAccessor.invokePulseCard(hovered);
                ActiveAbilitiesClientHandlerAccessor.invokePlayAbilityCastSound();
                ActiveAbilitiesClientHandler.sendActivation(hovered, AbilityActivationStage.START);
            }
        } else if (!castingReference.equals(hovered)) {
            ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.END);
            castingReference = hovered;
            castedByClickThisOpen = true;
            ActiveAbilitiesClientHandlerAccessor.invokePulseCard(hovered);
            ActiveAbilitiesClientHandlerAccessor.invokePlayAbilityCastSound();
            ActiveAbilitiesClientHandler.sendActivation(hovered, AbilityActivationStage.START);
        } else {
            ActiveAbilitiesClientHandler.sendActivation(castingReference, AbilityActivationStage.TICK);
        }

        wasLeftMouseDown = true;
    }

    /**
     * 根据虚拟指针相对圆心的极角计算当前选中的固定扇区索引；位于中心死区内返回 -1。
     */
    private static int getSelectedIndex(int count) {
        if (count <= 0) {
            return -1;
        }
        double dist = Math.hypot(cursorX, cursorY);
        if (dist < RFWConfig.getDeadzoneRadius()) {
            return -1;
        }
        if (count == 1) {
            return 0;
        }

        double rawAngle = Math.atan2(cursorY, cursorX);
        // 以 12 点钟方向（-PI/2）为 0 度起点，顺时针归一化至 [0, 2*PI)
        double clockwiseFromTop = rawAngle + Math.PI / 2.0D;
        while (clockwiseFromTop < 0.0D) {
            clockwiseFromTop += Math.PI * 2.0D;
        }
        while (clockwiseFromTop >= Math.PI * 2.0D) {
            clockwiseFromTop -= Math.PI * 2.0D;
        }

        double sectorStep = (Math.PI * 2.0D) / count;
        return ((int) Math.floor((clockwiseFromTop + sectorStep * 0.5D) / sectorStep)) % count;
    }

    /**
     * 计算第 index 个技能在固定圆盘上的弧度角（从正上方 12 点钟方向顺时针等距排布）。
     */
    private static double getSlotAngle(int index, int count) {
        if (count <= 1) {
            return -Math.PI / 2.0D;
        }
        return -Math.PI / 2.0D + (Math.PI * 2.0D * index) / count;
    }

    /**
     * 按技能总数与屏幕尺寸自适应计算固定圆盘半径，避免技能较多时卡片相互重叠。
     */
    private static double computeWheelRadius(int count) {
        int guiW = MC.getWindow().getGuiScaledWidth();
        int guiH = MC.getWindow().getGuiScaledHeight();
        double minForCount = count <= 1 ? 64.0D : Math.max(72.0D, (count * 50.0D) / (Math.PI * 2.0D));
        double desired = minForCount * RFWConfig.getRadiusScale();
        double maxAllowed = Math.max(56.0D, Math.min(guiW * 0.40D, guiH * 0.35D));
        return Math.min(desired, maxAllowed);
    }

    /**
     * 当技能数量极多导致圆周空间紧凑时，平滑微调卡片缩放比例以保持清晰辨识。
     */
    private static float computeCardScale(int count, double radius) {
        if (count <= 6) {
            return 1.0F;
        }
        double circumferencePerCard = (Math.PI * 2.0D * radius) / count;
        return (float) Mth.clamp(circumferencePerCard / 48.0D, 0.72D, 1.0D);
    }

    private static double getAnimationProgress() {
        long now = System.nanoTime();
        if (open) {
            if (openStartedNanos <= 0L) {
                return 1.0D;
            }
            double elapsed = (now - openStartedNanos) / 1.0E9D;
            return Mth.clamp(elapsed / OPEN_DURATION_SECONDS, 0.0D, 1.0D);
        }
        if (closing) {
            if (closeStartedNanos <= 0L) {
                return 0.0D;
            }
            double elapsed = (now - closeStartedNanos) / 1.0E9D;
            double ratio = Mth.clamp(elapsed / CLOSE_DURATION_SECONDS, 0.0D, 1.0D);
            return closeStartedProgress * (1.0D - ratio);
        }
        return 0.0D;
    }

    private static double easeOutCubic(double t) {
        double inv = 1.0D - Mth.clamp(t, 0.0D, 1.0D);
        return 1.0D - inv * inv * inv;
    }

    private static boolean isLeftMouseDown() {
        return GLFW.glfwGetMouseButton(MC.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    /**
     * 绘制半透明圆盘底环、扇区分隔线、选中扇区高亮与中心死区指示环。
     */
    private static void renderWheelBackdrop(GuiGraphics guiGraphics, int centerX, int centerY,
                                            double innerRadius, double outerRadius, int count, int selectedIndex, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f matrix = guiGraphics.pose().last().pose();
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        // 1. 整体半透明深墨色圆环底盘
        addRingArc(builder, matrix, centerX, centerY, innerRadius, outerRadius, 0.0D, Math.PI * 2.0D, 72,
                14, 19, 25, (int) (145 * alpha));

        // 2. 外圈柔和边框与内圈中心死区边界环
        addRingArc(builder, matrix, centerX, centerY, outerRadius - 1.5D, outerRadius, 0.0D, Math.PI * 2.0D, 72,
                140, 175, 170, (int) (110 * alpha));
        addRingArc(builder, matrix, centerX, centerY, innerRadius, innerRadius + 1.5D, 0.0D, Math.PI * 2.0D, 48,
                140, 175, 170, (int) (125 * alpha));

        // 3. 选中扇区高亮填充 + 外缘与内缘金色指示弧
        if (selectedIndex >= 0 && selectedIndex < count) {
            double sectorSpan = count == 1 ? Math.PI * 2.0D : (Math.PI * 2.0D) / count;
            double slotAngle = getSlotAngle(selectedIndex, count);
            double startAngle = slotAngle - sectorSpan * 0.5D;
            double endAngle = slotAngle + sectorSpan * 0.5D;
            int segs = Math.max(12, (int) Math.ceil(64.0D / Math.max(1, count)));

            addRingArc(builder, matrix, centerX, centerY, innerRadius + 1.5D, outerRadius - 1.5D, startAngle, endAngle, segs,
                    58, 124, 114, (int) (140 * alpha));
            addRingArc(builder, matrix, centerX, centerY, outerRadius - 2.5D, outerRadius + 0.5D, startAngle, endAngle, segs,
                    245, 206, 108, (int) (220 * alpha));
            addRingArc(builder, matrix, centerX, centerY, innerRadius - 0.5D, innerRadius + 2.5D, startAngle, endAngle, segs,
                    245, 206, 108, (int) (220 * alpha));
        }

        // 4. 多技能时的扇区径向分隔细线
        if (count >= 2) {
            double sectorSpan = (Math.PI * 2.0D) / count;
            for (int i = 0; i < count; i++) {
                double dividerAngle = getSlotAngle(i, count) - sectorSpan * 0.5D;
                addRadialDivider(builder, matrix, centerX, centerY, innerRadius + 1.0D, outerRadius - 1.0D, dividerAngle, 0.65D,
                        180, 210, 205, (int) (75 * alpha));
            }
        }

        MeshData mesh = builder.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.disableBlend();
    }

    /**
     * 向三角网格追加一段圆环扇区几何。
     */
    private static void addRingArc(BufferBuilder builder, Matrix4f matrix, float cx, float cy,
                                   double rInner, double rOuter, double startAngle, double endAngle, int segments,
                                   int r, int g, int b, int a) {
        if (a <= 0 || rOuter <= rInner || segments <= 0) {
            return;
        }
        double step = (endAngle - startAngle) / segments;
        for (int i = 0; i < segments; i++) {
            double a0 = startAngle + step * i;
            double a1 = startAngle + step * (i + 1);
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);

            float ix0 = cx + cos0 * (float) rInner;
            float iy0 = cy + sin0 * (float) rInner;
            float ox0 = cx + cos0 * (float) rOuter;
            float oy0 = cy + sin0 * (float) rOuter;
            float ix1 = cx + cos1 * (float) rInner;
            float iy1 = cy + sin1 * (float) rInner;
            float ox1 = cx + cos1 * (float) rOuter;
            float oy1 = cy + sin1 * (float) rOuter;

            builder.addVertex(matrix, ix0, iy0, 0.0F).setColor(r, g, b, a);
            builder.addVertex(matrix, ox0, oy0, 0.0F).setColor(r, g, b, a);
            builder.addVertex(matrix, ox1, oy1, 0.0F).setColor(r, g, b, a);

            builder.addVertex(matrix, ix0, iy0, 0.0F).setColor(r, g, b, a);
            builder.addVertex(matrix, ox1, oy1, 0.0F).setColor(r, g, b, a);
            builder.addVertex(matrix, ix1, iy1, 0.0F).setColor(r, g, b, a);
        }
    }

    /**
     * 向三角网格追加一条带半宽的径向扇区分隔线。
     */
    private static void addRadialDivider(BufferBuilder builder, Matrix4f matrix, float cx, float cy,
                                         double rInner, double rOuter, double angle, double halfWidth,
                                         int r, int g, int b, int a) {
        if (a <= 0) {
            return;
        }
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        float px = -sin * (float) halfWidth;
        float py = cos * (float) halfWidth;

        float x0 = cx + cos * (float) rInner;
        float y0 = cy + sin * (float) rInner;
        float x1 = cx + cos * (float) rOuter;
        float y1 = cy + sin * (float) rOuter;

        builder.addVertex(matrix, x0 - px, y0 - py, 0.0F).setColor(r, g, b, a);
        builder.addVertex(matrix, x1 - px, y1 - py, 0.0F).setColor(r, g, b, a);
        builder.addVertex(matrix, x1 + px, y1 + py, 0.0F).setColor(r, g, b, a);

        builder.addVertex(matrix, x0 - px, y0 - py, 0.0F).setColor(r, g, b, a);
        builder.addVertex(matrix, x1 + px, y1 + py, 0.0F).setColor(r, g, b, a);
        builder.addVertex(matrix, x0 + px, y0 + py, 0.0F).setColor(r, g, b, a);
    }

    /**
     * 复用 Relics 原生光标贴图绘制圆盘虚拟指针。
     */
    private static void renderCursor(GuiGraphics guiGraphics, int x, int y, float alpha) {
        ResourceLocation cursorTexture = ActiveAbilitiesClientHandlerAccessor.getCursorTexture();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        guiGraphics.blit(cursorTexture, x - CURSOR_SIZE / 2, y - CURSOR_SIZE / 2, 0, 0, CURSOR_SIZE, CURSOR_SIZE, CURSOR_SIZE, CURSOR_SIZE);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }
}
