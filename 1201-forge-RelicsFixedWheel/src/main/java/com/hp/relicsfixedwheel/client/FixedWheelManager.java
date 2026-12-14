package com.hp.relicsfixedwheel.client;

import com.hp.relicsfixedwheel.RFWConfig;
import com.hp.relicsfixedwheel.RelicsFixedWheel;
import com.hp.relicsfixedwheel.mixin.HUDRenderHandlerAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.hurts.sskirillss.relics.init.HotkeyRegistry;
import it.hurts.sskirillss.relics.init.SoundRegistry;
import it.hurts.sskirillss.relics.items.relics.base.IRelicItem;
import it.hurts.sskirillss.relics.items.relics.base.data.cast.misc.CastStage;
import it.hurts.sskirillss.relics.items.relics.base.data.cast.misc.CastType;
import it.hurts.sskirillss.relics.items.relics.base.data.leveling.AbilityData;
import it.hurts.sskirillss.relics.network.NetworkHandler;
import it.hurts.sskirillss.relics.network.packets.abilities.SpellCastPacket;
import it.hurts.sskirillss.relics.system.casts.abilities.AbilityCache;
import it.hurts.sskirillss.relics.system.casts.abilities.AbilityReference;
import it.hurts.sskirillss.relics.system.casts.handlers.CacheHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 1.20.1 Forge 固定圆盘主动技能轮盘核心控制器。
 * 完整对齐 1.21.1 视觉与交互：锁死视角不随鼠标晃动、全部技能围绕中心固定排布成圆盘、半透明圆盘底环与扇区高亮、
 * 原生 Relics 卡片/冷却/状态图标复用、滚轮与极角选区、全部 4 种 CastType 施法及松开自动触发配置。
 */
public final class FixedWheelManager {
    private static final Minecraft MC = Minecraft.getInstance();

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
    private static AbilityReference cyclicalCastingReference;

    private FixedWheelManager() {
    }

    /**
     * 判断当前是否应当锁死角色视角转动。
     * 在按下轮盘键的首帧即生效，避免打开瞬间出现视角晃动。
     */
    public static boolean isCameraLocked() {
        if (!RFWConfig.isEnabled() || MC.player == null || MC.screen != null) {
            return false;
        }
        if (open) {
            return true;
        }
        return isWheelKeyDown() && !CacheHandler.REFERENCES.isEmpty();
    }

    /**
     * 消费来自 MouseHandler#turnPlayer() 的原生鼠标增量并转换为圆盘内的虚拟光标位置。
     */
    public static void consumeMouseDelta(double rawDx, double rawDy) {
        if (!open && !isWheelKeyDown()) {
            return;
        }
        double guiScale = Math.max(1.0D, MC.getWindow().getGuiScale());
        double sensitivity = RFWConfig.getCursorSensitivity();
        cursorX += (rawDx / guiScale) * sensitivity;
        cursorY += (rawDy / guiScale) * sensitivity;

        int count = CacheHandler.REFERENCES.size();
        double maxRadius = computeWheelRadius(count) + 30.0D;
        double dist = Math.hypot(cursorX, cursorY);
        if (dist > maxRadius && dist > 1.0E-4D) {
            double scale = maxRadius / dist;
            cursorX *= scale;
            cursorY *= scale;
        }
    }

    /**
     * 强制清空所有状态（切换世界、关闭总开关或打开其他界面时调用）。
     */
    public static void forceReset() {
        LocalPlayer player = MC.player;
        if (cyclicalCastingReference != null && player != null) {
            dispatchCast(player, cyclicalCastingReference, CastType.CYCLICAL, CastStage.END);
        }
        cyclicalCastingReference = null;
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
        HUDRenderHandlerAccessor.setAnimationDelta(0);
    }

