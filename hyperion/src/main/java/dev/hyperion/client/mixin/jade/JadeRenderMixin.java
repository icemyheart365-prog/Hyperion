package dev.hyperion.client.mixin.jade;

import dev.hyperion.client.JadePlace;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="snownee.jade.overlay.OverlayRenderer",remap=false)
abstract class JadeRenderMixin {
    @Inject(method="renderOverlay478757",at=@At("HEAD"),cancellable=true,require=0)
    private static void hyperion$once(CallbackInfo ci){if(JadePlace.covered())ci.cancel();}
}
