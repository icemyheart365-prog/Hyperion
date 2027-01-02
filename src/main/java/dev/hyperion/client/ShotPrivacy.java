package dev.hyperion.client;

import java.lang.invoke.*;
//#if MC>=1_21_06
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
//#endif
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
//#if MC<1_21_02
//$$ import net.minecraft.client.gui.GuiGraphics;
//#endif
//#if MC>=1_21_11
import net.minecraft.resources.Identifier;
//#elseif MC>=1_21_06
//$$ import net.minecraft.resources.ResourceLocation;
//#endif

//#if MC>=1_21_06
/** Keeps everything but the vanilla HUD out of sight, all the time or only in screenshots. Render thread only. */
//#else
//$$ /** Privacy handling for 1.21.1, which has no Fabric HUD element filter. Render thread only. */
//#endif
public final class ShotPrivacy {
    //#if MC>=26_03_00
    /** Vanilla elements that stay in both modes. Anything else is hidden. */
    static final Set<Identifier> KEPT=Set.of(VanillaHudElements.MISC_OVERLAYS,VanillaHudElements.CROSSHAIR,
        VanillaHudElements.SPECTATOR_MENU,VanillaHudElements.HOTBAR,VanillaHudElements.ARMOR_BAR,
        VanillaHudElements.HEALTH_BAR,VanillaHudElements.FOOD_BAR,VanillaHudElements.AIR_BAR,
        VanillaHudElements.MOUNT_HEALTH,VanillaHudElements.INFO_BAR,VanillaHudElements.EXPERIENCE_LEVEL,
        VanillaHudElements.INFO_BAR_FOREGROUND,VanillaHudElements.HELD_ITEM_TOOLTIP,
        VanillaHudElements.SPECTATOR_TOOLTIP,VanillaHudElements.MOB_EFFECTS,VanillaHudElements.SLEEP,
        VanillaHudElements.DEMO_TIMER,VanillaHudElements.SUBTITLES);
    //#elseif MC>=26_01_00
    //$$ /** Vanilla elements that stay in both modes. Anything else is hidden. */
    //$$ static final Set<Identifier> KEPT=Set.of(VanillaHudElements.MISC_OVERLAYS,VanillaHudElements.CROSSHAIR,
        //$$ VanillaHudElements.SPECTATOR_MENU,VanillaHudElements.HOTBAR,VanillaHudElements.ARMOR_BAR,
        //$$ VanillaHudElements.HEALTH_BAR,VanillaHudElements.FOOD_BAR,VanillaHudElements.AIR_BAR,
        //$$ VanillaHudElements.MOUNT_HEALTH,VanillaHudElements.INFO_BAR,VanillaHudElements.EXPERIENCE_LEVEL,
        //$$ VanillaHudElements.HELD_ITEM_TOOLTIP,
        //$$ VanillaHudElements.SPECTATOR_TOOLTIP,VanillaHudElements.MOB_EFFECTS,VanillaHudElements.SLEEP,
        //$$ VanillaHudElements.DEMO_TIMER,VanillaHudElements.SUBTITLES);
    //#elseif MC>=1_21_11
    //$$ /** Vanilla elements that stay in both modes. Anything else is hidden. */
    //$$ static final Set<Identifier> KEPT=Set.of(VanillaHudElements.MISC_OVERLAYS,VanillaHudElements.CROSSHAIR,
        //$$ VanillaHudElements.SPECTATOR_MENU,VanillaHudElements.HOTBAR,VanillaHudElements.ARMOR_BAR,
        //$$ VanillaHudElements.HEALTH_BAR,VanillaHudElements.FOOD_BAR,VanillaHudElements.AIR_BAR,
        //$$ VanillaHudElements.MOUNT_HEALTH,VanillaHudElements.INFO_BAR,VanillaHudElements.EXPERIENCE_LEVEL,
        //$$ VanillaHudElements.HELD_ITEM_TOOLTIP,
        //$$ VanillaHudElements.SPECTATOR_TOOLTIP,VanillaHudElements.STATUS_EFFECTS,VanillaHudElements.SLEEP,
        //$$ VanillaHudElements.DEMO_TIMER,VanillaHudElements.SUBTITLES);
    //#elseif MC>=1_21_06
    //$$ /** Vanilla elements that stay in both modes. Anything else is hidden. */
    //$$ static final Set<ResourceLocation> KEPT=Set.of(VanillaHudElements.MISC_OVERLAYS,VanillaHudElements.CROSSHAIR,
        //$$ VanillaHudElements.SPECTATOR_MENU,VanillaHudElements.HOTBAR,VanillaHudElements.ARMOR_BAR,
        //$$ VanillaHudElements.HEALTH_BAR,VanillaHudElements.FOOD_BAR,VanillaHudElements.AIR_BAR,
        //$$ VanillaHudElements.MOUNT_HEALTH,VanillaHudElements.INFO_BAR,VanillaHudElements.EXPERIENCE_LEVEL,
        //$$ VanillaHudElements.HELD_ITEM_TOOLTIP,
        //$$ VanillaHudElements.SPECTATOR_TOOLTIP,VanillaHudElements.STATUS_EFFECTS,VanillaHudElements.SLEEP,
        //$$ VanillaHudElements.DEMO_TIMER,VanillaHudElements.SUBTITLES);
    //#endif
    private static final MethodHandle FABRISHOT=fabrishot();
    //#if MC>=1_21_11
    static final Identifier OWN=Identifier.fromNamespaceAndPath("hyperion","information");
    private static boolean shooting,extracting,toggled,gate,missing,masking,covered;
    //#elseif MC>=1_21_06
    //$$ static final ResourceLocation OWN=ResourceLocation.fromNamespaceAndPath("hyperion","information");
    //$$ private static boolean shooting,extracting,toggled,gate,missing,masking,covered;
    //#else
    //$$ private static boolean shooting,extracting,toggled,masking;
    //#endif
    private static Runnable pending;
    private ShotPrivacy(){}

