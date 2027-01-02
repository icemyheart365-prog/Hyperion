package dev.hyperion.client;

import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;

public final class CompatMixinPlugin implements IMixinConfigPlugin {
    /** Mixins by config package and the mod they are for. */
    private static final Map<String,Map<String,List<String>>> MIXINS=Map.of(
        "voxlumen",Map.of("voxlumen",List.of("VoxScreenMixin","VoxPreviewMixin","VoxLibraryMixin","VoxTransferMixin"
            //#if MC>=26_04_00
            ,"VoxNetworkMixin"
            //#endif
        )),
        "malilib",Map.of("malilib",List.of("EffectOffsetMixin")),
        "jade",Map.of("jade",List.of("JadeTagAccess","JadeStyleMixin","JadeBoxMixin","JadeRectAccess"
            //#if MC<1_20_02
            // Jade 11 draws the main background outside any BoxStyle.
            //$$ ,"JadeMainBoxMixin"
            //#endif
        )),
        "xaero",Map.of("xaerominimap",List.of("MapPositionMixin","MapLabelsMixin",
            //#if MC>=1_21_06
            "MapPrivacyMixin","WaypointPrivacyMixin","MapEffectsMixin","MiniTextureMixin","MiniFrameMixin","MiniTextMixin"),
            //#else
            //$$ "MapPrivacyMixin","WaypointPrivacyMixin","MapEffectsMixin","MiniFrameMixin","MiniTextMixin"),
            //#endif
            "xaeroworldmap",List.of("AtlasScreenMixin","AtlasButtonMixin","AtlasLabelMixin")));
    private Map<String,List<String>> own=Map.of();
    /** The mod a mixin such as jade.JadeBoxMixin is for, or an empty string. */
    static String owner(String mixin){
        int dot=mixin.indexOf('.');
        if(dot<0)return "";
        for(var group:MIXINS.getOrDefault(mixin.substring(0,dot),Map.of()).entrySet())
            if(group.getValue().contains(mixin.substring(dot+1)))return group.getKey();
        return "";
    }
    @Override public List<String> getMixins(){
        var mixins=new ArrayList<String>();
        own.forEach((mod,names)->{if(FabricLoader.getInstance().isModLoaded(mod))mixins.addAll(names);});
        return mixins;
    }
    @Override public void onLoad(String pkg){
        own=MIXINS.getOrDefault(pkg.substring(pkg.lastIndexOf('.')+1),Map.of());
        Diagnostics.start();
    }
    @Override public String getRefMapperConfig(){return null;}
    @Override public boolean shouldApplyMixin(String target,String mixin){return true;}
    @Override public void acceptTargets(Set<String> own,Set<String> others){}
    @Override public void preApply(String target,ClassNode node,String mixin,IMixinInfo info){}
    /** Only a mixin that got this far is worth checking in the bytecode. */
    @Override public void postApply(String target,ClassNode node,String mixin,IMixinInfo info){
        Diagnostics.applied(mixin,target);
    }
}