    /**
     * 接管原版 HUDRenderHandler$GeneralEvents#onPlayerTick，负责衰减卡片抖动并同步固定圆盘状态。
     */
    public static void onPlayerTickGeneral(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof LocalPlayer)) {
            return;
        }
        for (AbilityCache cache : CacheHandler.REFERENCES.values()) {
            int shake = cache.getIconShakeDelta();
            if (shake > 0) {
                cache.setIconShakeDelta(shake - 1);
            }
        }
    }

    /**
     * 接管原版 HUDRenderHandler$CastEvents#onPlayerTick，持续维护 CYCLICAL / INTERRUPTIBLE / TOGGLEABLE 的激活状态。
     */
    public static void onPlayerTickCastMaintain(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof LocalPlayer player)) {
            return;
        }

        // 维护处于 ticking 状态的全部 INTERRUPTIBLE 与 TOGGLEABLE 技能
        for (AbilityReference ref : CacheHandler.REFERENCES.keySet()) {
            ItemStack stack = ref.getSlot().gatherStack(player);
            if (!(stack.getItem() instanceof IRelicItem relic)) {
                continue;
            }
            AbilityData data = relic.getAbilityData(ref.getId());
            if (data == null) {
                continue;
            }
            CastType type = data.getCastData().getType();
            if (!relic.isAbilityTicking(stack, ref.getId())) {
                continue;
            }
            if (type == CastType.INTERRUPTIBLE || type == CastType.TOGGLEABLE) {
                dispatchCast(player, ref, type, CastStage.TICK);
            } else if (type == CastType.CYCLICAL && ref.equals(cyclicalCastingReference)) {
                if (open && isLeftMouseDown()) {
                    dispatchCast(player, ref, CastType.CYCLICAL, CastStage.TICK);
                } else {
                    dispatchCast(player, ref, CastType.CYCLICAL, CastStage.END);
                    cyclicalCastingReference = null;
                }
            }
        }
    }

    /**
     * 轮盘打开时支持鼠标滚轮顺/逆时针切换选中扇区，并拦截原版快捷栏滚动。
     */
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!open || MC.screen != null) {
            return;
        }
        event.setCanceled(true);

        int count = CacheHandler.REFERENCES.size();
        if (count <= 0) {
            return;
        }
        double delta = event.getScrollDelta();
        if (delta == 0.0D) {
            return;
        }
        int stepDir = delta > 0.0D ? -1 : 1;
        int current = getSelectedIndex(count);
        int next = current < 0 ? (stepDir > 0 ? 0 : count - 1) : Math.floorMod(current + stepDir, count);

        // 将虚拟指针直接吸附至目标扇区的方向，便于滚轮与鼠标无缝混用
        double angle = getSlotAngle(next, count);
        double snapDist = Math.max(RFWConfig.getDeadzoneRadius() + 18.0D, computeWheelRadius(count) * 0.72D);
        cursorX = Math.cos(angle) * snapDist;
        cursorY = Math.sin(angle) * snapDist;
        lastSelectedIndex = next;
        HUDRenderHandlerAccessor.setSelectedIndex(next);
    }

    /**
     * 绘制固定圆盘底环、高亮扇区、全部 Relics 原生技能卡片、选中标题与中心光标。
     */
    public static void render(GuiGraphics guiGraphics, float partialTicks) {
        LocalPlayer player = MC.player;
        if (player == null || MC.screen != null) {
            return;
        }
        if (!open && !closing) {
            return;
        }

        List<AbilityReference> references = snapshotReferences();
        int count = references.size();
        if (count == 0) {
            forceReset();
            return;
        }

        double progress = getAnimationProgress();
        if (closing && progress <= 0.001D) {
            closing = false;
            closeStartedNanos = 0L;
            closeStartedProgress = 1.0D;
            HUDRenderHandlerAccessor.setAnimationDelta(0);
            return;
        }

        float eased = (float) easeOutCubic(progress);
        float alpha = Mth.clamp(eased, 0.0F, 1.0F);
        int centerX = MC.getWindow().getGuiScaledWidth() / 2;
        int centerY = MC.getWindow().getGuiScaledHeight() / 2;

        double targetRadius = computeWheelRadius(count);
        double animatedRadius = targetRadius * (0.78D + 0.22D * eased);
        float baseCardScale = computeCardScale(count, targetRadius);
        float animatedCardScale = baseCardScale * (0.72F + 0.28F * eased);
        int selectedIndex = open ? getSelectedIndex(count) : lastSelectedIndex;

        // 1. 绘制半透明圆盘底环、扇区分隔线与选中扇区高亮
        if (RFWConfig.isShowRingBackdrop()) {
            double innerRadius = Math.max(20.0D, RFWConfig.getDeadzoneRadius() + 4.0D) * (0.8D + 0.2D * eased);
            double outerRadius = animatedRadius + 28.0D * baseCardScale;
            renderWheelBackdrop(guiGraphics, centerX, centerY, innerRadius, outerRadius, count, selectedIndex, alpha);
        }

        // 2. 以圆心为中心固定顺时针排布全部 Relics 0.8.x 原生技能卡片（无旋转、无翻页）
        int savedSelected = HUDRenderHandlerAccessor.getSelectedIndex();
        PoseStack pose = guiGraphics.pose();
        for (int i = 0; i < count; i++) {
            double angle = getSlotAngle(i, count);
            float cardCenterX = (float) (centerX + Math.cos(angle) * animatedRadius);
            float cardCenterY = (float) (centerY + Math.sin(angle) * animatedRadius);
            boolean selected = (i == selectedIndex);

            float slotScale = selected ? animatedCardScale * 1.12F : animatedCardScale * 0.96F;
            pose.pushPose();
            pose.translate(cardCenterX, cardCenterY, 0.0F);
            pose.scale(slotScale, slotScale, 1.0F);
            pose.translate(-cardCenterX, -cardCenterY, 0.0F);

            if (selected || count == 1) {
                HUDRenderHandlerAccessor.setSelectedIndex(i);
                HUDRenderHandlerAccessor.invokeDrawAbility(guiGraphics, player, 0, cardCenterX, cardCenterY, partialTicks);
            } else {
                HUDRenderHandlerAccessor.setSelectedIndex(Math.floorMod(i - 1, count));
                HUDRenderHandlerAccessor.invokeDrawAbility(guiGraphics, player, 1, cardCenterX, cardCenterY, partialTicks);
            }
            pose.popPose();
        }
        HUDRenderHandlerAccessor.setSelectedIndex(selectedIndex >= 0 ? selectedIndex : savedSelected);

        // 3. 在圆盘下方居中显示当前选中技能名称
        if (selectedIndex >= 0 && selectedIndex < count) {
            int titleY = (int) Math.round(centerY + animatedRadius + 36.0D);
            int maxTitleY = MC.getWindow().getGuiScaledHeight() - 18;
            renderSelectedTitle(guiGraphics, player, references.get(selectedIndex), centerX, Math.min(titleY, maxTitleY), alpha);
        }

        // 4. 绘制精致菱形虚拟光标指针（打开态显示）
        if (open) {
            renderCursor(guiGraphics, centerX + (float) cursorX, centerY + (float) cursorY, alpha);
        }
    }

    private static void onClientTick() {
        if (!RFWConfig.isEnabled()) {
            if (open || closing || cyclicalCastingReference != null) {
                forceReset();
            }
            return;
        }

        LocalPlayer player = MC.player;
        if (player == null || MC.screen != null) {
            if (open || closing || cyclicalCastingReference != null) {
                forceReset();
            }
            return;
        }

        List<AbilityReference> references = snapshotReferences();
        if (references.isEmpty()) {
            if (open || closing || cyclicalCastingReference != null) {
                forceReset();
            }
            return;
        }

        boolean keyDown = isWheelKeyDown();
        if (keyDown && !open) {
            startOpen();
        } else if (!keyDown && open) {
            startClose(player, references);
            return;
        }

        if (open) {
            int selectedIndex = getSelectedIndex(references.size());
            lastSelectedIndex = selectedIndex;
            if (selectedIndex >= 0) {
                HUDRenderHandlerAccessor.setSelectedIndex(selectedIndex);
            }
            handleLeftClickCasting(player, references, selectedIndex);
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
        HUDRenderHandlerAccessor.setAnimationDelta(5);
        RelicsFixedWheel.LOGGER.debug("[FixedWheel] Opened wheel (1.20.1, sensitivity={}, guiScale={}, deadzone={})",
                RFWConfig.getCursorSensitivity(), MC.getWindow().getGuiScale(), RFWConfig.getDeadzoneRadius());
    }

    private static void startClose(LocalPlayer player, List<AbilityReference> references) {
        int finalSelected = getSelectedIndex(references.size());
        lastSelectedIndex = finalSelected;

        if (cyclicalCastingReference != null) {
            dispatchCast(player, cyclicalCastingReference, CastType.CYCLICAL, CastStage.END);
            cyclicalCastingReference = null;
        } else if (RFWConfig.isCastOnRelease()
                && !castedByClickThisOpen
                && finalSelected >= 0
                && finalSelected < references.size()) {
            triggerAbilityCast(player, references.get(finalSelected), false);
        }

        closeStartedProgress = getAnimationProgress();
        closeStartedNanos = System.nanoTime();
        open = false;
        closing = true;
        wasLeftMouseDown = false;
        castedByClickThisOpen = false;
    }

    /**
     * 处理圆盘打开期间的左键点击与长按施法，兼容全部 4 种 Relics 0.8.x CastType。
     */
    private static void handleLeftClickCasting(LocalPlayer player, List<AbilityReference> references, int selectedIndex) {
        boolean leftDown = isLeftMouseDown();
        if (!leftDown) {
            if (cyclicalCastingReference != null) {
                dispatchCast(player, cyclicalCastingReference, CastType.CYCLICAL, CastStage.END);
                cyclicalCastingReference = null;
            }
            wasLeftMouseDown = false;
            return;
        }

        if (selectedIndex < 0 || selectedIndex >= references.size()) {
            if (cyclicalCastingReference != null) {
                dispatchCast(player, cyclicalCastingReference, CastType.CYCLICAL, CastStage.END);
                cyclicalCastingReference = null;
            }
            wasLeftMouseDown = true;
            return;
        }

        AbilityReference hovered = references.get(selectedIndex);
        if (!wasLeftMouseDown) {
            castedByClickThisOpen = true;
            triggerAbilityCast(player, hovered, true);
        } else if (cyclicalCastingReference != null && !cyclicalCastingReference.equals(hovered)) {
            dispatchCast(player, cyclicalCastingReference, CastType.CYCLICAL, CastStage.END);
            cyclicalCastingReference = null;
            castedByClickThisOpen = true;
            triggerAbilityCast(player, hovered, true);
        }

        wasLeftMouseDown = true;
    }

    /**
     * 按 Relics 0.8.0.13 原版 CastEvents 协议触发指定技能，不可用时播放原版抖动与提示音。
     */
    private static void triggerAbilityCast(LocalPlayer player, AbilityReference ref, boolean allowCyclicalHold) {
        AbilityCache cache = CacheHandler.REFERENCES.get(ref);
        if (cache == null) {
            return;
        }
        ItemStack stack = ref.getSlot().gatherStack(player);
        if (!(stack.getItem() instanceof IRelicItem relic)) {
            return;
        }
        String abilityId = ref.getId();
        if (!relic.canPlayerUseActiveAbility(player, stack, abilityId)) {
            int shake = cache.getIconShakeDelta();
            cache.setIconShakeDelta(Math.min(20, shake + (shake > 0 ? 5 : 15)));
            boolean onCooldown = relic.isAbilityOnCooldown(stack, abilityId);
            MC.getSoundManager().play(SimpleSoundInstance.forUI(
                    onCooldown ? SoundRegistry.ABILITY_COOLDOWN.get() : SoundRegistry.ABILITY_LOCKED.get(), 1.0F));
            return;
        }

        AbilityData abilityData = relic.getAbilityData(abilityId);
        if (abilityData == null) {
            return;
        }
        CastType type = abilityData.getCastData().getType();
        boolean ticking = relic.isAbilityTicking(stack, abilityId);

        MC.getSoundManager().play(SimpleSoundInstance.forUI(SoundRegistry.ABILITY_CAST.get(), 1.0F));
        HUDRenderHandlerAccessor.setCastShakeDelta(10);

        switch (type) {
            case INSTANTANEOUS -> dispatchCast(player, ref, CastType.INSTANTANEOUS, CastStage.END);
            case CYCLICAL -> {
                dispatchCast(player, ref, CastType.CYCLICAL, CastStage.START);
                if (allowCyclicalHold) {
                    cyclicalCastingReference = ref;
                } else {
                    dispatchCast(player, ref, CastType.CYCLICAL, CastStage.END);
                }
            }
            case INTERRUPTIBLE -> dispatchCast(player, ref, CastType.INTERRUPTIBLE, ticking ? CastStage.END : CastStage.START);
            case TOGGLEABLE -> dispatchCast(player, ref, CastType.TOGGLEABLE, ticking ? CastStage.END : CastStage.START);
            default -> {
            }
        }
    }

    private static void dispatchCast(LocalPlayer player, AbilityReference ref, CastType type, CastStage stage) {
        ItemStack stack = ref.getSlot().gatherStack(player);
        if (!(stack.getItem() instanceof IRelicItem relic)) {
            return;
        }
        NetworkHandler.sendToServer(new SpellCastPacket(type, stage, ref.serializeNBT()));
        relic.castActiveAbility(stack, player, ref.getId(), type, stage);
    }

    private static List<AbilityReference> snapshotReferences() {
        List<AbilityReference> list = new ArrayList<>(CacheHandler.REFERENCES.size());
        for (Map.Entry<AbilityReference, AbilityCache> entry : CacheHandler.REFERENCES.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                list.add(entry.getKey());
            }
        }
        return list;
    }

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

    private static double getSlotAngle(int index, int count) {
        if (count <= 1) {
            return -Math.PI / 2.0D;
        }
        return -Math.PI / 2.0D + (Math.PI * 2.0D * index) / count;
    }

    private static double computeWheelRadius(int count) {
        int guiW = MC.getWindow().getGuiScaledWidth();
        int guiH = MC.getWindow().getGuiScaledHeight();
        double minForCount = count <= 1 ? 64.0D : Math.max(72.0D, (count * 50.0D) / (Math.PI * 2.0D));
        double desired = minForCount * RFWConfig.getRadiusScale();
        double maxAllowed = Math.max(56.0D, Math.min(guiW * 0.40D, guiH * 0.35D));
        return Math.min(desired, maxAllowed);
    }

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

    private static boolean isWheelKeyDown() {
        return HotkeyRegistry.ABILITY_LIST.isDown();
    }

    private static boolean isLeftMouseDown() {
        return GLFW.glfwGetMouseButton(MC.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    private static void renderSelectedTitle(GuiGraphics guiGraphics, LocalPlayer player, AbilityReference ref, int centerX, int y, float alpha) {
        ItemStack stack = ref.getSlot().gatherStack(player);
        ResourceLocation itemKey = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemKey == null) {
            return;
        }
        String translationKey = "tooltip.relics." + itemKey.getPath() + ".ability." + ref.getId();
        Component title = Component.translatable(translationKey);
        int textAlpha = Math.max(8, (int) (255 * alpha));
        int color = (textAlpha << 24) | 0xFFFFFF;
        guiGraphics.drawCenteredString(MC.font, title, centerX, y, color);
    }

    private static void renderWheelBackdrop(GuiGraphics guiGraphics, int centerX, int centerY,
                                            double innerRadius, double outerRadius, int count, int selectedIndex, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f matrix = guiGraphics.pose().last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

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

        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }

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

            builder.vertex(matrix, ix0, iy0, 0.0F).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox0, oy0, 0.0F).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox1, oy1, 0.0F).color(r, g, b, a).endVertex();

            builder.vertex(matrix, ix0, iy0, 0.0F).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ox1, oy1, 0.0F).color(r, g, b, a).endVertex();
            builder.vertex(matrix, ix1, iy1, 0.0F).color(r, g, b, a).endVertex();
        }
    }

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

        builder.vertex(matrix, x0 - px, y0 - py, 0.0F).color(r, g, b, a).endVertex();
        builder.vertex(matrix, x1 - px, y1 - py, 0.0F).color(r, g, b, a).endVertex();
        builder.vertex(matrix, x1 + px, y1 + py, 0.0F).color(r, g, b, a).endVertex();

        builder.vertex(matrix, x0 - px, y0 - py, 0.0F).color(r, g, b, a).endVertex();
        builder.vertex(matrix, x1 + px, y1 + py, 0.0F).color(r, g, b, a).endVertex();
        builder.vertex(matrix, x0 + px, y0 + py, 0.0F).color(r, g, b, a).endVertex();
    }

    /**
     * 绘制高对比度的金色菱形虚拟光标（1.20.1 Relics 无独立光标贴图，使用几何图形保持清晰可见）。
     */
    private static void renderCursor(GuiGraphics guiGraphics, float x, float y, float alpha) {
        int aOuter = (int) (235 * alpha);
        int aInner = (int) (255 * alpha);
        if (aOuter <= 0) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f matrix = guiGraphics.pose().last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        addDiamond(builder, matrix, x, y, 5.5F, 15, 20, 26, aOuter);
        addDiamond(builder, matrix, x, y, 4.0F, 245, 206, 108, aInner);
        addDiamond(builder, matrix, x, y, 1.8F, 255, 255, 255, aInner);

        BufferUploader.drawWithShader(builder.end());
        RenderSystem.disableBlend();
    }

    private static void addDiamond(BufferBuilder builder, Matrix4f matrix, float cx, float cy, float r,
                                   int red, int green, int blue, int alpha) {
        builder.vertex(matrix, cx, cy - r, 0.0F).color(red, green, blue, alpha).endVertex();
        builder.vertex(matrix, cx + r, cy, 0.0F).color(red, green, blue, alpha).endVertex();
        builder.vertex(matrix, cx, cy + r, 0.0F).color(red, green, blue, alpha).endVertex();

        builder.vertex(matrix, cx, cy - r, 0.0F).color(red, green, blue, alpha).endVertex();
        builder.vertex(matrix, cx, cy + r, 0.0F).color(red, green, blue, alpha).endVertex();
        builder.vertex(matrix, cx - r, cy, 0.0F).color(red, green, blue, alpha).endVertex();
    }

    /**
     * 1.20.1 Forge 客户端事件监听：驱动固定圆盘每刻状态并屏蔽轮盘开启时的原版鼠标世界交互。
     */
    public static final class Events {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            FixedWheelManager.onClientTick();
        }

        @SubscribeEvent
        public static void onMouseButton(InputEvent.MouseButton.Pre event) {
            if (!RFWConfig.isEnabled() || MC.screen != null || (!open && !closing)) {
                return;
            }
            event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
            if (!RFWConfig.isEnabled() || MC.screen != null || (!open && !closing)) {
                return;
            }
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }
}
