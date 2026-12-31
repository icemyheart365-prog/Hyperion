package dev.hyperion.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.network.chat.Component;

public final class HyperionClient implements ClientModInitializer {
    static final String GAME_VERSION=net.minecraft.SharedConstants.getCurrentVersion().name();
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
    /** Other mods leave room for the game's effect icons whenever the player has effects, shown or not. */
    /** Whether the top right corner is free of effect icons. */
    public static boolean noEffectIcons(){
        return hud!=null&&(!hud.vanillaEffects(Minecraft.getInstance())||hud.layout.pins.containsKey(HudPlaces.EFFECTS));
    }
    static Appearance preferences;
    private static final SystemToast.SystemToastId DEBUG_HIDDEN=new SystemToast.SystemToastId();
    @Override public void onInitializeClient(){
        preferences=new Appearance();
        Detail.load(preferences);
        FontLibrary.load(preferences);
        hud=new InfoHud(preferences);
        hud.register();
        open=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion.open",
            InputConstants.Type.KEYBOARD,InputConstants.KEY_F8,KeyMapping.Category.MISC));
        wheel=new WheelBinding();
        KeyMappingHelper.registerKeyMapping(wheel);
        privacy=registerKey("privacy",InputConstants.UNKNOWN.getValue());
        layout=registerKey("layout",InputConstants.UNKNOWN.getValue());
        if(!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("wi_zoom"))
            zoom=registerKey("zoom",InputConstants.UNKNOWN.getValue());
        ClientLifecycleEvents.CLIENT_STARTED.register(mc->{
            try{preferences.migrateOptions();}catch(java.io.IOException|RuntimeException e){report(e);}
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->MenuBackdrop.invalidate());
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            MenuBackdrop.tick(mc);
            StartupReport.tick(mc,preferences);
            if(mc.options!=null&&mc.isGameLoadFinished()){
                Chords.load(mc.options);
                Chords.releaseMissing();
            }
            wheel.refresh(mc);
            if(zoom!=null)while(zoom.consumeClick()){}
            ItemAssist.tick(mc);
            hud.tick(mc);
            closeDebug(mc);
            while(open.consumeClick())if(mc.level!=null&&mc.gui.screen()==null&&mc.gui.overlay()==null)show(mc,null);
            while(privacy.consumeClick())if(available(mc)){
                preferences.set("privacy",!privateMode());
                try{preferences.save();}catch(java.io.IOException e){report(e);}
                hud.notifyUser(privateMode()?UiLang.tr("hud.privacy_on"):UiLang.tr("hud.privacy_off"));
            }
            while(layout.consumeClick())if(available(mc))mc.gui.setScreen(new LayoutScreen(null,hud));
            while(wheel.consumeClick())if(available(mc))mc.gui.setScreen(new WheelScreen(mc));
        });
        ScreenEvents.AFTER_INIT.register((mc,screen,w,h)->{
            try {
                if(screen instanceof OptionsScreen) {
                    var widgets=Screens.getWidgets(screen);
                    if(widgets.stream().noneMatch(b->b.getMessage().equals(label())))widgets.add(button(mc,screen,w-75,6,69));
                }
            }catch(RuntimeException | LinkageError ex){report(ex);}
        });
    }
    /** Opening it would only swap the crosshair, since its text is hidden, so say why instead. */
    public static boolean refuseDebug(){
        var mc=Minecraft.getInstance();
        if(mc==null||mc.level==null||!hiding())return false;
        SystemToast.addOrUpdate(mc.gui.toastManager(),DEBUG_HIDDEN,
            Component.literal(UiLang.tr("hud.debug_hidden")),Component.literal(UiLang.tr("hud.debug_hidden.hint")));
        return true;
    }
    /** Privacy mode may also start while the debug screen is already open. */
    private static void closeDebug(Minecraft mc){
        if(!mc.debugEntries.isOverlayVisible()||!refuseDebug())return;
        // Mods may turn a normal close into an animation, which never ends while the debug text is not drawn.
        ((dev.hyperion.client.mixin.DebugListAccess)mc.debugEntries).hyperion$visible(false);
        mc.debugEntries.rebuildCurrentList();
    }
    private static boolean available(Minecraft mc){
        return mc.level!=null&&mc.player!=null&&mc.gui.screen()==null&&mc.gui.overlay()==null;
    }
    private static KeyMapping registerKey(String name,int key){
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hyperion."+name,
            InputConstants.Type.KEYBOARD,key,KeyMapping.Category.MISC));
    }
    static void report(Throwable error){
        System.getLogger("Hyperion").log(System.Logger.Level.WARNING,"Hyperion client integration",error);
    }
    static void show(Minecraft mc,Screen parent){
        try{mc.gui.setScreen(new PanelScreen(parent,mc));}
        catch(RuntimeException | LinkageError e){report(e);}
    }
    private static Component label(){return Component.literal("Hyperion");}
    private static Button button(Minecraft mc,Screen screen,int x,int y,int w){
        return Button.builder(label(),b->show(mc,screen)).bounds(x,y,w,20).build();
    }
}
