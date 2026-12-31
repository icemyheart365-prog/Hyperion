package dev.hyperion.client.mixin.jade;

import dev.hyperion.client.JadePlace;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our layout editor counts as Jade's own. */
@Pseudo
@Mixin(targets="snownee.jade.gui.PreviewOptionsScreen",remap=false)
abstract class JadeExampleMixin {
    @Inject(method="isAdjustingPosition",at=@At("HEAD"),cancellable=true,require=0)
    private static void hyperion$example(CallbackInfoReturnable<Boolean> cir){
        if(JadePlace.editing())cir.setReturnValue(true);
    }
}
