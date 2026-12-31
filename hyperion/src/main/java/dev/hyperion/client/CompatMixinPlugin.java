package dev.hyperion.client;

import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;

public final class CompatMixinPlugin implements IMixinConfigPlugin {
    private boolean jade,vox,malilib;
    @Override public List<String> getMixins(){
        var mixins=new ArrayList<String>();
        var loader=FabricLoader.getInstance();
        if(vox)return loader.isModLoaded("voxlumen")?List.of("VoxScreenMixin","VoxPreviewMixin",
            "VoxLibraryMixin","VoxTransferMixin"):List.of();
        if(malilib)return loader.isModLoaded("malilib")?List.of("EffectOffsetMixin"):List.of();
        if(jade)return loader.isModLoaded("jade")?List.of("JadeTagAccess","JadeStyleMixin","JadeBoxMixin","JadeRectAccess",
            "JadeRenderMixin","JadeExampleMixin"):List.of();
        if(loader.isModLoaded("xaerominimap"))mixins.addAll(List.of("MapPositionMixin","MapLabelsMixin",
            "MapPrivacyMixin","WaypointPrivacyMixin","MapEffectsMixin","MiniTextureMixin","MiniFrameMixin","MiniTextMixin"));
        if(loader.isModLoaded("xaeroworldmap"))mixins.addAll(List.of("AtlasScreenMixin","AtlasButtonMixin","AtlasLabelMixin"));
        return mixins;
    }
    @Override public void onLoad(String pkg){jade=pkg.endsWith(".jade");vox=pkg.endsWith(".voxlumen");malilib=pkg.endsWith(".malilib");}
    @Override public String getRefMapperConfig(){return null;}
    @Override public boolean shouldApplyMixin(String target,String mixin){return true;}
    @Override public void acceptTargets(Set<String> own,Set<String> others){}
    @Override public void preApply(String target,ClassNode node,String mixin,IMixinInfo info){}
    @Override public void postApply(String target,ClassNode node,String mixin,IMixinInfo info){}
}
