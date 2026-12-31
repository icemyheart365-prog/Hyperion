package dev.hyperion.client.mixin.jade;

import dev.hyperion.client.HudPlate;
//#if MC>=26_01_00
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//#endif
//#if MC<1_20_02
//$$ import net.minecraft.resources.ResourceLocation;
//#endif
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leave layout, child boxes, icons, pinning and the break-progress overlay to Jade. */
@Pseudo
//#if MC>=1_20_02 && MC<1_21_06
//$$ // Jade 12 to 18 made BoxStyle abstract, so inject the classes that implement it.
//$$ @Mixin(targets={"snownee.jade.api.ui.BoxStyle$GradientBorder","snownee.jade.api.ui.BoxStyle$SpriteBase"},remap=false)
//#else
@Mixin(targets="snownee.jade.api.ui.BoxStyle",remap=false)
//#endif
abstract class JadeStyleMixin {
    //#if MC>=26_01_00
    @Inject(method="render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lsnownee/jade/impl/ui/StyledElement;FFFFF)V",
            at=@At("HEAD"),cancellable=true,require=0)
    private void hyperion$plate(GuiGraphicsExtractor graphics,@Coerce Object element,
                                 float x,float y,float width,float height,float alpha,CallbackInfo ci){
        if(element instanceof JadeTagAccess tag&&
           HudPlate.jade(graphics,tag.hyperion$jadeTag(),x,y,width,height,alpha))ci.cancel();
    }
    //#elseif MC>=1_20_02
    //$$ @Inject(method="render(Lnet/minecraft/client/gui/GuiGraphics;Lsnownee/jade/impl/ui/StyledElement;FFFFF)V",
            //$$ at=@At("HEAD"),cancellable=true,require=0)
    //$$ private void hyperion$plate(GuiGraphics graphics,@Coerce Object element,
                                 //$$ float x,float y,float width,float height,float alpha,CallbackInfo ci){
        //$$ if(element instanceof JadeTagAccess tag&&
           //$$ HudPlate.jade(graphics,tag.hyperion$jadeTag(),x,y,width,height,alpha))ci.cancel();
    //$$ }
    //#else
    //$$ // Jade 11 draws without the element, but its own BoxStyle keeps the tag.
    //$$ @Shadow private ResourceLocation tag;
    //$$ @Inject(method="render(Lnet/minecraft/client/gui/GuiGraphics;FFFF)V",at=@At("HEAD"),cancellable=true,require=0)
    //$$ private void hyperion$plate(GuiGraphics graphics,float x,float y,float width,float height,CallbackInfo ci){
        //$$ if(HudPlate.jade(graphics,tag,x,y,width,height,1f))ci.cancel();
    //$$ }
    //#endif
}
