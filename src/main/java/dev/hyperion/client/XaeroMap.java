package dev.hyperion.client;

import java.lang.reflect.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
//#if MC>=1_21_11
import net.minecraft.resources.Identifier;
//#else
//$$ import net.minecraft.resources.ResourceLocation;
//#endif
import static dev.hyperion.client.HudLayout.*;

/** Xaero's Minimap keeps its own place and size. They are edited there, never copied into our settings. */
final class XaeroMap {
    static final String KEY="xaerominimap";
    static final int MIN=55,MAX=250;
    /** The frame around the map, in the units of its size. */
    private static final int FRAME=18;
    //#if MC>=1_21_11
    private static final Identifier MODULE=Identifier.fromNamespaceAndPath("xaerominimap","minimap");
    //#elseif MC>=1_21_00
    //$$ private static final ResourceLocation MODULE=ResourceLocation.fromNamespaceAndPath("xaerominimap","minimap");
    //#else
    //$$ private static final ResourceLocation MODULE=new ResourceLocation("xaerominimap","minimap");
    //#endif
    private static boolean unavailable=!FabricLoader.getInstance().isModLoaded("xaerominimap");
    private static Api api;
    private XaeroMap(){}

    /** Distances in GUI pixels from the sides it is attached to. A size of 0 lets Xaero choose. */
    record Place(int x,int y,boolean centered,boolean right,boolean bottom,int size){}
    private record Api(Field mod,Method hud,Method modules,Method module,Method active,Method transform,Method copy,Method place,
            Field x,Field y,Field centered,Field right,Field bottom,Field old,Method settings,Method saveSettings,
            Method configs,Method client,Method effective,Method raw,Method profile,Method set,Method profiles,Method saveProfile,
            Object size,Method automatic,Method scale){
        static Api load() throws ReflectiveOperationException {
            var mod=type("xaero.common.HudMod");
            var hud=type("xaero.hud.Hud");
            var modules=type("xaero.hud.module.ModuleManager");
            var module=type("xaero.hud.module.HudModule");
            var transform=type("xaero.hud.module.ModuleTransform");
            var channel=type("xaero.lib.common.config.channel.ConfigChannel");
            var client=type("xaero.lib.client.config.ClientConfigManager");
            var profile=type("xaero.lib.common.config.profile.ConfigProfile");
            var profiles=type("xaero.lib.common.config.profile.io.ConfigProfileManagerIO");
            var option=type("xaero.lib.common.config.option.ConfigOption");
            return new Api(mod.getField("INSTANCE"),mod.getMethod("getHud"),hud.getMethod("getModuleManager"),
                //#if MC>=1_21_11
                modules.getMethod("get",Identifier.class),module.getMethod("isActive",client),
                //#else
                //$$ modules.getMethod("get",ResourceLocation.class),module.getMethod("isActive",client),
                //#endif
                module.getMethod("getConfirmedTransform"),transform.getMethod("copy"),module.getMethod("setTransform",transform),
                transform.getField("x"),transform.getField("y"),transform.getField("centered"),
                transform.getField("fromRight"),transform.getField("fromBottom"),transform.getField("fromOldSystem"),
                mod.getMethod("getSettings"),type("xaero.common.settings.ModSettings").getMethod("saveSettings"),
                mod.getMethod("getHudConfigs"),channel.getMethod("getClientConfigManager"),
                client.getMethod("getEffective",option),client.getMethod("getRaw",option),
                client.getMethod("getCurrentProfile"),profile.getMethod("set",option,Object.class),
                channel.getMethod("getClientConfigProfileIO"),profiles.getMethod("save",profile),
                type("xaero.hud.minimap.common.config.option.MinimapProfiledConfigOptions").getField("SIZE").get(null),
                type("xaero.hud.minimap.config.util.MinimapConfigClientUtils").getMethod("getAutoMinimapSize"),
                type("xaero.hud.gui.util.GuiUtils").getMethod("getMinimapScale",client));
        }
        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(name,true,XaeroMap.class.getClassLoader());
        }
        Object instance() throws ReflectiveOperationException {return mod.get(null);}
        Object channel() throws ReflectiveOperationException {return configs.invoke(instance());}
        Object config() throws ReflectiveOperationException {return client.invoke(channel());}
        Object map() throws ReflectiveOperationException {return module.invoke(modules.invoke(hud.invoke(instance())),MODULE);}
        int chosen() throws ReflectiveOperationException {return raw.invoke(config(),size) instanceof Integer value?value:0;}
        int used() throws ReflectiveOperationException {return (int)effective.invoke(config(),size);}
        /** Servers can prescribe the size. Then ours would be saved without any effect. */
        boolean locked() throws ReflectiveOperationException {return chosen()!=used();}
    }
    private interface Call<T>{T run(Api api) throws ReflectiveOperationException;}
    private static <T> T call(T fallback,Call<T> action){
        if(unavailable)return fallback;
        try{
            if(api==null)api=Api.load();
            return action.run(api);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){
            unavailable=true;HyperionClient.reportIntegration("xaerominimap",e);
            return fallback;
        }
    }

    /** Null while the map is off, hidden for privacy or cannot be read. */
    static Place placement(){
        return HyperionClient.hiding()?null:call(null,a->{
            if(a.instance()==null)return null;
            var module=a.map();
            if(module==null||!(boolean)a.active.invoke(module,a.config()))return null;
            var at=a.transform.invoke(module);
            // Xaero converts places from its old versions when it first draws them.
            if(a.old.getBoolean(at))return null;
            return new Place(a.x.getInt(at),a.y.getInt(at),a.centered.getBoolean(at),a.right.getBoolean(at),
                a.bottom.getBoolean(at),a.chosen());
        });
    }
    static Place standard(){return call(null,a->new Place(0,0,false,false,false,a.locked()?a.chosen():0));}
    static boolean locked(){return call(true,Api::locked);}
    static int size(Place place){
        return call(MIN,a->{
            int size=a.locked()?a.used():place.size;
            return size>0?size:(int)a.automatic.invoke(null);
        });
    }
    /** The largest size that fits the window. */
    static int limit(int width,int height){
        //#if MC>=1_20_05
        return call(MAX,a->Math.clamp((int)(Math.min(width,height)*(double)gui()/ratio(a))-FRAME,MIN,MAX));
        //#else
        //$$ return call(MAX,a->dev.hyperion.client.Java17.clamp((int)(Math.min(width,height)*(double)gui()/ratio(a))-FRAME,MIN,MAX));
        //#endif
    }
    //#if MC>=1_21_06
    private static int gui(){return Minecraft.getInstance().getWindow().getGuiScale();}
    //#else
    //$$ private static int gui(){return (int)Minecraft.getInstance().getWindow().getGuiScale();}
    //#endif
    private static float ratio(Api a) throws ReflectiveOperationException {return (float)a.scale.invoke(null,a.config());}
    static int side(int size){return call(0,a->side(size,ratio(a),gui()));}
    static int sizeDelta(int size,float factor){return Math.round((size+FRAME)*(factor-1));}
    /** As in Xaero's own module. */
    static int side(int size,float ratio,double gui){return (int)((size+FRAME)*ratio/gui);}

    static Box box(Place place,float k,int width,int height){
        int side=side(size(place));
        return side<=0?null:new Box(KEY,left(place,side,width)/k,top(place,side,height)/k,side/k,side/k,1);
    }
    /** Xaero keeps the map on screen, whatever has been saved. */
    static int left(Place p,int side,int width){
        //#if MC>=1_20_05
        return Math.clamp(p.centered?width/2-side/2:p.right?width-p.x-side:p.x,0,Math.max(0,width-side));
        //#else
        //$$ return dev.hyperion.client.Java17.clamp(p.centered?width/2-side/2:p.right?width-p.x-side:p.x,0,Math.max(0,width-side));
        //#endif
    }
    static int top(Place p,int side,int height){
        //#if MC>=1_20_05
        return Math.clamp(p.bottom?height-p.y-side:p.y,0,Math.max(0,height-side));
        //#else
        //$$ return dev.hyperion.client.Java17.clamp(p.bottom?height-p.y-side:p.y,0,Math.max(0,height-side));
        //#endif
    }
    static Place move(Place place,float left,float top,float k,int width,int height,int size){
        if(size!=size(place)){
            // The sides it is attached to stay where they are.
            int side=side(size);
            //#if MC>=1_20_05
            return new Place(Math.clamp(place.x,0,Math.max(0,width-side)),Math.clamp(place.y,0,Math.max(0,height-side)),
            //#else
            //$$ return new Place(dev.hyperion.client.Java17.clamp(place.x,0,Math.max(0,width-side)),dev.hyperion.client.Java17.clamp(place.y,0,Math.max(0,height-side)),
            //#endif
                place.centered,place.right,place.bottom,size);
        }
        return at(left*k,top*k,side(size),width,height,place.size);
    }
    /** Attached to the nearest sides, as in Xaero's own editor, or centred where the guide line is. */
    static Place at(float left,float top,int side,int width,int height,int size){
        //#if MC>=1_20_05
        int x=Math.clamp(Math.round(left),0,Math.max(0,width-side)),y=Math.clamp(Math.round(top),0,Math.max(0,height-side));
        //#else
        //$$ int x=dev.hyperion.client.Java17.clamp(Math.round(left),0,Math.max(0,width-side)),y=dev.hyperion.client.Java17.clamp(Math.round(top),0,Math.max(0,height-side));
        //#endif
        boolean centered=Math.abs(left-(width-side)*.5f)<.25f;
        int right=width-x-side,bottom=height-y-side;
        return new Place(!centered&&x>right?right:x,y>bottom?bottom:y,centered,!centered&&x>right,y>bottom,size);
    }

    static boolean save(Place place,Place before){
        return call(false,a->{
            if(place.size!=before.size){
                var profile=a.profile.invoke(a.config());
                a.set.invoke(profile,a.size,place.size);
                a.saveProfile.invoke(a.profiles.invoke(a.channel()),profile);
            }
            if(!place.equals(new Place(before.x,before.y,before.centered,before.right,before.bottom,place.size))){
                var module=a.map();
                var at=a.copy.invoke(a.transform.invoke(module));
                a.x.setInt(at,place.x);a.y.setInt(at,place.y);a.centered.setBoolean(at,place.centered);
                a.right.setBoolean(at,place.right);a.bottom.setBoolean(at,place.bottom);
                a.place.invoke(module,at);
                a.saveSettings.invoke(a.settings.invoke(a.instance()));
            }
            return true;
        });
    }
}
