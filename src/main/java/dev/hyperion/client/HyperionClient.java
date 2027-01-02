package dev.hyperion.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
//#if MC>=26_01_00
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//#else
//$$ import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
//#endif
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
//#if MC>=1_21_00
import net.minecraft.client.gui.screens.options.*;
//#else
//$$ import net.minecraft.client.gui.screens.*;
//#endif
import net.minecraft.network.chat.Component;

public final class HyperionClient implements ClientModInitializer {
    //#if MC>=1_21_06
    static final String GAME_VERSION=net.minecraft.SharedConstants.getCurrentVersion().name();
    //#else
    //$$ static final String GAME_VERSION=net.minecraft.SharedConstants.getCurrentVersion().getName();
    //#endif
    static final String MOD_VERSION=net.fabricmc.loader.api.FabricLoader.getInstance()
        .getModContainer("hyperion").orElseThrow().getMetadata().getVersion().getFriendlyString();
    /** Named test builds such as master-alpha.4 are shown as they are. */
    static final String VERSION_LABEL=Character.isDigit(MOD_VERSION.charAt(0))?"v"+MOD_VERSION:MOD_VERSION;
    static KeyMapping open,privacy,layout,zoom;
    static WheelBinding wheel;
    static InfoHud hud;
    public static boolean privateMode(){return preferences!=null&&preferences.enabled("privacy");}
    /** Only screenshots are cleaned; the screen itself stays complete. */
    static boolean shotOnly(){return privateMode()&&preferences.enabled("privacy_shot");}
    public static boolean hiding(){return privateMode()&&(!shotOnly()||ShotPrivacy.shooting());}
    /** The home preview stands in for the title screen: nothing of the world may draw over it. */
    public static boolean previewingMenu(){return LayoutScreen.previewingMenu();}
    /** Other mods leave room for the game's effect icons whenever the player has effects, shown or not. */
    /** Whether the top right corner is free of effect icons. */
    public static boolean noEffectIcons(){
        return hud!=null&&(!hud.vanillaEffects(Minecraft.getInstance())||hud.layout.pins.containsKey(HudPlaces.EFFECTS));
    }
    static Appearance preferences;
    //#if MC>=1_20_03
    private static final SystemToast.SystemToastId DEBUG_HIDDEN=new SystemToast.SystemToastId();
    //#else
    //$$ private static final SystemToast.SystemToastIds DEBUG_HIDDEN=SystemToast.SystemToastIds.PERIODIC_NOTIFICATION;
    //#endif
    @Override public void onInitializeClient(){
        //#if MC>=1_21_02
        preferences=new Appearance();
        //#else
        //$$ SoftAlpha.register();preferences=new Appearance();
        //#endif
        Detail.load(preferences);
        FontLibrary.load(preferences);
        hud=new InfoHud(preferences);
        hud.register();
        //#if MC>=26_03_00
        open=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion.open",
            InputConstants.Type.KEYBOARD,InputConstants.KEY_F8,KeyMapping.Category.MISC));
        //#elseif MC>=26_01_00
        //$$ open=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion.open",
            //$$ InputConstants.Type.KEYSYM,InputConstants.KEY_F8,KeyMapping.Category.MISC));
        //#elseif MC>=1_21_09
        //$$ open=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.hyperion.open",
            //$$ InputConstants.Type.KEYSYM,InputConstants.KEY_F8,KeyMapping.Category.MISC));
        //#else
        //$$ open=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.hyperion.open",
            //$$ InputConstants.Type.KEYSYM,InputConstants.KEY_F8,KeyMapping.CATEGORY_MISC));
        //#endif
        wheel=new WheelBinding();
        //#if MC>=26_01_00
        KeyMappingHelper.registerKeyMapping(wheel);
        //#else
        //$$ KeyBindingHelper.registerKeyBinding(wheel);
        //#endif
        privacy=registerKey("privacy",InputConstants.UNKNOWN.getValue());
        layout=registerKey("layout",InputConstants.UNKNOWN.getValue());
        if(!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("wi_zoom"))
            zoom=registerKey("zoom",InputConstants.UNKNOWN.getValue());
        ClientLifecycleEvents.CLIENT_STARTED.register(mc->{
            try{preferences.migrateOptions();}catch(java.io.IOException|RuntimeException e){report(e);}
            Diagnostics.settle();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->MenuBackdrop.invalidate());
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            MenuBackdrop.tick(mc);
            //#if MC>=1_20_02
            if(mc.options!=null&&mc.isGameLoadFinished()){
            //#else
            //$$ if(mc.options!=null&&(mc.getOverlay()==null)){
            //#endif
                Chords.load(mc.options);
                Chords.releaseMissing();
            }
            wheel.refresh(mc);
            if(zoom!=null)while(zoom.consumeClick()){}
            ItemAssist.tick(mc);
            hud.tick(mc);
            closeDebug(mc);
            //#if MC>=26_02_00
            while(open.consumeClick())if(mc.level!=null&&mc.gui.screen()==null&&mc.gui.overlay()==null)show(mc,null);
            //#else
            //$$ while(open.consumeClick())if(mc.level!=null&&mc.screen==null&&mc.getOverlay()==null)show(mc,null);
            //#endif
            while(privacy.consumeClick())if(available(mc)){
                preferences.set("privacy",!privateMode());
                try{preferences.save();}catch(java.io.IOException e){report(e);}
                hud.notifyUser(privateMode()?UiLang.tr("hud.privacy_on"):UiLang.tr("hud.privacy_off"));
            }
            //#if MC>=26_02_00
            while(layout.consumeClick())if(available(mc))mc.gui.setScreen(new LayoutScreen(null,hud));
            while(wheel.consumeClick())if(available(mc))mc.gui.setScreen(new WheelScreen(mc));
            //#else
            //$$ while(layout.consumeClick())if(available(mc))mc.setScreen(new LayoutScreen(null,hud));
            //$$ while(wheel.consumeClick())if(available(mc))mc.setScreen(new WheelScreen(mc));
            //#endif
        });
        ScreenEvents.AFTER_INIT.register((mc,screen,w,h)->{
            try {
                if(screen instanceof OptionsScreen) {
                    //#if MC>=26_01_00
                    var widgets=Screens.getWidgets(screen);
                    //#else
                    //$$ var widgets=Screens.getButtons(screen);
                    //#endif
                    if(widgets.stream().noneMatch(b->b.getMessage().equals(label())))widgets.add(button(mc,screen,w-75,6,69));
                }
            }catch(RuntimeException | LinkageError ex){report(ex);}
        });
    }
    /** Opening it would only swap the crosshair, since its text is hidden, so say why instead. */
    public static boolean refuseDebug(){
        var mc=Minecraft.getInstance();
        if(mc==null||mc.level==null||!hiding())return false;
        //#if MC>=26_02_00
        SystemToast.addOrUpdate(mc.gui.toastManager(),DEBUG_HIDDEN,
        //#elseif MC>=1_21_02
        //$$ SystemToast.addOrUpdate(mc.getToastManager(),DEBUG_HIDDEN,
        //#else
        //$$ SystemToast.addOrUpdate(mc.getToasts(),DEBUG_HIDDEN,
        //#endif
            Component.literal(UiLang.tr("hud.debug_hidden")),Component.literal(UiLang.tr("hud.debug_hidden.hint")));
        return true;
    }
    /** Privacy mode may also start while the debug screen is already open. */
    private static void closeDebug(Minecraft mc){
        //#if MC>=1_21_11
        if(!mc.debugEntries.isOverlayVisible()||!refuseDebug())return;
        //#elseif MC>=1_21_09
        //$$ if(!mc.debugEntries.isF3Visible()||!refuseDebug())return;
        //#elseif MC>=1_20_02
        //$$ if(!mc.getDebugOverlay().showDebugScreen()||!refuseDebug())return;
        //#else
        //$$ if(!mc.options.renderDebug||!refuseDebug())return;
        //#endif
        // Mods may turn a normal close into an animation, which never ends while the debug text is not drawn.
        //#if MC>=1_21_09
        ((dev.hyperion.client.mixin.DebugListAccess)mc.debugEntries).hyperion$visible(false);
        mc.debugEntries.rebuildCurrentList();
        //#elseif MC>=1_20_02
        //$$ ((dev.hyperion.client.mixin.DebugListAccess)mc.getDebugOverlay()).hyperion$visible(false);

        //#else
        //$$ mc.options.renderDebug=false;

        //#endif
    }
    private static boolean available(Minecraft mc){
        //#if MC>=26_02_00
        return mc.level!=null&&mc.player!=null&&mc.gui.screen()==null&&mc.gui.overlay()==null;
        //#else
        //$$ return mc.level!=null&&mc.player!=null&&mc.screen==null&&mc.getOverlay()==null;
        //#endif
    }
    private static KeyMapping registerKey(String name,int key){
        //#if MC>=26_03_00
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion."+name,
            InputConstants.Type.KEYBOARD,key,KeyMapping.Category.MISC));
        //#elseif MC>=26_01_00
        //$$ return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion."+name,
            //$$ InputConstants.Type.KEYSYM,key,KeyMapping.Category.MISC));
        //#elseif MC>=1_21_09
        //$$ return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.hyperion."+name,
            //$$ InputConstants.Type.KEYSYM,key,KeyMapping.Category.MISC));
        //#else
        //$$ return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.hyperion."+name,
            //$$ InputConstants.Type.KEYSYM,key,KeyMapping.CATEGORY_MISC));
        //#endif
    }
    /** Our own failures: configuration, saving, building a screen. */
    static void report(Throwable error){
        System.getLogger("Hyperion").log(System.Logger.Level.WARNING,"Hyperion client",error);
    }
    /** Only the reflective calls into another mod, so the diagnosis can name it. */
    static void reportIntegration(String mod,Throwable error){
        System.getLogger("Hyperion").log(System.Logger.Level.WARNING,"Hyperion integration with "+mod,error);
        Diagnostics.link(mod,error);
    }
    static void show(Minecraft mc,Screen parent){
        //#if MC>=26_02_00
        try{mc.gui.setScreen(new PanelScreen(parent,mc));}
        //#else
        //$$ try{mc.setScreen(new PanelScreen(parent,mc));}
        //#endif
        catch(RuntimeException | LinkageError e){report(e);}
    }
    private static Component label(){return Component.literal("Hyperion");}
    private static Button button(Minecraft mc,Screen screen,int x,int y,int w){
        return Button.builder(label(),b->show(mc,screen)).bounds(x,y,w,20).build();
    }
}
