package com.hp.relicsfixedwheel.mixin;

import it.hurts.sskirillss.relics.api.relic_containers.AbilityReference;
import it.hurts.sskirillss.relics.client.handlers.ActiveAbilitiesClientHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/**
 * 访问 Relics 原生 ActiveAbilitiesClientHandler 的内部渲染与音效辅助方法，实现卡片与特效 100% 复用。
 */
@Mixin(value = ActiveAbilitiesClientHandler.class, remap = false)
public interface ActiveAbilitiesClientHandlerAccessor {
    @Accessor("CURSOR")
    static ResourceLocation getCursorTexture() {
        throw new AssertionError();
    }

    @Invoker("renderAbility")
    static void invokeRenderAbility(GuiGraphics guiGraphics, AbilityReference reference, double x, double y, boolean selected, float openScale, float alpha) {
        throw new AssertionError();
    }

    @Invoker("renderSelectedTitle")
    static void invokeRenderSelectedTitle(GuiGraphics guiGraphics, AbilityReference reference, int centerX, int y) {
        throw new AssertionError();
    }

    @Invoker("updateHoverAnimations")
    static void invokeUpdateHoverAnimations(List<AbilityReference> references, int selectedIndex) {
        throw new AssertionError();
    }

    @Invoker("pulseCard")
    static void invokePulseCard(AbilityReference reference) {
        throw new AssertionError();
    }

    @Invoker("playAbilityCastSound")
    static void invokePlayAbilityCastSound() {
        throw new AssertionError();
    }

    @Invoker("resetAnimations")
    static void invokeResetAnimations() {
        throw new AssertionError();
    }
}
