package dev.hyperion.client;

import java.lang.reflect.*;
import java.util.*;
//#if MC>=1_21_06
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
//#endif
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.client.Minecraft;
//#if MC>=26_01_00
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
//#elseif MC>=1_21_11
//$$ import net.minecraft.client.gui.GuiGraphics;
//$$ import net.minecraft.resources.Identifier;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//$$ import net.minecraft.resources.ResourceLocation;
//#endif
import static dev.hyperion.client.HudLayout.*;

/** Detail Armor Bar Reconstructed keeps its own placements. They are edited there, never copied into our settings. */
final class DetailArmor {
    static final String DURABILITY="detail_durability",ARMOR="detail_armor";
    static final List<String> KEYS=List.of(DURABILITY,ARMOR);
    //#if MC>=1_21_11
    static final Identifier LAYER=Identifier.fromNamespaceAndPath("detailab","durability_hud");
    //#elseif MC>=1_21_00
    //$$ static final ResourceLocation LAYER=ResourceLocation.fromNamespaceAndPath("detailab","durability_hud");
    //#else
    //$$ static final ResourceLocation LAYER=new ResourceLocation("detailab","durability_hud");
    //#endif
    /** The mod's own editor goes up to 300%. */
    static final int LIMIT=300;
    private static final boolean installed=FabricLoader.getInstance().isModLoaded("detailabreconst");
    private static boolean unavailable=!installed;
    private static boolean outdated;
    private static Api api;
    private DetailArmor(){}

