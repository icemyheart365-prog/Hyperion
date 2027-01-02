package dev.hyperion.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import java.util.Map;
import java.util.function.Predicate;

/** Resolve the same optional screen factories without a dependency on Mod Menu. */
final class ModScreens {
    private ModScreens(){}
    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name,false,ModScreens.class.getClassLoader());
    }
    private static void show(Object result){
        if(!(result instanceof Screen screen))throw new IllegalStateException("Missing config screen");
        //#if MC>=26_02_00
        Minecraft.getInstance().gui.setScreen(screen);
        //#else
        //$$ Minecraft.getInstance().setScreen(screen);
        //#endif
    }
    private static java.lang.reflect.Field clientContext() throws ReflectiveOperationException {
        return type("xaero.lib.client.gui.config.context.BuiltInEditConfigScreenContexts").getField("CLIENT");
    }
    static Catalog.Action minimap() throws ReflectiveOperationException {
        var client=clientContext();
        var instance=type("xaero.common.HudMod").getField("INSTANCE");
        var create=type("xaero.common.gui.GuiMinimapMain").asSubclass(Screen.class)
            .getConstructor(type("xaero.common.IXaeroMinimap"),Screen.class,Screen.class,boolean.class,client.getType());
        // Xaero handles the Back button and Escape separately.
        return parent->show(create.newInstance(instance.get(null),parent,parent,true,client.get(null)));
    }
    static Catalog.Action worldmap() throws ReflectiveOperationException {
        var client=clientContext();
        var create=type("xaero.map.gui.GuiWorldMapSettings").asSubclass(Screen.class)
            .getConstructor(Screen.class,Screen.class,client.getType());
        return parent->show(create.newInstance(parent,parent,client.get(null)));
    }
    static Catalog.Action jade() throws ReflectiveOperationException {
        var create=type("snownee.jade.gui.HomeConfigScreen").asSubclass(Screen.class).getConstructor(Screen.class);
        return parent->show(create.newInstance(parent));
    }
    static Catalog.Action modList() throws ReflectiveOperationException {
        var create=type("com.terraformersmc.modmenu.api.ModMenuApi").getMethod("createModsScreen",Screen.class);
        return parent->show(create.invoke(null,parent));
    }
    private static final String MOD_MENU="com.terraformersmc.modmenu.ModMenu";
    /** Whether Mod Menu has a config screen for a mod id. It leaves out those hidden in its own settings. */
    static Predicate<String> configurable() throws ReflectiveOperationException {
        java.lang.reflect.Method check;
        try{check=type(MOD_MENU).getMethod("hasConfigScreen",String.class);}
        catch(NoSuchMethodException e){return factories();}
        return id->{
            try{return (boolean)check.invoke(null,id);}
            catch(ReflectiveOperationException e){throw new IllegalStateException("Mod Menu config of "+id,e);}
        };
    }
    /**
     * Mod Menu 7 to 10 has no hasConfigScreen, so read its own factories. Three cases would otherwise
     * put an entry in the list that opens nothing: a mod hidden in Mod Menu's own settings, a mod that
     * only inherited the API's default factory, and a factory another mod provides, which Mod Menu
     * folds into its main table no earlier than the first getConfigScreen.
     * <p>
     * Which factory wins is settled before any of them is judged, in Mod Menu's own order: a mod's own
     * factory goes into the main table while the game starts, the ones other mods provide are merged
     * with putIfAbsent. So a mod that kept the API's default factory holds that id against the valid
     * factory another mod offers for it, and its entry opens nothing.
     * <p>
     * The merge runs on a copy, leaving Mod Menu's own table as it was, and once per list: asking the
     * providers per mod id would reflect over them again for every id the main table does not answer.
     */
    private static Predicate<String> factories() throws ReflectiveOperationException {
        var type=type(MOD_MENU);
        var ready=type.getDeclaredField("configScreenFactories");
        ready.setAccessible(true);
        var effective=new java.util.HashMap<Object,Object>((Map<?,?>)ready.get(null));
        // Mod Menu 7 to 9.0.0 keep factories from other mods aside until the first screen is opened.
        try{
            var waiting=type.getDeclaredField("delayedScreenFactoryProviders");
            waiting.setAccessible(true);
            for(Object group:(java.util.List<?>)waiting.get(null))merge(effective,(Map<?,?>)group);
        }catch(NoSuchFieldException ignored){}
        // 9.2.0 and 10.0.0 hold the same factories behind the API implementations instead.
        try{
            var apis=type.getDeclaredField("apiImplementations");
            apis.setAccessible(true);
            var supply=type("com.terraformersmc.modmenu.api.ModMenuApi").getMethod("getProvidedConfigScreenFactories");
            for(Object api:(java.util.List<?>)apis.get(null))merge(effective,(Map<?,?>)supply.invoke(api));
        }catch(NoSuchFieldException|NoSuchMethodException ignored){}
        var hidden=hiddenConfigs();
        return id->{
            if(hidden.contains(id))return false;
            var factory=effective.get(id);
            return factory!=null&&!placeholder(factory);
        };
    }
    /** Takes what the main table has no factory for yet, the way Mod Menu's own merge does. */
    private static void merge(java.util.Map<Object,Object> effective,Map<?,?> group){
        if(group==null)return;
        for(var entry:group.entrySet())
            if(entry.getValue()!=null)effective.putIfAbsent(entry.getKey(),entry.getValue());
    }
    /** Mod ids the player hid in Mod Menu's own settings; their entries open nothing. */
    private static java.util.Set<?> hiddenConfigs(){
        try{
            var option=type("com.terraformersmc.modmenu.config.ModMenuConfig").getField("HIDDEN_CONFIGS").get(null);
            var value=option.getClass().getMethod("getValue").invoke(option);
            if(value instanceof java.util.Set<?> set)return set;
        }catch(ReflectiveOperationException|RuntimeException ignored){}
        return java.util.Set.of();
    }
    /**
     * Whether this is the API's own default factory, which every implementation inherits and which
     * always returns null. Its lambda is declared on the interface, not on the mod that supplied it.
     */
    private static boolean placeholder(Object factory){
        var name=factory.getClass().getName();
        return name.startsWith("com.terraformersmc.modmenu.api.ModMenuApi$$Lambda");
    }
    static Catalog.Action config(String id) throws ReflectiveOperationException {
        var create=type(MOD_MENU).getMethod("getConfigScreen",String.class,Screen.class);
        return parent->show(create.invoke(null,id,parent));
    }
    static Catalog.Action shaderPacks() throws ReflectiveOperationException {
        var api=type("net.irisshaders.iris.api.v0.IrisApi");
        var instance=api.getMethod("getInstance");
        var create=api.getMethod("openMainIrisScreenObj",Object.class);
        return parent->show(create.invoke(instance.invoke(null),parent));
    }
    static Catalog.Action superResolution() throws ReflectiveOperationException {
        var builder=type("io.homo.superresolution.common.gui.ConfigScreenBuilder");
        var create=builder.getMethod("create");
        var build=builder.getMethod("buildConfigScreen",Screen.class);
        return parent->show(build.invoke(create.invoke(null),parent));
    }
    /** JEI's own settings live in MezzConfig GUI, so say which part of it is missing. */
    static Catalog.Action jei() throws ReflectiveOperationException {
        if(!FabricLoader.getInstance().isModLoaded("mezz_config_gui")){
            Diagnostics.degraded("jei","没有安装 mezz_config_gui，设置入口退回按键列表");
            return null;
        }
        // Reuse the initialized registry so JEI's key modifiers and GUI plugins remain active.
        var registry=type("net.mezzdev.config.gui.fabric.ConfigGuiFabricClient")
            .getDeclaredMethod("getScreenFactoryRegistry");
        if(!registry.trySetAccessible()){
            Diagnostics.degraded("mezz_config_gui","读不到 getScreenFactoryRegistry，设置入口退回按键列表");
            return null;
        }
        var factories=(Map<?,?>)registry.getReturnType().getMethod("getFactories").invoke(registry.invoke(null));
        var factory=factories.get("jei");
        if(factory==null){
            Diagnostics.degraded("mezz_config_gui","注册表里没有 jei 的界面工厂，设置入口退回按键列表");
            return null;
        }
        var create=type("net.mezzdev.config.gui.api.IConfigScreenFactory").getMethod("create",Screen.class);
        return parent->show(create.invoke(factory,parent));
    }
}
