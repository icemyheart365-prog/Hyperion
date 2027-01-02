package dev.hyperion.client;

import dev.hyperion.client.mixin.BossBarAccess;
//#if MC>=1_21_06
import net.fabricmc.fabric.api.client.rendering.v1.hud.*;
//#elseif MC<1_21_02
//$$ import com.mojang.blaze3d.systems.RenderSystem;
//$$ import org.lwjgl.opengl.GL11;
//#endif
import net.minecraft.client.Minecraft;
//#if MC>=26_02_00
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
//#elseif MC>=26_01_00
//$$ import net.minecraft.client.gui.GuiGraphicsExtractor;
//$$ import net.minecraft.client.gui.Gui;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//$$ import net.minecraft.client.gui.Gui;
//#endif
import net.minecraft.network.chat.Component;
//#if MC>=1_21_11
import net.minecraft.resources.Identifier;
//#else
//$$ import net.minecraft.resources.ResourceLocation;
//#endif
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import java.util.*;
import static dev.hyperion.client.Canvas.*;
import static dev.hyperion.client.HudLayout.*;

/** The editor and the live HUD share collection, text measurement and hit boxes. */
final class InfoHud {
    private static final String[] LEVEL={"I","II","III","IV","V","VI","VII","VIII","IX","X"};
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] SLOT_NAMES={"hud.mainhand","hud.offhand","hud.head","hud.chest","hud.legs","hud.feet"};
    final Appearance settings;
    final MusicIsland music;
    HudLayout layout;
    private final LinkedHashMap<String,List<Row>> groups=new LinkedHashMap<>();
    private final List<MobEffectInstance> effects=new ArrayList<>();
    private record Cell(String value,String label){}
    /** Cells add a second line of figures to the same plate. */
    //#if MC>=1_21_11
    private record Row(String icon,Identifier sprite,String label,String tail,int color,List<Cell> cells){
        Row(String icon,Identifier sprite,String label,String tail,int color){this(icon,sprite,label,tail,color,List.of());}
    //#elseif MC>=1_21_06
    //$$ private record Row(String icon,ResourceLocation sprite,String label,String tail,int color,List<Cell> cells){
        //$$ Row(String icon,ResourceLocation sprite,String label,String tail,int color){this(icon,sprite,label,tail,color,List.of());}
    //#else
    //$$ private record Row(String icon,net.minecraft.client.renderer.texture.TextureAtlasSprite sprite,String label,String tail,int color,List<Cell> cells){
        //$$ Row(String icon,net.minecraft.client.renderer.texture.TextureAtlasSprite sprite,String label,String tail,int color){this(icon,sprite,label,tail,color,List.of());}
    //#endif
    }
    /** A plate with cells is exactly as tall as two rows. */
    private static final int ROW=35,PLATE=30,CELL_GAP=16,CELL_PAD=12;
    private long noticeEnd;
    private String notice="";
    private int freeSlots,heldCount;
    InfoHud(Appearance settings){
        this.settings=settings;layout=new HudLayout(settings);music=new MusicIsland(settings);
    }
    void register(){
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{
            music.source.close();
            ModernText.close();GameText.close();NativeType.close();ClientTexture.shutdown();
        });
        //#if MC>=26_01_00
        HudHooks.filter(VanillaHudElements.MOB_EFFECTS,()->{
            Minecraft mc=Minecraft.getInstance();
            return vanillaEffects(mc);
        });
        for(var id:List.of(VanillaHudElements.SCOREBOARD,VanillaHudElements.CHAT,VanillaHudElements.PLAYER_LIST,
                VanillaHudElements.BOSS_BAR,VanillaHudElements.OVERLAY_MESSAGE,VanillaHudElements.TITLE_AND_SUBTITLE))
            HudHooks.filter(id,()->!HyperionClient.hiding());
        HudHooks.attach(g->{ShotPrivacy.verify();render(Minecraft.getInstance(),g);});
        //#elseif MC>=1_21_06
        //$$ HudHooks.filter(VanillaHudElements.STATUS_EFFECTS,()->{
            //$$ Minecraft mc=Minecraft.getInstance();
            //$$ return vanillaEffects(mc);
        //$$ });
        //$$ for(var id:List.of(VanillaHudElements.SCOREBOARD,VanillaHudElements.CHAT,VanillaHudElements.PLAYER_LIST,
                //$$ VanillaHudElements.BOSS_BAR,VanillaHudElements.OVERLAY_MESSAGE,VanillaHudElements.TITLE_AND_SUBTITLE))
            //$$ HudHooks.filter(id,()->!HyperionClient.hiding());
        //$$ HudHooks.attach(g->{ShotPrivacy.verify();render(Minecraft.getInstance(),g);});
        //#else
        //$$ HudHooks.attach(g->{render(Minecraft.getInstance(),g);});
        //#endif
    }
    /** Whether the game's own effect icons are in use, rather than the detailed list or nothing at all. */
    boolean vanillaEffects(Minecraft mc){
        return settings.enabled("effects")&&(!settings.enabled("detailed")||debug(mc)||HyperionClient.hiding());
    }
    void tick(Minecraft mc){
        GameText.tick(mc);XaeroHud.tick(mc);music.tick(mc);
        var p=mc.player;
        freeSlots=heldCount=0;
        if(p==null||p.isSpectator()||!settings.enabled("free_slots")&&!settings.enabled("held_count"))return;
        var main=p.getMainHandItem();
        boolean count=settings.enabled("held_count")&&main.isStackable();
        //#if MC>=1_21_05
        for(var stack:p.getInventory().getNonEquipmentItems()){
        //#else
        //$$ for(var stack:p.getInventory().items){
        //#endif
            if(stack.isEmpty())freeSlots++;
            //#if MC>=1_20_05
            else if(count&&ItemStack.isSameItemSameComponents(main,stack))heldCount+=stack.getCount();
            //#else
            //$$ else if(count&&ItemStack.isSameItemSameTags(main,stack))heldCount+=stack.getCount();
            //#endif
        }
        //#if MC>=1_20_05
        if(count&&ItemStack.isSameItemSameComponents(main,p.getOffhandItem()))heldCount+=p.getOffhandItem().getCount();
        //#else
        //$$ if(count&&ItemStack.isSameItemSameTags(main,p.getOffhandItem()))heldCount+=p.getOffhandItem().getCount();
        //#endif
    }
    void notifyUser(String message){notice=message;noticeEnd=System.nanoTime()+1_450_000_000L;}
    void dismiss(String message){if(message.equals(notice))noticeEnd=0;}
    /** The F3 screen itself. showDebugScreen() is also true while hitboxes or other entries are always on. */
    //#if MC>=1_21_11
    private boolean debug(Minecraft mc){return mc.debugEntries.isOverlayVisible()&&!HyperionClient.hiding();}
    //#elseif MC>=1_21_09
    //$$ private boolean debug(Minecraft mc){return mc.debugEntries.isF3Visible()&&!HyperionClient.hiding();}
    //#elseif MC>=1_20_02
    //$$ private boolean debug(Minecraft mc){return mc.getDebugOverlay().showDebugScreen()&&!HyperionClient.hiding();}
    //#else
    //$$ private boolean debug(Minecraft mc){return mc.options.renderDebug&&!HyperionClient.hiding();}
    //#endif
    private void metric(String key,String icon,String label,String tail,int color){
        groups.computeIfAbsent(key,k->new ArrayList<>()).add(new Row(icon,null,label,tail,color));
    }
    private static String two(int i){return i<10?"0"+i:Integer.toString(i);}
    static String clock(int time){
        int mins=(time*60/1000+360)%1440;
        return two(mins/60)+":"+two(mins%60);
    }
    static String countdown(int time,float rate){
        int seconds=(int)Math.ceil((time<12000?12000-time:24000-time)/Math.max(.1f,rate));
        return two(seconds/60)+":"+two(seconds%60);
    }
    private void collect(Minecraft mc,boolean editing){
        groups.clear();effects.clear();
        var p=mc.player;
        int light=blend(settings.hue().rgb,WHITE,.28f);
        boolean world=p!=null&&mc.level!=null;
        boolean privacy=HyperionClient.hiding();
        boolean reveal=!privacy&&!mc.showOnlyReducedInfo();
        //#if MC>=1_20_03
        float rate=world?mc.level.tickRateManager().tickrate():20;
        //#else
        //$$ float rate=20;
        //#endif
        if(settings.enabled("fps")){
            var cells=List.<Cell>of();
            if(settings.enabled("fps_extended")){
                var stats=FrameStats.current();
                cells=List.of(new Cell(stats==null?"–":Integer.toString(stats.average()),UiLang.tr("hud.fps_average")),
                    new Cell(stats==null?"–":Integer.toString(stats.low()),UiLang.tr("hud.fps_low")),
                    new Cell(stats==null?"–":Integer.toString(stats.lowest()),UiLang.tr("hud.fps_lowest")));
            }
            groups.put("fps",new ArrayList<>(List.of(new Row("gauge",null,Integer.toString(mc.getFps()),"FPS",light,cells))));
        }
        if(world&&reveal){
            if(settings.enabled("portal_coords")){
                var dim=mc.level.dimension();
                boolean toNether=dim==Level.OVERWORLD;
                if(toNether||dim==Level.NETHER){
                    int x=portalCoord(p.getX(),toNether),z=portalCoord(p.getZ(),toNether);
                    metric("portal_coords","portal",UiLang.tr(toNether?"hud.nether":"hud.overworld"),"X "+x+"   Z "+z,0xc7a7ff);
                }
            }
            if(settings.enabled("coordinates")){
                var b=p.blockPosition();
                metric("coordinates","pin",b.getX()+"   "+b.getY()+"   "+b.getZ(),"XYZ",light);
            }
            if(settings.enabled("facing")){
                String facing=switch(p.getDirection()){
                    case NORTH->UiLang.tr("hud.north");case SOUTH->UiLang.tr("hud.south");case EAST->UiLang.tr("hud.east");default->UiLang.tr("hud.west");
                };
                metric("facing","compass",facing,"",light);
            }
            if(settings.enabled("speed")){
                double speed=Math.hypot(p.getX()-p.xo,p.getZ()-p.zo)*rate;
                metric("speed","speedometer",Double.toString(Math.round(speed*10)/10.),"m/s",light);
            }
            if(settings.enabled("biome")){
                var id=mc.level.getBiome(p.blockPosition()).unwrapKey();
                if(id.isPresent()){
                    //#if MC>=1_21_11
                    var loc=id.get().identifier();
                    //#else
                    //$$ var loc=id.get().location();
                    //#endif
                    var name=Component.translatableWithFallback(loc.toLanguageKey("biome"),loc.getPath().replace('_',' ')).getString();
                    metric("biome","biome",name,"",light);
                }
            }
        }
        if(!privacy&&settings.enabled("ping")&&world&&!mc.hasSingleplayerServer()&&mc.getConnection()!=null){
            var info=mc.getConnection().getPlayerInfo(p.getUUID());
            if(info!=null&&info.getLatency()>=0)metric("ping","signal",Integer.toString(info.getLatency()),"ms",light);
        }
        if(world){
            if(!p.isSpectator()&&p.isAlive()){
                if(settings.enabled("held_count")&&heldCount>0&&p.getMainHandItem().isStackable())
                    metric("held_count","boxes",p.getMainHandItem().getItem().getName(p.getMainHandItem()).getString(),"×"+heldCount,light);
                if(settings.enabled("free_slots"))
                    metric("free_slots","bag",UiLang.tr("hud.free_slots"),Integer.toString(freeSlots),freeSlots<=3?WARM:light);
                if(!p.isCreative()){
                    float total=p.getHealth()+p.getAbsorptionAmount();
                    if(settings.enabled("health_warn")&&total<=settings.percent("health_limit")*2)
                        metric("health_warn","heart",UiLang.tr("hud.health_warn"),UiLang.format("hud.health",(int)Math.ceil(total)),0xff818e);
                    int food=p.getFoodData().getFoodLevel();
                    if(settings.enabled("food_warn")&&food<=6)
                        metric("food_warn","food",UiLang.tr("hud.food_warn"),food+" / 20",0xffc276);
                    int air=Math.max(0,p.getAirSupply()),max=Math.max(1,p.getMaxAirSupply());
                    if(settings.enabled("air_warn")&&p.isUnderWater()&&air*4L<=max)
                        metric("air_warn","airWaves",UiLang.tr("hud.air_warn"),(int)Math.ceil(100d*air/max)+"%",0x87dbff);
                }
            }
            if(settings.enabled("durability")){
                var held=p.getMainHandItem();
                if(held.isDamaged()){
                    int max=held.getMaxDamage(),left=max-held.getDamageValue();
                    String factor=settings.enabled("unbreaking_factor")?Durability.factor(held):"";
                    metric("durability","pick",Integer.toString(left),"/ "+max+(factor.isEmpty()?"":"  "+factor),left*100L<=max*(long)settings.percent("gear_limit")?WARM:light);
                }
            }
            if(settings.enabled("vitals")&&!p.isSpectator()){
                int health=(int)Math.ceil(p.getHealth()+p.getAbsorptionAmount());
                metric("vitals","heart",UiLang.format("hud.health",health),UiLang.format("hud.food",p.getFoodData().getFoodLevel()),0xff99a4);
            }
            if(settings.enabled("clock")||settings.enabled("sunset")){
                //#if MC>=26_01_00
                int time=Math.floorMod(mc.level.getOverworldClockTime(),24000);
                //#else
                //$$ int time=Math.floorMod(mc.level.getDayTime(),24000);
                //#endif
                boolean fixed=mc.level.dimensionType().hasFixedTime()||!mc.level.dimensionType().hasSkyLight();
                if(settings.enabled("clock"))metric("clock",time<12000?"sun":"moon",clock(time),fixed?UiLang.tr("hud.overworld"):"",light);
                if(settings.enabled("sunset")&&!fixed)
                    metric("sunset","sunset",time<12000?UiLang.tr("hud.sunset"):UiLang.tr("hud.sunrise"),countdown(time,rate),0xffc486);
            }
            if(settings.enabled("gear_warn")&&!p.isSpectator()){
                for(int i=0;i<SLOTS.length;i++){
                    var item=p.getItemBySlot(SLOTS[i]);
                    if(!item.isDamageableItem())continue;
                    int max=item.getMaxDamage(),left=max-item.getDamageValue();
                    if(max>0&&left*100L<=max*(long)settings.percent("gear_limit"))
                        metric("gear_warn","shield",UiLang.tr(SLOT_NAMES[i]),(int)Math.ceil(100d*left/max)+"%",WARM);
                }
            }
            //#if MC>=26_02_00
            if(mc.gui.screen()==null||!mc.gui.screen().showsActiveEffects()||editing){
            //#elseif MC>=1_21_02
            //$$ if(mc.screen==null||!mc.screen.showsActiveEffects()||editing){
            //#else
            //$$ if(mc.screen==null||!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen<?> screen&&screen.canSeeEffects())||editing){
            //#endif
                for(var e:p.getActiveEffects())if(e.showIcon()&&(e.isInfiniteDuration()||e.getDuration()>0))effects.add(e);
                effects.sort(Comparator.comparingInt(e->e.isInfiniteDuration()?Integer.MAX_VALUE:e.getDuration()));
                boolean detailed=settings.enabled("effects")&&settings.enabled("detailed");
                for(var e:effects){
                    //#if MC>=1_20_05
                    var type=e.getEffect().value();
                    //#else
                    //$$ var type=e.getEffect();
                    //#endif
                    int n=e.getAmplifier();
                    String level=n>=0&&n<LEVEL.length?LEVEL[n]:Integer.toString(n+1);
                    String title=type.getDisplayName().getString()+" "+level;
                    //#if MC>=1_20_03
                    String remaining=e.isInfiniteDuration()?"∞":MobEffectUtil.formatDuration(e,1f,rate).getString();
                    //#else
                    //$$ String remaining=e.isInfiniteDuration()?"∞":MobEffectUtil.formatDuration(e,1f).getString();
                    //#endif
                    boolean soon=settings.enabled("effect_warn")&&!e.isInfiniteDuration()&&e.getDuration()<=rate*settings.percent("effect_limit");
                    if(detailed)groups.computeIfAbsent("effects",k->new ArrayList<>())
                        //#if MC>=26_02_00
                        .add(new Row(null,Hud.getMobEffectSprite(e.getEffect()),title,remaining,soon?WARM:light));
                        //#elseif MC>=1_21_06
                        //$$ .add(new Row(null,Gui.getMobEffectSprite(e.getEffect()),title,remaining,soon?WARM:light));
                        //#else
                        //$$ .add(new Row(null,Minecraft.getInstance().getMobEffectTextures().get(e.getEffect()),title,remaining,soon?WARM:light));
                        //#endif
                    if(soon)metric("effect_warn","bell",UiLang.format("hud.ends",title),remaining,0xffc276);
                }
            }
        }
        if(editing){
            for(var t:HudSettings.items){
                String k=t.key();
                if(!keys.contains(k)||!settings.enabled(k)||groups.containsKey(k))continue;
                if(k.equals("effects")&&!settings.enabled("detailed"))continue;
                if(!reveal&&Set.of("coordinates","facing","speed","biome").contains(k)||privacy&&k.equals("ping"))continue;
                switch(k){
                    //#if MC>=26_02_00
                    case "effects" -> groups.put(k,List.of(new Row(null,Hud.getMobEffectSprite(MobEffects.SPEED),
                        MobEffects.SPEED.value().getDisplayName().getString()+" II","1:28",light)));
                    //#elseif MC>=1_21_06
                    //$$ case "effects" -> groups.put(k,List.of(new Row(null,Gui.getMobEffectSprite(MobEffects.SPEED),
                        //$$ MobEffects.SPEED.value().getDisplayName().getString()+" II","1:28",light)));
                    //#elseif MC>=1_21_05
                    //$$ case "effects" -> groups.put(k,List.of(new Row(null,Minecraft.getInstance().getMobEffectTextures().get(MobEffects.SPEED),
                        //$$ MobEffects.SPEED.value().getDisplayName().getString()+" II","1:28",light)));
                    //#elseif MC>=1_20_05
                    //$$ case "effects" -> groups.put(k,List.of(new Row(null,Minecraft.getInstance().getMobEffectTextures().get(MobEffects.MOVEMENT_SPEED),
                        //$$ MobEffects.MOVEMENT_SPEED.value().getDisplayName().getString()+" II","1:28",light)));
                    //#else
                    //$$ case "effects" -> groups.put(k,List.of(new Row(null,Minecraft.getInstance().getMobEffectTextures().get(MobEffects.MOVEMENT_SPEED),
                        //$$ MobEffects.MOVEMENT_SPEED.getDisplayName().getString()+" II","1:28",light)));
                    //#endif
                    case "durability" -> metric(k,"pick","1248","/ 1561",light);
                    case "ping" -> metric(k,"signal","36","ms",light);
                    case "sunset" -> metric(k,"sunset",UiLang.tr("hud.sunset"),"03:24",0xffc486);
                    default -> metric(k,HudSettings.icons[HudSettings.items.indexOf(t)],t.name(),UiLang.tr("panel.preview"),light);
                }
            }
            for(var t:Tools.items){
                String k=t.key();
                if(t.group()!=Tools.ASSIST||!keys.contains(k)||!settings.enabled(k)||groups.containsKey(k))continue;
                if(k.equals("portal_coords")&&!reveal)continue;
                switch(k){
                    case "health_warn" -> metric(k,"heart",UiLang.tr("hud.health_warn"),UiLang.format("hud.health",4),0xff818e);
                    case "food_warn" -> metric(k,"food",UiLang.tr("hud.food_warn"),"6 / 20",0xffc276);
                    case "air_warn" -> metric(k,"airWaves",UiLang.tr("hud.air_warn"),"20%",0x87dbff);
                    case "held_count" -> metric(k,"boxes",Component.translatable("block.minecraft.torch").getString(),"×64",light);
                    default -> metric(k,Tools.icon(t),t.name(),UiLang.tr("panel.preview"),light);
                }
            }
            if(settings.enabled("gear_warn")&&!groups.containsKey("gear_warn"))metric("gear_warn","shield",UiLang.tr("hud.mainhand"),"8%",WARM);
            if(settings.enabled("effect_warn")&&!groups.containsKey("effect_warn"))metric("effect_warn","bell",
                //#if MC>=1_21_05
                UiLang.format("hud.ends",MobEffects.STRENGTH.value().getDisplayName().getString()+" I"),"0:08",0xffc276);
                //#elseif MC>=1_20_05
                //$$ UiLang.format("hud.ends",MobEffects.DAMAGE_BOOST.value().getDisplayName().getString()+" I"),"0:08",0xffc276);
                //#else
                //$$ UiLang.format("hud.ends",MobEffects.DAMAGE_BOOST.getDisplayName().getString()+" I"),"0:08",0xffc276);
                //#endif
        }
    }

    static int portalCoord(double value,boolean toNether){return (int)Math.floor(toNether?value/8:value*8);}
    private static float width(Canvas c,Row r){
        float line=46+c.width(r.label,16,true)+(r.tail.isEmpty()?0:c.width(r.tail,14,true)+10);
        float figures=r.cells.isEmpty()?0:2*CELL_PAD+CELL_GAP*(r.cells.size()-1);
        for(var cell:r.cells)figures+=width(c,cell);
        return Math.max(92,(float)Math.ceil(Math.max(line,figures)));
    }
    /** Room for three digits, so that the plate does not twitch as the figures change. */
    private static float width(Canvas c,Cell cell){
        return Math.max(c.width(cell.label,13,false),Math.max(c.width("000",16,true),c.width(cell.value,16,true)));
    }
    private record Block(Box box,List<Row> rows,boolean right){}
    private static void clearPinned(List<Block> blocks,HudLayout current,float width,float height){
        Box map=XaeroHud.bounds(width,height,current);
        if(current.pins.isEmpty()&&map==null)return;
        var fixed=new ArrayList<Box>();
        if(map!=null)fixed.add(map);
        // Keep manually placed elements ahead of automatically stacked rows.
        for(int pass=0;pass<2;pass++)for(int index=0;index<blocks.size();index++){
            Block block=blocks.get(index);
            Box box=block.box;
            boolean pin=current.pins.containsKey(box.key());
            if(pin!=(pass==0))continue;
            if(!pin||map!=null&&overlaps(box,map)){
                Box placed=available(box,fixed,width,height);
                if(placed!=box)blocks.set(index,new Block(placed,block.rows,block.right));
                box=placed;
            }
            fixed.add(box);
        }
    }
    private static boolean overlaps(Box b,Box other){
        return b.x()<other.right()+3&&b.right()+3>other.x()&&b.y()<other.bottom()+3&&b.bottom()+3>other.y();
    }
    private static boolean fits(Box box,List<Box> fixed){
        for(var other:fixed)if(overlaps(box,other))return false;
        return true;
    }
    private static Box available(Box box,List<Box> fixed,float width,float height){
        if(fits(box,fixed))return box;
        // First keep the same column, then try the other side of the obstruction.
        for(int pass=0;pass<3;pass++){
            Box best=null;
            float distance=Float.POSITIVE_INFINITY;
            for(var obstacle:fixed){
                float x=box.x(),y=box.y();
                if(pass==0)y=obstacle.bottom()+5;
                else if(pass==1)y=obstacle.y()-5-box.h();
                else x=obstacle.centerX()<width/2?obstacle.right()+5:obstacle.x()-box.w()-5;
                if(x<EDGE||y<EDGE||x+box.w()>width-EDGE+.01f||y+box.h()>height-EDGE+.01f)continue;
                var candidate=new Box(box.key(),x,y,box.w(),box.h(),box.zoom());
                float d=Math.abs(x-box.x())+Math.abs(y-box.y());
                if(d<distance&&fits(candidate,fixed)){
                    best=candidate;distance=d;
                }
            }
            if(best!=null)return best;
        }
        return box;
    }
    List<Box> paint(Minecraft mc,Canvas c,float w,float h,HudLayout current,boolean editing,String selected){
        collect(mc,editing);
        if(music.prepare(c,editing))groups.put("music",List.of());
        boolean right=settings.enabled("hud_right");
        var blocks=new ArrayList<Block>();
        float global=settings.percent("hud_scale")*.01f;
        float stack=EDGE,alerts=current.pins.containsKey(HudPlaces.BOSS_BAR)?EDGE:Math.max(EDGE,bossBars(mc)/scale(mc));
        if(editing){
            float k=scale(mc);
            if(!current.pins.containsKey(HudPlaces.BOSS_BAR))alerts=Math.max(alerts,21/k);
            //#if MC>=1_21_06
            if(h*k>=300&&!current.pins.containsKey(VanillaHudElements.PLAYER_LIST.toString()))alerts=Math.max(alerts,56/k);
            //#else
            //$$ if(h*k>=300&&!current.pins.containsKey("minecraft:player_list"))alerts=Math.max(alerts,56/k);
            //#endif
        }
        float reserve=0;
        if(settings.enabled("effects")&&!settings.enabled("detailed")&&!effects.isEmpty()&&!current.pins.containsKey(HudPlaces.EFFECTS))
            //#if MC>=1_20_05
            reserve=(effects.stream().anyMatch(e->!e.getEffect().value().isBeneficial())?52:27)/scale(mc);
            //#else
            //$$ reserve=(effects.stream().anyMatch(e->!e.getEffect().isBeneficial())?52:27)/scale(mc);
            //#endif
        if(editing&&vanillaEffects(mc)&&!current.pins.containsKey(HudPlaces.EFFECTS))reserve=Math.max(reserve,27/scale(mc));
        if(right)stack+=reserve;
        for(String key:keys){
            List<Row> rows=groups.get(key);
            if(rows==null)continue;
            boolean pinned=current.pins.containsKey(key);
            boolean island=key.equals("music"),warning=key.endsWith("_warn")||island;
            float base=island?1:warning?Math.min(1.25f,global):global;
            float zoom=base*current.percent(key)*.01f;
            float y=warning?alerts:stack;
            int cap=Math.max(1,(int)(((pinned?h-2*EDGE:h-y-EDGE)/zoom+5)/35));
            if(rows.size()>cap){
                int extra=rows.size()-cap+1;
                rows=new ArrayList<>(rows.subList(0,cap-1));
                rows.add(new Row("layers",null,"+"+extra,"",WHITE));
            }
            float fullW=0;
            for(var row:rows)fullW=Math.max(fullW,width(c,row));
            fullW=Math.min(355,fullW);
            float fullH=ROW*rows.size()-5;
            //#if MC>=1_20_05
            if(!rows.isEmpty()&&!rows.getFirst().cells.isEmpty())fullH+=ROW; // the music island has no rows
            //#else
            //$$ if(!rows.isEmpty()&&!rows.get(0).cells.isEmpty())fullH+=ROW; // the music island has no rows
            //#endif
            if(island){fullW=music.width();fullH=68;}
            boolean align=right;
            float x=warning?(w-fullW*zoom)/2:align?w-EDGE-fullW*zoom:EDGE;
            Box box=current.place(key,fullW,fullH,base,w,h,x,y);
            if(!pinned){
                if(warning)alerts+=island?(music.height()+7)*zoom:box.h()+5*zoom;
                else stack+=box.h()+5*zoom;
            }else align=current.pins.get(key).x()>.5f;
            blocks.add(new Block(box,rows,align));
        }
        clearPinned(blocks,current,w,h);
        if(selected!=null)blocks.sort(Comparator.comparing(b->selected.equals(b.box.key())));
        var boxes=new ArrayList<Box>(blocks.size());
        for(Block block:blocks){
            var b=block.box;
            boxes.add(b);
            //#if MC>=1_21_06
            c.translate(b.x(),b.y());c.g.pose().scale(b.zoom());
            //#else
            //$$ c.translate(b.x(),b.y());LegacyPose.of(c.g).scale(b.zoom());
            //#endif
            float ww=b.w()/b.zoom();
            if(b.key().equals("music"))music.draw(c);
            else{
                int index=0;
                for(Row row:block.rows){
                    float width=Math.min(ww,width(c,row));
                    drawRow(c,row,block.right?ww-width:0,35*index++,width,b.key().endsWith("_warn"),settings.frame(false));
                }
            }
            c.restore();
        }
        return boxes;
    }
    /** Bottom of the game's boss bars, which share the top centre with the music island and the warnings. */
    private static float bossBars(Minecraft mc){
        if(mc.level==null)return 0;
        //#if MC>=26_02_00
        int count=((BossBarAccess)mc.gui.hud.getBossOverlay()).hyperion$events().size();
        //#else
        //$$ int count=((BossBarAccess)mc.gui.getBossOverlay()).hyperion$events().size();
        //#endif
        if(count==0)return 0;
        // As in the game: the first bar is at 12, each one takes 19, and no more are added below a third of the screen.
        int last=12,limit=mc.getWindow().getGuiScaledHeight()/3;
        while(--count>0&&last+19<limit)last+=19;
        return last+5+4;
    }
    static void sample(Canvas c,FrameStyle style,float x,float y,String icon,String label,String tail,int color){
        Row row=new Row(icon,null,label,tail,color);
        drawRow(c,row,x,y,width(c,row),false,style);
    }
    private static void drawRow(Canvas c,Row row,float x,float y,float width,boolean warning,FrameStyle style){
        float tail=row.tail.isEmpty()?0:c.width(row.tail,14,true)+10;
        String name=c.fit(row.label,16,true,Math.max(14,width-tail-45));
        float opacity=style.opacity();
        if(warning)opacity=Math.max(.85f,opacity);
        if(warning){
            c.sliced("hudBg",x,y,width,30,9,0x38231e,opacity);
            c.sliced("hudRim",x,y,width,30,9,row.color,.58f*opacity);
        }else HudPlate.draw(c,x,y,width,row.cells.isEmpty()?PLATE:PLATE+ROW,style,opacity);
        if(row.sprite!=null){
            c.translate(x+7,y+5);
            //#if MC>=1_21_06
            c.g.blitSprite(GuiDraw.TEXTURED,row.sprite,0,0,20,20);
            //#elseif MC>=1_21_02
            //$$ c.g.blitSprite(net.minecraft.client.renderer.RenderType::guiTextured,row.sprite,0,0,20,20);
            //#else
            //$$ c.g.blit(0,0,0,20,20,row.sprite);
            //#endif
            c.restore();
        }else{
            if(opacity<.5f)c.icon(row.icon,x+17,y+16.5f,18,0x141414,.90f);
            c.icon(row.icon,x+17,y+15,18,row.color);
        }
        if(opacity<.5f){
            c.text(name,x+34,y+16.5f,16,true,0x090909,.94f);
            if(tail>0&&row.cells.isEmpty())c.right(row.tail,x+width-11,y+16.5f,14,true,0x090909);
            else if(tail>0)c.text(row.tail,x+44+c.width(name,16,true),y+16.5f,14,true,0x090909);
        }
        int ink=warning?BODY:style.get(FrameStyle.Field.INK);
        c.text(name,x+34,y+15,16,true,ink);
        if(tail>0){
            // Beside wider figures, the unit stays next to its number.
            if(row.cells.isEmpty())c.right(row.tail,x+width-11,y+15,14,true,blend(row.color,WHITE,.18f));
            else c.text(row.tail,x+44+c.width(name,16,true),y+15,14,true,blend(row.color,WHITE,.18f));
        }
        float left=x+CELL_PAD;
        for(var cell:row.cells){
            if(opacity<.5f){
                c.text(cell.value,left,y+39.5f,16,true,0x090909,.94f);
                c.text(cell.label,left,y+56.5f,13,false,0x090909,.94f);
            }
            c.text(cell.value,left,y+38,16,true,ink);
            c.text(cell.label,left,y+55,13,false,SUB);
            left+=width(c,cell)+CELL_GAP;
        }
    }
    //#if MC>=26_01_00
    private void render(Minecraft mc,GuiGraphicsExtractor g){
    //#else
    //$$ private void render(Minecraft mc,GuiGraphics g){
    //#endif
        // Privacy mode leaves only short messages, such as the one that confirms the switch.
        boolean quiet=ShotPrivacy.masking();
        //#if MC>=26_02_00
        if(mc.player==null||mc.level==null||!quiet&&mc.gui.hud.isHidden()||debug(mc)
                ||mc.gui.screen() instanceof LayoutScreen||mc.gui.screen() instanceof ClientScreen page&&page.hidesInfoHud()
                ||XaeroHud.coversHud(mc.gui.screen()))return;
        //#else
        //$$ if(mc.player==null||mc.level==null||!quiet&&mc.options.hideGui||debug(mc)
                //$$ ||mc.screen instanceof LayoutScreen||mc.screen instanceof ClientScreen page&&page.hidesInfoHud()
                //$$ ||XaeroHud.coversHud(mc.screen))return;
        //#endif
        float k=scale(mc),w=g.guiWidth()/k,h=g.guiHeight()/k;
        var c=new Canvas(g,mc.font);
        //#if MC>=1_21_06
        g.pose().pushMatrix();
        //#else
        //$$ LegacyPose.of(g).pushMatrix();
        //#endif
        boolean drew=false;
        //#if MC<1_21_02
        // Up to 1.21.1 a fill outside a managed context flushes on its own, and the music progress bar
        // draws one, so read the state the callback was handed before any of this draws a thing.
        //$$ boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        //#endif
        try{
            //#if MC>=1_21_06
            g.pose().scale(k);
            //#else
            //$$ LegacyPose.of(g).scale(k);
            //#endif
            if(!quiet){
                var boxes=paint(mc,c,w,h,layout,false,null);
                HudPlate.remember(boxes);
                drew=!boxes.isEmpty();
            }
            //#if MC>=26_02_00
            if(noticeEnd>System.nanoTime()&&mc.gui.screen()==null){
            //#else
            //$$ if(noticeEnd>System.nanoTime()&&mc.screen==null){
            //#endif
                float ww=c.width(notice,16,true)+50;
                c.draw("hudBg",(w-ww)/2,h*.68f,ww,36,0x181818,.9f);
                c.icon("logo",(w-ww)/2+19,h*.68f+18,19,settings.hue().rgb);
                c.text(notice,(w-ww)/2+34,h*.68f+18,16,true,BODY);
                drew=true;
            }
        }finally{
            //#if MC>=1_21_06
            g.pose().popMatrix();
            //#else
            //$$ LegacyPose.of(g).popMatrix();
            //#endif
            ModernText.flush();
            // Finish before another mod, such as Xaero's Minimap, draws with its own matrix.
            //#if MC<1_21_02
            // Up to 1.21.1 the flush opens the depth test whatever it was, and the game hands the HUD
            // callbacks a closed one, so put it back: whatever draws after us sees the state it expects.
            // The commit is the only part an empty HUD can skip; the state is restored either way,
            // since a fill during the drawing may have opened it already.
            //$$ if(drew)g.flush();
            //$$ if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            //#elseif MC<1_21_06
            // From 1.21.2 the flush only ends the batch, and 1.21.5 moved the depth test to the pipelines.
            //$$ if(drew)g.flush();
            //#endif
        }
    }
}
