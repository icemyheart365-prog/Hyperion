package dev.hyperion.client;

import net.minecraft.client.Minecraft;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.Screen;
import static dev.hyperion.client.HudLayout.*;

/** Only retain the map's on-screen extent. Coordinates and waypoint data stay with Xaero. */
public final class XaeroHud {
    private static final boolean JEI=FabricLoader.getInstance().isModLoaded("jei");
    private static final boolean WORLD=FabricLoader.getInstance().isModLoaded("xaeroworldmap");
    private static int x,y,width,height,size,lines,age;
    private static float lineHeight;
    private static java.lang.reflect.Method displayId;
    private static boolean lookupFailed;
    static float unit(){return lineHeight*.1f;}
    static int size(){return size;}
    public static boolean mini(){return HyperionClient.preferences!=null&&HyperionClient.preferences.enabled("mini_style");}
    public static boolean atlas(){return WORLD&&HyperionClient.preferences!=null&&HyperionClient.preferences.enabled("atlas_style");}
    public static boolean redundant(Object display){
        if(!mini()||lookupFailed||!HyperionClient.preferences.enabled("coordinates"))return false;
        var mc=Minecraft.getInstance();
        //#if MC>=1_21_11
        if(mc.level==null||mc.player==null||mc.showOnlyReducedInfo()||mc.debugEntries.isOverlayVisible())return false;
        //#elseif MC>=1_21_09
        //$$ if(mc.level==null||mc.player==null||mc.showOnlyReducedInfo()||mc.debugEntries.isF3Visible())return false;
        //#elseif MC>=1_20_02
        //$$ if(mc.level==null||mc.player==null||mc.showOnlyReducedInfo()||mc.getDebugOverlay().showDebugScreen())return false;
        //#else
        //$$ if(mc.level==null||mc.player==null||mc.showOnlyReducedInfo()||mc.options.renderDebug)return false;
        //#endif
        try{
            if(displayId==null)displayId=display.getClass().getMethod("getId");
            return "coords".equals(displayId.invoke(display));
        }catch(ReflectiveOperationException|RuntimeException e){lookupFailed=true;HyperionClient.reportIntegration("xaerominimap",e);return false;}
    }
    private XaeroHud(){}

    public static void position(int left,int top,int screenW,int screenH,int box,float ratio){
        x=left;y=top;width=screenW;height=screenH;size=box;
        lineHeight=10f*ratio;
        lines=age=0;
    }
    public static void labels(int count){lines+=count;}
    static void tick(Minecraft mc){
        if(mc.level==null||HyperionClient.hiding()){size=0;return;}
        // Xaero can hide the map under screens. Retain its last footprint for the layout editor.
        //#if MC>=26_02_00
        if(size>0&&mc.gui.screen()==null&&++age>3)size=0;
        //#else
        //$$ if(size>0&&mc.screen==null&&++age>3)size=0;
        //#endif
    }
    static Box bounds(float w,float h){
        if(size<=0||width<=0||height<=0||HyperionClient.hiding())return null;
        float sx=w/width,sy=h/height;
        return labelled(x,y,size,sx,sy);
    }
    /** The same for the place that is being edited. */
    static Box bounds(float w,float h,HudLayout layout){
        if(!(layout.foreign.get(XaeroMap.KEY) instanceof XaeroMap.Place place))return bounds(w,h);
        var win=Minecraft.getInstance().getWindow();
        int width=win.getGuiScaledWidth(),height=win.getGuiScaledHeight();
        var box=XaeroMap.box(place,1,width,height);
        return box==null?bounds(w,h):labelled(box.x(),box.y(),box.w(),w/width,h/height);
    }
    private static Box labelled(float x,float y,float size,float sx,float sy){
        float extra=Math.min(height,lines*lineHeight);
        float top=y+size*.5f>=.5f*Minecraft.getInstance().getWindow().getGuiScaledHeight()?y-extra:y;
        return new Box(XaeroMap.KEY,x*sx-4,top*sy-4,size*sx+8,(size+extra)*sy+8,1);
    }
    static boolean coversHud(Screen screen){
        if(screen==null)return false;
        String type=screen.getClass().getName();
        return WORLD&&type.startsWith("xaero.map.gui.")
            ||JEI&&(screen instanceof AbstractContainerScreen<?>||type.startsWith("mezz.jei.")
                ||type.startsWith("net.mezzdev.config.gui."));
    }
}
