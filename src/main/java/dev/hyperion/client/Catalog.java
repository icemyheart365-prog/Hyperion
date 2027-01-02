package dev.hyperion.client;

import dev.hyperion.api.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.Screen;
//#if MC>=1_21_00
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.client.gui.screens.options.controls.*;
//#else
//$$ import net.minecraft.client.gui.screens.*;
//$$ import net.minecraft.client.gui.screens.controls.*;
//#endif
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import java.util.*;
import static dev.hyperion.client.PanelScreen.*;

/** Only advertise modules for which there is a usable action. */
final class Catalog {
    static final String VOX="voxlumen";
    record Entry(String icon,int accent,Action action,KeyMapping binding){}
    @FunctionalInterface interface Action { void open(PanelScreen parent) throws ReflectiveOperationException; }
    @FunctionalInterface private interface Resolver { Action get() throws ReflectiveOperationException; }
    final Map<Item,Entry> entries=new LinkedHashMap<>();
    /** Values kept by the game or by other mods, edited in place. */
    final Map<Item,Bound<?>> settings=new LinkedHashMap<>();
    /** Links that open a screen by themselves. They can be starred, and the wheel opens them without a panel behind. */
    final Set<Item> shortcuts=new HashSet<>();
    /** Opens Mod Menu, or null without it. */
    final Action modList;
    private static final int MINI=0x78debb,WORLD=0x8cbcff,JEI=0xffc17d;
    private boolean optional(String id,String name,String hint,String icon,int color,Resolver resolver){
        return optional(MODS,id,id,name,hint,icon,color,resolver);
    }
    private boolean optional(int group,String id,String key,String name,String hint,String icon,int color,Resolver resolver){
        if(!FabricLoader.getInstance().isModLoaded(id))return false;
        try{
            var action=resolver.get();
            if(action!=null){shortcut(group,key,name,hint,icon,color,guard(id,action));return true;}
        }catch(ReflectiveOperationException|LinkageError|RuntimeException e){HyperionClient.reportIntegration(id,e);}
        return false;
    }
    /** A third-party entry runs when it is clicked, so keep the mod it belongs to for that moment. */
    private static Action guard(String id,Action action){
        return parent->{
            try{
                action.open(parent);
            }catch(ReflectiveOperationException|LinkageError|RuntimeException e){
                HyperionClient.reportIntegration(id,e);
                throw new Reported(e);
            }
        };
    }
    /** Already written against the mod it came from, so the panel only has to say it failed. */
    static final class Reported extends RuntimeException {
        Reported(Throwable cause){super(cause);}
    }
    static String aliases(String id){
        return switch(id){
            case "xaerominimap"->"xaero's minimap xaero minimap 雷达 小地图 路点 航点";
            case "xaeroworldmap"->"xaero's world map xaero worldmap 世界地图 大地图 全屏地图";
            case "jei"->"just enough items jei 物品 合成表 合成配方 书签 物品栏";
            case VOX->"Vox Lumen 光追 光线追踪 路径追踪 降噪 采样 重建 调试 调色 曝光 色调映射 饱和度 DLSS DLAA ray tracing denoise samples color grading exposure tone mapping";
            case "super_resolution"->"超分辨率 超分 缩放 放大 帧率 画质 Super Resolution upscaling FSR DLSS SGSR NIS";
            case "jade"->"Jade 玉 方块 实体 目标信息";
            case "fov"->"FOV 视野 视角 视场 广角 field of view";
            case "shaderpacks"->"Iris 光影 光影包 着色器 shader shaders shaderpack";
            case "resourcepacks"->"材质包 纹理包 资源包 texture pack resourcepack";
            case "language"->"切换语言 中文 英文 english locale translation";
            case "skin"->"皮肤 外观 披风 主手 cape cloak main hand model";
            case "online"->"联机 多人 服务器 realms server multiplayer";
            case "telemetry"->"隐私 数据收集 privacy";
            case "credits"->"制作人员 致谢 署名 许可 license";
            default->"";
        };
    }
    private Item link(int group,String key,String name,String hint,String icon,int accent,Action action){
        var item=new Item(key,group,name,hint);
        entries.put(item,new Entry(icon,accent,action,null));
        return item;
    }
    private void shortcut(int group,String key,String name,String hint,String icon,int accent,Action action){
        shortcuts.add(link(group,key,name,hint,icon,accent,action));
    }
    private void setting(int group,String key,HyperionSetting<?> value,String icon,int accent){
        settings.put(new Item(key,group,value.title(),value.description(),value.min(),value.max()),new Bound<>(value,icon,accent));
    }
    private static String fov(int degrees){
        return switch(degrees){
            case 70->Component.translatable("options.fov.min").getString();
            case 110->Component.translatable("options.fov.max").getString();
            default->Integer.toString(degrees);
        };
    }
    /** Press the vanilla button, so replacements by other mods and its own return path are kept. */
    private void vanilla(String key,String icon,int accent,String label){
        shortcut(GAME,key,"@option."+key,"@option."+key+".hint",icon,accent,s->{
            if(!NativeOptions.press(s,label))throw new IllegalStateException("No usable options button: "+label);
        });
    }
    private void binding(int group,KeyMapping key,String name,String hint,String icon,int accent){
        var item=new Item("bind."+group+"."+key.getName(),group,name,hint);
        entries.put(item,new Entry(icon,accent,s->s.capture(item),key));
    }
    static boolean config(Item item){return item.group()==MODS&&item.key().startsWith("config.");}
    /** Names and descriptions translated for Mod Menu, as in its own list. */
    private static String translated(String kind,String id,String fallback){
        return Language.getInstance().getOrDefault("modmenu."+kind+"Translation."+id,fallback).replaceAll("\\s+"," ").strip();
    }
    /** Every other mod with a config screen in Mod Menu, by name. Mods with an entry of their own are left out. */
    private void configs(){
        try{
            var configurable=ModScreens.configurable();
            var known=new HashSet<>(Set.of("minecraft","hyperion"));
            for(var item:entries.keySet())if(item.group()==MODS)known.add(item.key());
            if(entries.keySet().stream().anyMatch(t->t.key().equals("shaderpacks")))known.add("iris");
            record Mod(String id,String name,String hint){}
            var mods=new ArrayList<Mod>();
            for(var mod:FabricLoader.getInstance().getAllMods()){
                var meta=mod.getMetadata();
                String id=meta.getId();
                if(known.contains(id)||!configurable.test(id))continue;
                String name=translated("name",id,meta.getName()),hint=translated("description",id,meta.getDescription());
                mods.add(new Mod(id,name.isEmpty()?id:name,hint.isEmpty()?"@option.mod_config.hint":hint));
            }
            mods.sort(Comparator.comparing(Mod::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Mod::id));
            for(var mod:mods)shortcut(MODS,"config."+mod.id,mod.name,mod.hint,"puzzle",0x80dacc,guard(mod.id,ModScreens.config(mod.id)));
        }catch(ReflectiveOperationException|LinkageError|RuntimeException e){HyperionClient.reportIntegration("modmenu",e);}
    }
    Catalog(Minecraft mc){
        var loader=FabricLoader.getInstance();
        var opts=mc.options;
        Action list=null;
        if(loader.isModLoaded("modmenu"))try{list=guard("modmenu",ModScreens.modList());}
        catch(ReflectiveOperationException|LinkageError|RuntimeException e){HyperionClient.reportIntegration("modmenu",e);}
        modList=list;
        //#if MC>=26_02_00
        link(APPEARANCE,"font_edit","@option.font_edit","@option.font_edit.hint","font",0x89dbbf,s->mc.gui.setScreen(new DetailScreen(s,false)));
        link(APPEARANCE,"tip_edit","@option.tip_edit","@option.tip_edit.hint","layers",0xffbb7c,s->mc.gui.setScreen(new DetailScreen(s,true)));
        link(APPEARANCE,"home_edit","@option.home_edit","@option.home_edit.hint","home",0x6fe0ba,s->mc.gui.setScreen(new LayoutScreen(s,HyperionClient.hud,true)));
        link(APPEARANCE,"title_music","@option.title_music","@option.title_music.hint","music",0xffb38a,s->mc.gui.setScreen(new TitleMusicScreen(s)));
        link(HOME,"edit_layout","@option.edit_layout","@option.edit_layout.hint","layout",0x57d7be,s->mc.gui.setScreen(new LayoutScreen(s,HyperionClient.hud)));
        link(HUD,"frame_edit","@option.frame_edit","@option.frame_edit.hint","palette",0xf6b67b,s->mc.gui.setScreen(new FrameScreen(s,false)));
        link(HUD,"jade_edit","@option.jade_edit","@option.jade_edit.hint","cube",0x6ce1b4,s->mc.gui.setScreen(new FrameScreen(s,true)));
        //#else
        //$$ link(APPEARANCE,"font_edit","@option.font_edit","@option.font_edit.hint","font",0x89dbbf,s->mc.setScreen(new DetailScreen(s,false)));
        //$$ link(APPEARANCE,"tip_edit","@option.tip_edit","@option.tip_edit.hint","layers",0xffbb7c,s->mc.setScreen(new DetailScreen(s,true)));
        //$$ link(APPEARANCE,"home_edit","@option.home_edit","@option.home_edit.hint","home",0x6fe0ba,s->mc.setScreen(new LayoutScreen(s,HyperionClient.hud,true)));
        //$$ link(APPEARANCE,"title_music","@option.title_music","@option.title_music.hint","music",0xffb38a,s->mc.setScreen(new TitleMusicScreen(s)));
        //$$ link(HOME,"edit_layout","@option.edit_layout","@option.edit_layout.hint","layout",0x57d7be,s->mc.setScreen(new LayoutScreen(s,HyperionClient.hud)));
        //$$ link(HUD,"frame_edit","@option.frame_edit","@option.frame_edit.hint","palette",0xf6b67b,s->mc.setScreen(new FrameScreen(s,false)));
        //$$ link(HUD,"jade_edit","@option.jade_edit","@option.jade_edit.hint","cube",0x6ce1b4,s->mc.setScreen(new FrameScreen(s,true)));
        //#endif
        link(Tools.MUSIC,"lyrics_folder","@option.lyrics_folder","@option.lyrics_folder.hint","folder",0xffcb81,s->s.openLyrics());
        optional(VOX,"@option.voxlumen","@option.voxlumen.hint",VOX,0x5ac5ee,VoxLumen::action);
        optional("xaerominimap","@option.xaerominimap","@option.xaerominimap.hint","radar",MINI,ModScreens::minimap);
        optional("xaeroworldmap","@option.xaeroworldmap","@option.xaeroworldmap.hint","atlas",WORLD,ModScreens::worldmap);
        optional("jade","@option.jade","@option.jade.hint","cube",0x6ce1b4,ModScreens::jade);
        if(!optional("jei","@option.jei","@option.jei.hint","recipes",JEI,ModScreens::jei)
                &&loader.isModLoaded("jei")){
            link(MODS,"jei","@option.jei_keys","@option.jei_keys.hint","recipes",JEI,s->s.showKeys("JEI"));
        }
        if(loader.isModLoaded("mousetweaks")){
            try{
                var ctor=Class.forName("yalter.mousetweaks.ConfigScreen",false,getClass().getClassLoader()).asSubclass(Screen.class).getConstructor(Screen.class);
                //#if MC>=26_02_00
                shortcut(MODS,"mousetweaks","@option.mousetweaks","@option.mousetweaks.hint","pointer",0x97c5ff,
                    guard("mousetweaks",s->mc.gui.setScreen(ctor.newInstance(s))));
                //#else
                //$$ shortcut(MODS,"mousetweaks","@option.mousetweaks","@option.mousetweaks.hint","pointer",0x97c5ff,
                    //$$ guard("mousetweaks",s->mc.setScreen(ctor.newInstance(s))));
                //#endif
            }catch(ReflectiveOperationException|LinkageError|RuntimeException e){HyperionClient.reportIntegration("mousetweaks",e);}
        }
        optional("super_resolution","@option.super_resolution","@option.super_resolution.hint","gauge",0xb9a6ff,ModScreens::superResolution);
        KeyMapping zoom=HyperionClient.zoom;
        for(var k:opts.keyMappings){
            if("key.wi_zoom.zoom".equals(k.getName())){
                zoom=k;
                binding(MODS,k,"@option.zoom","@option.zoom.hint","binoculars",0x6be6c0);
            }
        }
        if(zoom!=null){
            boolean builtin=zoom==HyperionClient.zoom;
            var entry=new Item("assist_zoom",ASSIST,"@option.assist_zoom",builtin?"@option.assist_zoom.hint":"@option.zoom");
            entries.put(entry,new Entry("binoculars",0x6be6c0,s->s.capture(entry),zoom));
        }else link(ASSIST,"assist_zoom","@option.assist_zoom","@option.zoom","binoculars",0x6be6c0,s->s.showKeys("wi_zoom"));
        for(var source:loader.getEntrypointContainers("hyperion:pages",HyperionPage.class)){
            try{
                var page=source.getEntrypoint();
                String key=source.getProvider().getMetadata().getId()+"."+entries.size();
                link(MODS,key,Objects.requireNonNull(page.title()),Objects.requireNonNull(page.description()),
                    //#if MC>=26_02_00
                    "puzzle",0x80dacc,guard(source.getProvider().getMetadata().getId(),
                        s->mc.gui.setScreen(Objects.requireNonNull(page.create(s)))));
                    //#else
                    //$$ "puzzle",0x80dacc,guard(source.getProvider().getMetadata().getId(),
                        //$$ s->mc.setScreen(Objects.requireNonNull(page.create(s)))));
                    //#endif
            }catch(LinkageError|RuntimeException e){HyperionClient.reportIntegration(source.getProvider().getMetadata().getId(),e);}
        }
        for(var source:loader.getEntrypointContainers("hyperion:settings",HyperionSettings.class)){
            try{
                String mod=source.getProvider().getMetadata().getId();
                for(var value:source.getEntrypoint().settings())setting(MODS,"mod."+mod+"."+value.id(),value,"puzzle",0x80dacc);
            }catch(LinkageError|RuntimeException e){HyperionClient.reportIntegration(source.getProvider().getMetadata().getId(),e);}
        }
        if(loader.isModLoaded("modmenu"))configs();
        setting(GAME,"fov",GameOptions.slider("fov",opts.fov(),30,110,70,Catalog::fov),"eye",0x89dbbf);
        shortcut(GAME,"video","@option.video","@option.video.hint","view",0x8caaff,s->{
            //#if MC>=26_02_00
            if(!NativeOptions.press(s,"options.video"))mc.gui.setScreen(new VideoSettingsScreen(s,mc,opts));
            //#elseif MC>=1_21_00
            //$$ if(!NativeOptions.press(s,"options.video"))mc.setScreen(new VideoSettingsScreen(s,mc,opts));
            //#else
            //$$ if(!NativeOptions.press(s,"options.video"))mc.setScreen(new VideoSettingsScreen(s,opts));
            //#endif
        });
        optional(GAME,"iris","shaderpacks","@option.shaderpacks","@option.shaderpacks.hint","rays",0xffcb81,ModScreens::shaderPacks);
        vanilla("resourcepacks","boxes",0xf6b67b,"options.resourcepack");
        vanilla("language","languages",0x78debb,"options.language");
        //#if MC>=26_02_00
        shortcut(GAME,"sound","@option.sound","@option.sound.hint","volume",0xffc38b,s->mc.gui.setScreen(new SoundOptionsScreen(s,opts)));
        shortcut(GAME,"controls","@option.controls","@option.controls.hint","gamepad",0x91e8ca,s->mc.gui.setScreen(new ControlsScreen(s,opts)));
        shortcut(GAME,"chat","@option.chat","@option.chat.hint","chat",0xbda1ff,s->mc.gui.setScreen(new ChatOptionsScreen(s,opts)));
        shortcut(GAME,"accessibility","@option.accessibility","@option.accessibility.hint","access",0xff98b6,s->mc.gui.setScreen(new AccessibilityOptionsScreen(s,opts)));
        //#else
        //$$ shortcut(GAME,"sound","@option.sound","@option.sound.hint","volume",0xffc38b,s->mc.setScreen(new SoundOptionsScreen(s,opts)));
        //$$ shortcut(GAME,"controls","@option.controls","@option.controls.hint","gamepad",0x91e8ca,s->mc.setScreen(new ControlsScreen(s,opts)));
        //$$ shortcut(GAME,"chat","@option.chat","@option.chat.hint","chat",0xbda1ff,s->mc.setScreen(new ChatOptionsScreen(s,opts)));
        //$$ shortcut(GAME,"accessibility","@option.accessibility","@option.accessibility.hint","access",0xff98b6,s->mc.setScreen(new AccessibilityOptionsScreen(s,opts)));
        //#endif
        link(GAME,"keybinds","@option.keybinds","@option.keybinds.hint","keyboard",0x8bc1f5,s->s.showKeys(""));
        vanilla("skin","armor",0xffbb7c,"options.skinCustomisation");
        vanilla("online","signal",0x6fe0ba,"options.online");
        // Vanilla disables this button when telemetry is unavailable.
        if(mc.allowsTelemetry())vanilla("telemetry","progress",0xb9a6ff,"options.telemetry");
        vanilla("credits","info",0x97c5ff,"options.credits_and_attribution");
    }
}