    static boolean shooting(){return shooting;}
    //#if MC>=1_21_06
    /** Reads as F1 to other mods. The vanilla HUD checks its own field instead.
     *  A screenshot also hides toasts, name tags and the block outline; always-on privacy keeps those for play. */
    //#else
    //$$ /** Screenshots temporarily use F1. Continuous mode filters the HUD while keeping gameplay visible. */
    //#endif
    public static boolean hidesHud(){return extracting||masking;}
    static boolean masking(){return masking;}
    /** Always-on privacy, limited to the interface so that the world is drawn as usual. */
    public static void gui(Minecraft mc,Runnable draw){
        if(extracting||masking||mc.level==null||!HyperionClient.hiding()){draw.run();return;}
        //#if MC>=26_02_00
        // As with screenshots: no element filter, no HUD.
        covered=missing&&!mc.gui.hud.isHidden();
        if(covered)mc.gui.hud.toggle();
        //#elseif MC>=1_21_06
        //$$ // As with screenshots: no element filter, no HUD.
        //$$ covered=missing&&!mc.options.hideGui;
        //$$ if(covered)mc.options.hideGui=!mc.options.hideGui;
        //#endif
        masking=true;
        try{draw.run();}finally{
            masking=false;
            //#if MC>=26_02_00
            if(covered){covered=false;mc.gui.hud.toggle();}
            //#elseif MC>=1_21_06
            //$$ if(covered){covered=false;mc.options.hideGui=!mc.options.hideGui;}
            //#endif
        }
    }
    /** Toasts stay readable, as one of them explains why F3 is blocked. */
    //#if MC>=1_21_02
    public static void toasts(Runnable draw){
    //#else
    //$$ public static void toasts(GuiGraphics graphics,Runnable draw){
    //#endif
        // The home preview stands in for the title screen, so nothing of the world may draw over it.
        // Only the drawing is skipped: a toast raised here still runs out its own time.
        if(LayoutScreen.previewingMenu()){
            //#if MC<1_21_02
            // Up to 1.21.1 one method does all of it: it takes the toasts off the queue, starts their
            // time and plays their sound. So it has to run, and an empty scissor is what keeps it off
            // the screen; leaving it out would hold a toast raised here until the preview ends.
            //$$ graphics.enableScissor(0,0,0,0);
            //$$ try{draw.run();}finally{graphics.disableScissor();}
            //#endif
            return;
        }
        //#if MC<1_21_06
        //$$ if(shooting)return;
        //#endif
        if(!masking){draw.run();return;}
        //#if MC>=26_02_00
        var hud=Minecraft.getInstance().gui.hud;
        //#elseif MC>=1_21_06
        //$$ var hud=Minecraft.getInstance().options;
        //#endif
        masking=false;
        //#if MC>=26_02_00
        if(covered)hud.toggle();
        try{draw.run();}finally{
            if(covered)hud.toggle();
            masking=true;
        }
        //#elseif MC>=1_21_06
        //$$ if(covered)hud.hideGui=!hud.hideGui;
        //$$ try{draw.run();}finally{
            //$$ if(covered)hud.hideGui=!hud.hideGui;
            //$$ masking=true;
        //$$ }
        //#else
        //$$ try{draw.run();}finally{masking=true;}
        //#endif
    }
    //#if MC>=1_21_06
    /** Runs with our own element. The filter sees every element first, so by now it has been called or is not there. */
    static void verify(){
        if(gate||missing)return;
        missing=true;
        System.getLogger("Hyperion").log(System.Logger.Level.WARNING,
            "Fabric's HUD internals have changed. Privacy mode hides the whole HUD instead of other mods' elements only.");
    }

