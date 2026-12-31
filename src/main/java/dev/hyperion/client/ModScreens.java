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
    /** Mod Menu 7 to 10 has no hasConfigScreen, so read its own factories. Those it hides in its settings are kept. */
    private static Predicate<String> factories() throws ReflectiveOperationException {
        var type=type(MOD_MENU);
        var ready=type.getDeclaredField("configScreenFactories");
        ready.setAccessible(true);
        java.lang.reflect.Field waiting=null;
        // Mod Menu 7 and 8 keep factories from other mods aside until the first screen is opened.
        try{waiting=type.getDeclaredField("delayedScreenFactoryProviders");waiting.setAccessible(true);}
        catch(NoSuchFieldException ignored){}
        var delayed=waiting;
        return id->{
            try{
                if(((Map<?,?>)ready.get(null)).containsKey(id))return true;
                if(delayed!=null)for(Object group:(java.util.List<?>)delayed.get(null))
                    if(((Map<?,?>)group).containsKey(id))return true;
                return false;
            }catch(ReflectiveOperationException e){throw new IllegalStateException("Mod Menu config of "+id,e);}
        };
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
    static Catalog.Action jei() throws ReflectiveOperationException {
        if(!FabricLoader.getInstance().isModLoaded("mezz_config_gui"))return null;
        // Reuse the initialized registry so JEI's key modifiers and GUI plugins remain active.
        var registry=type("net.mezzdev.config.gui.fabric.ConfigGuiFabricClient")
            .getDeclaredMethod("getScreenFactoryRegistry");
        if(!registry.trySetAccessible())return null;
        var factories=(Map<?,?>)registry.getReturnType().getMethod("getFactories").invoke(registry.invoke(null));
        var factory=factories.get("jei");
        if(factory==null)return null;
        var create=type("net.mezzdev.config.gui.api.IConfigScreenFactory").getMethod("create",Screen.class);
        return parent->show(create.invoke(factory,parent));
    }
}
