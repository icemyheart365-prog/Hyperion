package dev.hyperion.client;

import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;

public final class LegacyMixinPlugin implements IMixinConfigPlugin {
    private static final Set<String> TEXT=Set.of("GameFontMixin","TextShadowMixin","GlyphFilterMixin",
        "MatrixTextMixin","BuilderAccess","ShapeMixin","LanguageOrderMixin","MeasureMixin");
    private boolean external;
    @Override public void onLoad(String pkg){external=FabricLoader.getInstance().isModLoaded("modernui");Diagnostics.start();}
    @Override public boolean shouldApplyMixin(String target,String name){
        if(!external||!TEXT.contains(name.substring(name.lastIndexOf('.')+1)))return true;
        Diagnostics.skipped(name,"已安装 Modern UI");
        return false;
    }
    @Override public List<String> getMixins(){return List.of();}
    @Override public String getRefMapperConfig(){return null;}
    @Override public void acceptTargets(Set<String> own,Set<String> others){}
    @Override public void preApply(String target,ClassNode node,String mixin,IMixinInfo info){}
    /** Only a mixin that got this far is worth checking in the bytecode. */
    @Override public void postApply(String target,ClassNode node,String mixin,IMixinInfo info){
        Diagnostics.applied(mixin,target);
    }
}