    private record Api(Method config,Method options,Method save,Field enabled,Field hud,Field armor,Object defaults,
            Object bar,Method barPreview,int barWidth,int barHeight,
            Method anchor,Method scale,Method at,Method resolve,Method x,Method y,Method width,Method height,
            Method previewWidth,Method previewHeight,Method preview){
        static Api load() throws ReflectiveOperationException {
            var config=type("com.redlimerl.detailab.config.DetailArmorBarConfig");
            var options=type("com.redlimerl.detailab.config.DetailArmorBarConfig$Options");
            var place=type("dev.eclipseui.api.hud.HudPlacement");
            var area=type("dev.eclipseui.util.Dim2i");
            var view=type("com.redlimerl.detailab.render.DurabilityHud");
            var bar=type("com.redlimerl.detailab.render.ArmorBarRenderer");
            return new Api(type("com.redlimerl.detailab.DetailArmorBar").getMethod("getConfig"),
                config.getMethod("getOptions"),config.getMethod("save"),
                options.getField("toggleDurabilityOverlay"),options.getField("durabilityHudPlacement"),
                options.getField("armorBarPlacement"),options.getField("DEFAULT").get(null),
                //#if MC>=26_01_00
                bar.getField("INSTANCE").get(null),bar.getMethod("renderPreview",GuiGraphicsExtractor.class),
                //#else
                //$$ bar.getField("INSTANCE").get(null),bar.getMethod("renderPreview",GuiGraphics.class),
                //#endif
                bar.getField("WIDTH").getInt(null),bar.getField("HEIGHT").getInt(null),
                place.getMethod("anchor"),place.getMethod("scale"),
                place.getMethod("at",int.class,int.class,int.class,int.class,int.class,int.class,float.class),
                place.getMethod("resolve",int.class,int.class,int.class,int.class),
                area.getMethod("x"),area.getMethod("y"),area.getMethod("width"),area.getMethod("height"),
                view.getMethod("getPreviewWidth"),view.getMethod("getPreviewHeight"),
                //#if MC>=26_01_00
                view.getMethod("renderPreview",GuiGraphicsExtractor.class));
                //#else
                //$$ view.getMethod("renderPreview",GuiGraphics.class));
                //#endif
        }
        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(name,true,DetailArmor.class.getClassLoader());
        }
        Object current() throws ReflectiveOperationException {return options.invoke(config.invoke(null));}
        Field place(String key){return key.equals(ARMOR)?armor:hud;}
        int width(String key) throws ReflectiveOperationException {return key.equals(ARMOR)?barWidth:(int)previewWidth.invoke(null);}
        int height(String key) throws ReflectiveOperationException {return key.equals(ARMOR)?barHeight:(int)previewHeight.invoke(null);}
        boolean automatic(Object placement) throws ReflectiveOperationException {
            return ((Enum<?>)anchor.invoke(placement)).name().equals("AUTO");
        }
    }
    private interface Call<T>{T run(Api api) throws ReflectiveOperationException;}
    private static <T> T call(T fallback,Call<T> action){
        if(unavailable)return fallback;
        try{
            if(api==null)api=Api.load();
            return action.run(api);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){
            unavailable=true;
            if(api==null&&installed&&expected(e))outdated=true;
            else HyperionClient.reportIntegration("detailabreconst",e);
            return fallback;
        }
    }
    /**
     * Two reasons to step aside without a word: the mod is older than the placements, or EclipseUI, which
     * holds them, is not installed. A class of EclipseUI missing while EclipseUI is loaded is neither: its
     * own interface moved, so that one is reported with the name it looked for, as is anything else.
     */
    private static boolean expected(Throwable e){
        if(!placeable())return true;
        if(!(e instanceof ClassNotFoundException||e instanceof NoClassDefFoundError))return false;
        return String.valueOf(e.getMessage()).replace('/','.').startsWith("dev.eclipseui.")
            &&!FabricLoader.getInstance().isModLoaded("eclipseui");
    }
    /** Detail Armor Bar 5.5 brought the placements this reads. */
    private static boolean placeable(){
        var mod=FabricLoader.getInstance().getModContainer("detailabreconst");
        if(mod.isEmpty())return false;
        try{
            return VersionPredicate.parse(">=5.5.0-").test(mod.get().getMetadata().getVersion());
        }catch(VersionParsingException parsing){
            // An unreadable version says nothing about the placements, so let a failure speak for itself.
            return true;
        }
    }

    /** Installed, but too old to place its HUD: Detail Armor Bar 5.5 and EclipseUI brought that. */
    static boolean outdated(){
        if(installed&&!unavailable)placements();
        return outdated;
    }
    /** Which of ours an element of the HUD is, or null. */
    //#if MC>=1_21_11
    static String key(Identifier layer){
        return LAYER.equals(layer)?DURABILITY:VanillaHudElements.ARMOR_BAR.equals(layer)?ARMOR:null;
    //#elseif MC>=1_21_06
    //$$ static String key(ResourceLocation layer){
        //$$ return LAYER.equals(layer)?DURABILITY:VanillaHudElements.ARMOR_BAR.equals(layer)?ARMOR:null;
    //#else
    //$$ static String key(ResourceLocation layer){
        //$$ return LAYER.equals(layer)?DURABILITY:"minecraft:armor_bar".equals(layer.toString())?ARMOR:null;
    //#endif
    }
    /** The durability HUD while it is on, and the armor bar while it is not part of the hotbar. */
    static Map<String,Object> placements(){
        return call(Map.of(),a->{
            var options=a.current();
            var map=new LinkedHashMap<String,Object>();
            if(a.enabled.getBoolean(options))map.put(DURABILITY,a.hud.get(options));
            if(!a.automatic(a.armor.get(options)))map.put(ARMOR,a.armor.get(options));
            return map;
        });
    }
    static Object standard(String key){return call(null,a->a.place(key).get(a.defaults));}
    /** Once the armor bar is anchored to the screen in the mod's own editor, it no longer belongs to the hotbar. */
    static boolean armorPlaced(){
        return call(false,a->!a.automatic(a.armor.get(a.current())));
    }
    /** Whether the armor bar goes back to the hotbar once this is saved. */
    static boolean automatic(Object placement){return placement!=null&&call(false,a->a.automatic(placement));}
    static int percent(Object placement){
        return call(100,a->Math.round((float)a.scale.invoke(placement)*100));
    }
    /** Null when the hotbar decides where it goes. */
    static Box box(String key,Object placement,float k,int width,int height){
        return call(null,a->{
            if(a.automatic(placement))return null;
            var area=a.resolve.invoke(placement,width,height,a.width(key),a.height(key));
            return new Box(key,(int)a.x.invoke(area)/k,(int)a.y.invoke(area)/k,
                (int)a.width.invoke(area)/k,(int)a.height.invoke(area)/k,(float)a.scale.invoke(placement)/k);
        });
    }
    static Object move(String key,Object placement,float left,float top,float k,int width,int height,int percent){
        return call(placement,a->{
            float scale=percent(placement)==percent?(float)a.scale.invoke(placement):percent*.01f;
            return a.at.invoke(null,Math.round(left*k),Math.round(top*k),width,height,
                a.width(key),a.height(key),scale);
        });
    }
    static void draw(Canvas c,Box box){
        c.translate(box.x(),box.y());
        try{
            //#if MC>=1_21_06
            c.g.pose().scale(box.zoom());
            //#else
            //$$ LegacyPose.of(c.g).scale(box.zoom());
            //#endif
            call(null,a->box.key().equals(ARMOR)?a.barPreview.invoke(a.bar,c.g):a.preview.invoke(null,c.g));
        }finally{c.restore();}
    }
    static boolean save(Map<String,Object> placements){
        return call(false,a->{
            var options=a.current();
            for(var entry:placements.entrySet())a.place(entry.getKey()).set(options,entry.getValue());
            a.save.invoke(a.config.invoke(null));
            return true;
        });
    }
}
