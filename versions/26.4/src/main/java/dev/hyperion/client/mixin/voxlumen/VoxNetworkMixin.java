package dev.hyperion.client.mixin.voxlumen;

import java.net.HttpURLConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep slow HTTP stream shutdown off VoxLumen's render-thread cancel action. */
@Pseudo
@Mixin(targets="dev.voxlumen.RuntimeLibraries",remap=false)
abstract class VoxNetworkMixin {
    @Redirect(
        method="cancelDownload(Ldev/voxlumen/RuntimeLibraries$Pack;)V",
        at=@At(value="INVOKE",target="Ljava/net/HttpURLConnection;disconnect()V",remap=false),
        remap=false,
        require=0
    )
    private static void hyperion$disconnectOffRenderThread(HttpURLConnection connection){
        Thread.startVirtualThread(()->{
            try{connection.disconnect();}
            catch(Throwable ignored){}
        });
    }
}
