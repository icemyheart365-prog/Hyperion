package dev.hyperion.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.hyperion.client.ShotPrivacy;
//#if MC>=26_01_00
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.ToastManager;
//#elseif MC>=1_21_02
//$$ import net.minecraft.client.gui.GuiGraphics;
//$$ import net.minecraft.client.gui.components.toasts.ToastManager;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//$$ import net.minecraft.client.gui.components.toasts.ToastComponent;
//#endif
import org.spongepowered.asm.mixin.Mixin;

//#if MC>=1_21_02
@Mixin(ToastManager.class)
//#else
//$$ @Mixin(ToastComponent.class)
//#endif
abstract class PrivacyToastMixin {
    //#if MC>=26_01_00
    @WrapMethod(method="extractRenderState")
    private void hyperion$show(GuiGraphicsExtractor graphics,Operation<Void> original){
    //#else
    //$$ @WrapMethod(method="render")
    //$$ private void hyperion$show(GuiGraphics graphics,Operation<Void> original){
    //#endif
        //#if MC>=1_21_02
        ShotPrivacy.toasts(()->original.call(graphics));
        //#else
        //$$ ShotPrivacy.toasts(graphics,()->original.call(graphics));
        //#endif
    }
}