    //#endif
    /** Holds a screenshot back until a clean frame has been drawn. */
    public static boolean defer(Minecraft mc,Runnable capture){
        if(shooting||mc.level==null||!HyperionClient.shotOnly())return false;
        pending=capture;
        return true;
    }
    public static void frame(Minecraft mc,Runnable draw){
        if(shooting){draw.run();return;}
        shooting=pending!=null||HyperionClient.shotOnly()&&fabrishotActive();
        if(!shooting){draw.run();return;}
        try{
            // Without the element filter, hide the whole HUD rather than leak part of it.
            //#if MC>=26_02_00
            if(!gate&&!mc.gui.hud.isHidden()){mc.gui.hud.toggle();toggled=true;}
            //#elseif MC>=1_21_06
            //$$ if(!gate&&!mc.options.hideGui){mc.options.hideGui=!mc.options.hideGui;toggled=true;}
            //#else
            //$$ if(!mc.options.hideGui){mc.options.hideGui=true;toggled=true;}
            //#endif
            extracting=true;
            draw.run();
        }finally{
            extracted(mc);
            shooting=false;
        }
    }
    /** The frame is collected; restore F1 before anything else looks at it. */
    public static void extracted(Minecraft mc){
        extracting=false;
        //#if MC>=26_02_00
        if(toggled){toggled=false;mc.gui.hud.toggle();}
        //#elseif MC>=1_21_06
        //$$ if(toggled){toggled=false;mc.options.hideGui=!mc.options.hideGui;}
        //#else
        //$$ if(toggled){toggled=false;mc.options.hideGui=false;}
        //#endif
    }
    public static void rendered(Minecraft mc){
        if(!shooting||pending==null)return;
        var capture=pending;
        pending=null;
        capture.run();
    }
    //#if MC>=1_21_11
    /** Called for every element of every frame, which also proves that the filter is in place. */
    public static boolean blocked(Identifier root,Identifier layer){
        gate=true;
        if(LayoutScreen.previewingMenu())return true;
        if(!hidesHud()||masking&&OWN.equals(layer))return false;
        return !(root.equals(layer)&&KEPT.contains(root));
    }

    //#elseif MC>=1_21_06
    //$$ /** Called for every element of every frame, which also proves that the filter is in place. */
    //$$ public static boolean blocked(ResourceLocation root,ResourceLocation layer){
        //$$ gate=true;
        //$$ if(LayoutScreen.previewingMenu())return true;
        //$$ if(!hidesHud()||masking&&OWN.equals(layer))return false;
        //$$ return !(root.equals(layer)&&KEPT.contains(root));
    //$$ }

    //#endif
    private static MethodHandle fabrishot(){
        if(!FabricLoader.getInstance().isModLoaded("fabrishot"))return null;
        try{
            return MethodHandles.publicLookup().findStatic(Class.forName("me.ramidzkh.fabrishot.Fabrishot"),
                "isInCapture",MethodType.methodType(boolean.class));
        }catch(ReflectiveOperationException | LinkageError e){HyperionClient.reportIntegration("fabrishot",e);return null;}
    }
    private static boolean fabrishotActive(){
        if(FABRISHOT==null)return false;
        try{return (boolean)FABRISHOT.invokeExact();}
        catch(Throwable e){return false;}
    }
}
