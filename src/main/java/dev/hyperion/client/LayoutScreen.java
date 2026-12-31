package dev.hyperion.client;

//#if MC>=26_03_00
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.blaze3d.platform.cursor.CursorType;
import org.lwjgl.sdl.SDLMouse;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elseif MC>=26_01_00
//$$ import com.mojang.blaze3d.platform.cursor.CursorTypes;
//$$ import com.mojang.blaze3d.platform.cursor.CursorType;
//$$ import org.lwjgl.glfw.GLFW;
//$$ import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elseif MC>=1_21_09
//$$ import com.mojang.blaze3d.platform.cursor.CursorTypes;
//$$ import com.mojang.blaze3d.platform.cursor.CursorType;
//$$ import org.lwjgl.glfw.GLFW;
//$$ import net.minecraft.client.gui.GuiGraphics;
//#else


//$$ import org.lwjgl.glfw.GLFW;
//$$ import net.minecraft.client.gui.GuiGraphics;
//#endif
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
//#if MC>=1_21_09
import net.minecraft.client.input.*;
//#endif
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.*;
import static com.mojang.blaze3d.platform.InputConstants.*;
import static dev.hyperion.client.Canvas.*;
import static dev.hyperion.client.HudLayout.*;

final class LayoutScreen extends ClientScreen {
    final Screen parent;
    final InfoHud hud;
    final HudLayout draft;
    List<Box> boxes=List.of();
    String selected;
    private final ArrayDeque<HudLayout> undo=new ArrayDeque<>();
    private float offsetX,offsetY,guideX=-1,guideY=-1;
    private boolean dragging,snap=true,saveError,topDock;
    private Grip grip;
    private static final class Diagonal {
        //#if MC>=26_03_00
        static final CursorType DOWN=CursorType.createStandardCursor(SDLMouse.SDL_SYSTEM_CURSOR_NWSE_RESIZE,"nwse-resize",CursorTypes.RESIZE_ALL);
        static final CursorType UP=CursorType.createStandardCursor(SDLMouse.SDL_SYSTEM_CURSOR_NESW_RESIZE,"nesw-resize",CursorTypes.RESIZE_ALL);
        //#elseif MC>=1_21_09
        //$$ static final CursorType DOWN=CursorType.createStandardCursor(GLFW.GLFW_RESIZE_NWSE_CURSOR,"nwse-resize",CursorTypes.RESIZE_ALL);
        //$$ static final CursorType UP=CursorType.createStandardCursor(GLFW.GLFW_RESIZE_NESW_CURSOR,"nesw-resize",CursorTypes.RESIZE_ALL);
        //#else
        //$$ static final int DOWN=GLFW.GLFW_RESIZE_NWSE_CURSOR;
        //$$ static final int UP=GLFW.GLFW_RESIZE_NESW_CURSOR;
        //#endif
    }
    /** Always measure from the press, so integer percentages cannot accumulate drift. */
    private record Grip(Box start,int size,int sx,int sy,float x,float y){
        float left(float width){return sx<0?start.right()-width:start.x();}
        float top(float height){return sy<0?start.bottom()-height:start.y();}
        float factor(float mx,float my){
            float w=start.w(),h=start.h();
            return 1+((mx-x)*sx*w+(my-y)*sy*h)/(w*w+h*h);
        }
    }
    float k,w,h;
    private record Tool(int x,int width){
        boolean contains(float mx,float my){
            return Math.abs(mx-x)<=width*.5f&&Math.abs(my-29)<=20;
        }
    }
    private static final Tool[] tools={new Tool(29,42),new Tool(75,42),new Tool(121,42),
        new Tool(211,114),new Tool(299,42),new Tool(345,42),new Tool(424,90)};
    private int pressed=-1;
    private final float[] glow=new float[tools.length];
    private float knob=1;
    private long lastFrame;
    private float statusWidth,dockShift;
    private boolean picking;
    private int firstLayer;
    private static final int ROW=34,LIST_WIDTH=334;
    private Thread importing;
    private final Map<String,Object> foreignBefore;
    private static final String[] tips={"panel.cancel","layout.undo","layout.reset","layout.snap","layout.shrink","layout.grow","layout.commit"};

    /** The home preview shows the title screen, so the world's HUD must not draw over it. */
    static boolean previewingMenu(){
        var mc=Minecraft.getInstance();
        //#if MC>=26_02_00
        return mc.gui.screen() instanceof LayoutScreen editor&&editor.draft.menu;
        //#else
        //$$ return mc.screen instanceof LayoutScreen editor&&editor.draft.menu;
        //#endif
    }

    LayoutScreen(Screen parent,InfoHud hud){
        this(parent,hud,false);
    }
    LayoutScreen(Screen parent,InfoHud hud,boolean menu){
        super(Component.literal(UiLang.tr(menu?"layout.menu":"layout.edit")));
        this.parent=parent;this.hud=hud;
        draft=menu?new HudLayout(hud.settings,true):new HudLayout(hud.layout);
        if(!menu)draft.foreign.putAll(OwnPlaces.read());
        foreignBefore=Map.copyOf(draft.foreign);
    }
    @Override protected void init(){
        k=scale(minecraft);w=width/k;h=height/k;
        dragging=false;grip=null;guideX=guideY=-1;pressed=-1;dockShift=0;
    }
    //#if MC>=26_01_00
    @Override void drawBackground(GuiGraphicsExtractor g,int mx,int my,float delta){
    //#else
    //$$ @Override void drawBackground(GuiGraphics g,int mx,int my,float delta){
    //#endif
        if(draft.menu){
            if(!HomeMenu.background(g,draft,width,height))panorama(g,delta);
        }else{
            if(minecraft.level==null)panorama(g,delta);
            g.fill(0,0,width,height,0x73000000);
        }
    }
    private float left(){return w/2-239+dockShift;}
    private float dockHeight(){return draft.menu?134:Math.min(h*.46f,76/k+72);}
    private float top(){
        if(topDock)return 27;
        return h-dockHeight();
    }
    private float statusY(){return topDock?87:-29;}
    private boolean overDock(float x,float y){
        if(picking)return true;
        if(draft.menu&&extras(x,y)>=0)return true;
        x-=left();y-=top();
        return x>=0&&x<=478&&y>=0&&y<=58||
            Math.abs(x-239)<=statusWidth/2&&Math.abs(y-statusY())<=18;
    }
    private boolean disabled(int i){
        if(i==6&&importing!=null)return true;
        if(i==1)return undo.isEmpty();
        if(i==4||i==5)return selected==null||find(selected)==null||
            (i==4?draft.percent(selected)<=least(selected):draft.percent(selected)>=limit(selected));
        return false;
    }
    private int button(float x,float y){
        x-=left();y-=top();
        for(int i=0;i<tools.length;i++)if(tools[i].contains(x,y))return i;
        return -1;
    }
    private Box find(String key){
        for(Box b:boxes)if(b.key().equals(key))return b;
        return null;
    }
    private Box hit(float x,float y){
        Box active=find(selected);
        if(active!=null&&active.hit(x,y))return active;
        for(int i=boxes.size()-1;i>=0;i--){
            var box=boxes.get(i);
            if(box.hit(x,y)&&HudPreview.visible(box,draft,selected,width,height))return box;
        }
        return null;
    }
    //#if MC>=1_20_05
    private float handleX(Box b,int sign){return Math.clamp(sign<0?b.x()-4:b.right()+4,5,w-5);}
    private float handleY(Box b,int sign){return Math.clamp(sign<0?b.y()-4:b.bottom()+4,5,h-5);}
    //#else
    //$$ private float handleX(Box b,int sign){return dev.hyperion.client.Java17.clamp(sign<0?b.x()-4:b.right()+4,5,w-5);}
    //$$ private float handleY(Box b,int sign){return dev.hyperion.client.Java17.clamp(sign<0?b.y()-4:b.bottom()+4,5,h-5);}
    //#endif
    private Grip handle(float x,float y){
        Box b=find(selected);
        if(b==null||least(selected)>=limit(selected))return null;
        int sx=x<b.centerX()?-1:1,sy=y<b.centerY()?-1:1;
        return Math.abs(handleX(b,sx)-x)<=10&&Math.abs(handleY(b,sy)-y)<=10?
            new Grip(b,draft.percent(selected),sx,sy,x,y):null;
    }
    //#if MC>=26_01_00
    @Override void drawPage(GuiGraphicsExtractor g,int mx,int my){
    //#else
    //$$ @Override void drawPage(GuiGraphics g,int mx,int my){
    //#endif
        if(!draft.menu&&ShotPrivacy.shooting())return;
        var c=new Canvas(g,font);
        float x=mx/k,y=my/k;
        var win=minecraft.getWindow();
        //#if MC>=1_21_06
        double pxMouse=minecraft.mouseHandler.getScaledXPos(win),pyMouse=minecraft.mouseHandler.getScaledYPos(win);
        //#else
        //$$ double pxMouse=minecraft.mouseHandler.xpos()*win.getGuiScaledWidth()/win.getScreenWidth(),pyMouse=minecraft.mouseHandler.ypos()*win.getGuiScaledHeight()/win.getScreenHeight();
        //#endif
        if(Math.abs(mx-pxMouse)<1.1&&Math.abs(my-pyMouse)<1.1){x=(float)pxMouse/k;y=(float)pyMouse/k;}
        int accent=hud.settings.hue().rgb;
        c.translate(0,0);
        //#if MC>=1_21_06
        g.pose().scale(k);
        //#else
        //$$ LegacyPose.of(g).scale(k);
        //#endif
        try{
            if(snap){
                for(float i=w/2%40;i<w;i+=40)c.line(i,0,1,h,WHITE,.045f);
                for(float i=h/2%40;i<h;i+=40)c.line(0,i,w,1,WHITE,.045f);
                c.line(w/2,0,1,h,WHITE,.14f);
                c.line(0,h/2,w,1,WHITE,.14f);
            }
            if(draft.menu)boxes=HomeMenu.paint(c,w,h,draft,null,x,y);
            var map=draft.menu?null:XaeroHud.bounds(w,h,draft);
            if(map!=null)mapFrame(c,map);
            if(guideX>=0)c.line(guideX,0,1.2f,h,accent,.92f);
            if(guideY>=0)c.line(0,guideY,w,1.2f,accent,.92f);
            if(!draft.menu){
                var list=external(c);
                list.addAll(hud.paint(minecraft,c,w,h,draft,true,selected));
                boxes=list;
                if(selected!=null&&HudPlaces.external(selected)){
                    var selectedBox=find(selected);
                    if(selectedBox!=null)HudPreview.draw(c,selectedBox,k,true);
                }
            }
            if(selected!=null&&find(selected)==null)selected=null;
            var hover=dragging||overDock(x,y)||pressed>=0?null:hit(x,y);
            var corner=dragging?grip:overDock(x,y)||pressed>=0?null:handle(x,y);
            for(var box:boxes){
                boolean active=box.key().equals(selected);
                if(active||box==hover&&corner==null){
                    float xx=box.x()-4,yy=box.y()-4,ww=box.w()+8,hh=box.h()+8;
                    int color=active?accent:WHITE;
                    c.sliced("editFrame",xx,yy,ww,hh,11,color,active?.96f:.54f);
                    if(active&&least(selected)<limit(selected))for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                        float px=handleX(box,sx),py=handleY(box,sy);
                        boolean on=corner!=null&&corner.sx==sx&&corner.sy==sy;
                        c.icon("circle",px,py,on?14:10,0x161616);
                        c.icon("circle",px,py,on?10:7,on?WHITE:color);
                    }
                }
            }
            if(boxes.isEmpty())c.center(UiLang.tr("layout.empty"),w/2,h/2,20,true,BODY);
            //#if MC>=1_21_09
            if(corner!=null)g.requestCursor(corner.sx==corner.sy?Diagonal.DOWN:Diagonal.UP);
            else if(hover!=null||dragging)g.requestCursor(CursorTypes.RESIZE_ALL);
            //#else
            //$$ if(corner!=null)LegacyCursor.request(corner.sx==corner.sy?Diagonal.DOWN:Diagonal.UP);
            //$$ else if(hover!=null||dragging)LegacyCursor.request(LegacyCursor.RESIZE_ALL);
            //#endif
            int hot=dragging||picking?-1:button(x,y);
            //#if MC>=1_21_09
            if(hot>=0&&!disabled(hot))g.requestCursor(CursorTypes.POINTING_HAND);
            //#else
            //$$ if(hot>=0&&!disabled(hot))LegacyCursor.request(LegacyCursor.POINTING_HAND);
            //#endif
            if(!dragging){
                toolbar(c,hot,accent);
                if(draft.menu)menuTools(c,x,y);
                else if(picking)layerList(c,x,y,accent);
                //#if MC>=1_21_09
                else if(overStatus(x,y))g.requestCursor(CursorTypes.POINTING_HAND);
                //#else
                //$$ else if(overStatus(x,y))LegacyCursor.request(LegacyCursor.POINTING_HAND);
                //#endif
            }
            else if(selected!=null){
                Box b=find(selected);
                if(b!=null){
                    String pos=grip!=null?amount(selected):Math.round(b.x())+" , "+Math.round(b.y());
                    //#if MC>=1_20_05
                    float px=Math.clamp(b.centerX(),74,w-74),py=b.y()>52?b.y()-26:b.bottom()+26;
                    //#else
                    //$$ float px=dev.hyperion.client.Java17.clamp(b.centerX(),74,w-74),py=b.y()>52?b.y()-26:b.bottom()+26;
                    //#endif
                    c.sliced("hudBg",px-60,py-15,120,30,9,0x181818,.93f);
                    c.center(pos,px,py,15,true,BODY);
                }
            }
        }finally{c.restore();ModernText.flush();}
    }
    /** Elements that the game and other mods draw. Those that are on screen show through from below this one. */
    private List<Box> external(Canvas c){
        var list=HudPreview.layers(c,draft,k,width,height,selected);
        draft.foreign.forEach((key,placement)->{
            var box=OwnPlaces.box(key,placement,k,width,height);
            if(box==null)return;
            // The frame of the map has been drawn already. Everything else stays within reach above it.
            if(key.equals(XaeroMap.KEY))list.add(0,box);
            else{DetailArmor.draw(c,box);list.add(box);}
        });
        return list;
    }
    private void mapFrame(Canvas c,Box map){
        float x=Math.max(6,map.x()+4),y=Math.max(6,map.y()+4);
        float width=Math.min(w-6,map.right()-4)-x,height=Math.min(h-6,map.bottom()-4)-y;
        if(width<32||height<32)return;
        int mint=0x83dfc4;
        c.sliced("hudBg",x,y,width,height,9,0x142e26,.34f);
        c.sliced("editFrame",x,y,width,height,11,mint,.53f);
        float cx=x+width/2,cy=y+height/2;
        boolean label=width>=114&&height>=74;
        c.icon("radar",cx,label?cy-12:cy,24,mint);
        if(label)c.center(UiLang.tr("option.xaerominimap"),cx,cy+15,15,true,BODY);
    }
    private void toolbar(Canvas c,int hot,int accent){
        c.translate(left(),top());
        c.draw("toolRail",-14,-14,506,86);
        long now=System.nanoTime();
        //#if MC>=1_20_05
        float dt=Math.clamp((now-lastFrame)*1e-9f,0,.12f);
        //#else
        //$$ float dt=dev.hyperion.client.Java17.clamp((now-lastFrame)*1e-9f,0,.12f);
        //#endif
        lastFrame=now;
        float ease=hud.settings.enabled("motion")?1-(float)Math.exp(-dt*24):1;
        knob+=((snap?1:0)-knob)*ease;
        for(int i=0;i<tools.length;i++){
            int x=tools[i].x;
            boolean disabled=disabled(i),over=hot==i&&!disabled,down=pressed==i&&over;
            glow[i]+=((over?1:0)-glow[i])*ease;
            int color=disabled?0x797979:blend(0xe5e5e5,WHITE,glow[i]);
            float width=tools[i].width;
            int fill=i==6?blend(hud.settings.hue().fill,WHITE,glow[i]*.1f):WHITE;
            c.sliced("dockButton",x-width/2,9,width,40,12,fill,i==6?(down?.8f:1):down?.16f:.09f*glow[i]);
            if(i==6){
                c.icon("check",x-20,29,19,WHITE);
                c.bounded(UiLang.tr("layout.save"),x-5,29,16,true,WHITE,41);
            }else if(i==3){
                c.icon("snap",x-39,29,18,blend(color,accent,knob));
                c.bounded(UiLang.tr("layout.snap"),x-25,29,16,true,color,37);
                c.draw("track",x+16,20,32,18,blend(0x616161,hud.settings.hue().fill,knob),1);
                c.draw("knob",x+14.75f+knob*14,18.75f,20.5f,20.5f);
            }else c.icon(switch(i){case 0->"x";case 1->"undo";case 2->"reset";case 4->"minus";default->"plus";},x,29,19,color);
        }
        float cy=statusY();
        String status=saveError?UiLang.tr("layout.failed"):hot==3?(snap?UiLang.tr("layout.snap_off"):UiLang.tr("layout.snap_on")):
            hot>=0&&!disabled(hot)?UiLang.tr(tips[hot]):selected==null?(draft.menu?UiLang.tr("layout.menu"):UiLang.tr("layout.layers")+"  "+boxes.size()):title(selected)+"    "+amount(selected);
        status=c.fit(status,16,true,Math.min(430,w-80));
        float width=statusWidth=c.width(status,16,true)+58;
        c.sliced("hudBg",239-width/2,cy-18,width,36,9,0x161616,.94f);
        c.icon(draft.menu?"layout":"layers",239-width/2+21,cy,18,accent);
        c.text(status,239-width/2+39,cy,16,true,saveError?WARM:BODY);
        c.restore();
    }
    private boolean overStatus(float x,float y){
        return !draft.menu&&Math.abs(x-left()-239)<=statusWidth/2&&Math.abs(y-top()-statusY())<=18;
    }
    //#if MC>=1_20_05
    private int rows(){return Math.min(boxes.size(),Math.clamp((int)((h-102)/ROW),1,12));}
    //#else
    //$$ private int rows(){return Math.min(boxes.size(),dev.hyperion.client.Java17.clamp((int)((h-102)/ROW),1,12));}
    //#endif
    private float listTop(){return (h-rows()*ROW-60)/2;}
    private int rowAt(float x,float y){
        if(Math.abs(x-w/2)>LIST_WIDTH/2-10)return -1;
        int row=(int)Math.floor((y-listTop()-48)/ROW);
        return row<0||row>=rows()?-1:firstLayer+row;
    }
    private void layerList(Canvas c,float mx,float my,int accent){
        int rows=rows(),total=boxes.size();
        //#if MC>=1_20_05
        firstLayer=Math.clamp(firstLayer,0,total-rows);
        //#else
        //$$ firstLayer=dev.hyperion.client.Java17.clamp(firstLayer,0,total-rows);
        //#endif
        float x=(w-LIST_WIDTH)/2,y=listTop(),height=rows*ROW+60;
        int hover=rowAt(mx,my);
        c.line(0,0,w,h,0x000000,.48f);
        c.sliced("hudBg",x,y,LIST_WIDTH,height,9,0x181818,.985f);
        c.sliced("hudRim",x,y,LIST_WIDTH,height,9,WHITE,.16f);
        c.icon("layers",x+24,y+24,19,accent);
        c.text(UiLang.tr("layout.layers")+"  "+total,x+43,y+24,17,true,BODY);
        c.icon("x",x+LIST_WIDTH-24,y+24,17,SUB);
        //#if MC>=1_21_09
        if(hover>=0||Math.abs(mx-x-LIST_WIDTH+24)<16&&Math.abs(my-y-24)<16)c.g.requestCursor(CursorTypes.POINTING_HAND);
        //#else
        //$$ if(hover>=0||Math.abs(mx-x-LIST_WIDTH+24)<16&&Math.abs(my-y-24)<16)LegacyCursor.request(LegacyCursor.POINTING_HAND);
        //#endif
        for(int i=0;i<rows;i++){
            int index=i+firstLayer;
            String key=boxes.get(index).key();
            boolean active=key.equals(selected);
            boolean thirdParty=HudPlaces.thirdParty(key);
            var capture=thirdParty?HudPreview.captureState(key):null;
            boolean sample=HudPlaces.external(key)&&!HudPlaces.live(key);
            float cy=y+48+ROW*(i+.5f);
            if(active||hover==index)c.sliced("dockButton",x+9,cy-16,LIST_WIDTH-18,32,12,active?accent:WHITE,active?.22f:.09f);
            String tail=thirdParty?HudPreview.captureLabel(capture):sample?UiLang.tr("panel.preview"):amount(key);
            float room=LIST_WIDTH-75-c.width(tail,14,false);
            c.icon(active?"check":thirdParty?switch(capture){
                case LIVE -> "eye";
                case CAPTURED -> "saved";
                case MEASURED -> "info";
                case WAITING -> "clock";
            }:sample?"layers":"layout",x+26,cy,17,active?accent:thirdParty&&capture==HudPreview.CaptureState.MEASURED?WARM:SUB);
            c.bounded(title(key),x+44,cy,15,true,BODY,room);
            c.right(tail,x+LIST_WIDTH-24,cy,14,false,thirdParty?(capture==HudPreview.CaptureState.MEASURED?WARM:accent):sample?accent:SUB);
        }
        if(total>rows)c.verticalRail(x+LIST_WIDTH-7,y+48+rows*ROW*firstLayer/(float)total,3,rows*rows*ROW/(float)total,WHITE,.5f);
    }
    private String amount(String key){
        int size=draft.percent(key);
        if(!(draft.foreign.get(key) instanceof XaeroMap.Place place))return size+"%";
        return place.size()>0?Integer.toString(size):UiLang.tr("layout.auto")+" "+size;
    }
    private String title(String key){
        if(draft.menu)return HomeMenu.label(key);
        if(key.equals(XaeroMap.KEY))return UiLang.tr("option.xaerominimap");
        if(key.equals(HudPlaces.HOTBAR_KEY)||DetailArmor.KEYS.contains(key))return UiLang.tr("layout."+key);
        if(HudPlaces.external(key))return HudPlaces.title(key);
        for(var t:HudSettings.items)if(t.key().equals(key))return t.name();
        return Tools.find(key).name();
    }

    private void remember(){
        if(undo.size()>=48)undo.removeFirst();
        undo.addLast(new HudLayout(draft));
    }
    private void undo(){
        if(undo.isEmpty())return;
        draft.restore(undo.removeLast());
        dragging=false;grip=null;guideX=guideY=-1;
    }
    private static int next(String key,int old,int amount){
        int least=least(key),limit=limit(key);
        //#if MC>=1_20_05
        return least>limit?old:Math.clamp(old+amount,least,limit);
        //#else
        //$$ return least>limit?old:dev.hyperion.client.Java17.clamp(old+amount,least,limit);
        //#endif
    }
    private void resize(Box b,int amount){
        if(b==null)return;
        int old=draft.percent(b.key()),next=next(b.key(),old,amount);
        if(next==old)return;
        remember();
        float bw=b.w()*next/old,bh=b.h()*next/old;
        var resized=new Box(b.key(),0,0,bw,bh,0);
        float left=b.centerX()-bw/2,top=b.centerY()-bh/2;
        pin(resized,left,top,next);
    }
    private void stretch(float x,float y){
        var b=grip.start;
        float edge=edge(selected);
        float roomX=grip.sx<0?b.right()-edge:w-edge-b.x();
        float roomY=grip.sy<0?b.bottom()-edge:h-edge-b.y();
        float max=Math.max(1,Math.min(roomX/b.w(),roomY/b.h()));
        float factor=Math.min(grip.factor(x,y),max);
        boolean map=selected.equals(XaeroMap.KEY);
        int size=next(selected,grip.size,map?XaeroMap.sizeDelta(grip.size,factor):Math.round(grip.size*(factor-1)));
        if(size==draft.percent(selected))return;
        if(size==grip.size){
            draft.restore(undo.getLast());
            return;
        }
        float bw=b.w()*size/grip.size,bh=b.h()*size/grip.size;
        if(map)bw=bh=XaeroMap.side(size)/k;
        while((bw>roomX+.01f||bh>roomY+.01f)&&size>grip.size){
            size--;
            if(map)bw=bh=XaeroMap.side(size)/k;
            else{bw=b.w()*size/grip.size;bh=b.h()*size/grip.size;}
        }
        float left=grip.left(bw),top=grip.top(bh);
        var resized=new Box(selected,left,top,bw,bh,0);
        if(map)draft.foreign.put(selected,XaeroMap.at(left*k,top*k,XaeroMap.side(size),width,height,size));
        else pin(resized,left,top,size);
        dodge(resized,left,top);
    }
    private void pin(Box b,float left,float top,int percent){
        if(OwnPlaces.KEYS.contains(b.key()))
            draft.foreign.computeIfPresent(b.key(),(key,at)->OwnPlaces.move(key,at,left,top,k,width,height,percent));
        else draft.pins.put(b.key(),b.move(left,top,w,h,percent));
    }
    /** Keep the toolbar off the element being edited. */
    private void dodge(Box b,float x,float y){
        dockShift=0;
        float bottom=h-dockHeight();
        boolean conflict=x+b.w()>left()-12&&x<left()+490&&y+b.h()>bottom-59&&y<bottom+(draft.menu?134:72);
        topDock=false;
        if(!conflict)return;
        if(!draft.menu){
            float shift=x+b.w()/2<w/2?x+b.w()+16-left():x-494-left();
            if(Math.abs(shift)<=Math.min(150,w/2-260)){dockShift=shift;return;}
        }
        topDock=y>143;
    }
    private void select(Box b){
        selected=b==null?null:b.key();
        // By default the hotbar and what is around it sit right under the toolbar.
        if(b==null){topDock=false;dockShift=0;}
        else dodge(b,b.x(),b.y());
    }
    private void move(float x,float y,boolean magnetic){
        Box b=find(selected);if(b==null)return;
        guideX=guideY=-1;
        if(magnetic){
            float thresholdX=7,thresholdY=7;
            float xx=x,yy=y,edge=edge(b.key());
            for(int n=-1;n<boxes.size();n++){
                Box other=n<0?null:boxes.get(n);
                if(other==b||other!=null&&!HudPreview.visible(other,draft,selected,width,height))continue;
                float[] xs=n<0?new float[]{edge,w/2,w-edge}:new float[]{other.x(),other.centerX(),other.right()};
                float[] ys=n<0?new float[]{edge,h/2,h-edge}:new float[]{other.y(),other.centerY(),other.bottom()};
                for(int i=0;i<3;i++){
                    float dx=xs[i]-b.w()*i/2-x,dy=ys[i]-b.h()*i/2-y;
                    if(Math.abs(dx)<thresholdX){thresholdX=Math.abs(dx);xx=x+dx;guideX=xs[i];}
                    if(Math.abs(dy)<thresholdY){thresholdY=Math.abs(dy);yy=y+dy;guideY=ys[i];}
                }
            }
            x=xx;y=yy;
        }
        pin(b,x,y,draft.percent(selected));
        dodge(b,x,y);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        float x=(float)e.x()/k,y=(float)e.y()/k;
        if(dragging||pressed>=0)return true;
        if(picking){
            int row=rowAt(x,y);
            if(row>=0&&row<boxes.size()&&e.button()==MOUSE_BUTTON_LEFT)select(boxes.get(row));
            picking=false;
            return true;
        }
        if(overStatus(x,y)&&e.button()==MOUSE_BUTTON_LEFT){
            picking=true;
            //#if MC>=1_20_05
            firstLayer=Math.clamp(boxes.indexOf(find(selected))-rows()/2,0,boxes.size()-rows());
            //#else
            //$$ firstLayer=dev.hyperion.client.Java17.clamp(boxes.indexOf(find(selected))-rows()/2,0,boxes.size()-rows());
            //#endif
            return true;
        }
        if(draft.menu&&e.button()==MOUSE_BUTTON_LEFT&&extras(x,y)>=0){
            menuAction(extras(x,y));return true;
        }
        if(overDock(x,y)){
            int i=button(x,y);
            if(i>=0&&!disabled(i)&&e.button()==MOUSE_BUTTON_LEFT)pressed=i;
            return true;
        }
        if(e.button()==MOUSE_BUTTON_LEFT&&(grip=handle(x,y))!=null){
            remember();dragging=true;return true;
        }
        var b=hit(x,y);
        select(b);
        if(b!=null){
            if(e.button()==MOUSE_BUTTON_RIGHT){remember();draft.reset(selected);}
            else if(e.button()==MOUSE_BUTTON_LEFT){
                remember();dragging=true;
                offsetX=x-b.x();offsetY=y-b.y();
            }
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(dragging&&e.button()==MOUSE_BUTTON_LEFT){
            float x=(float)e.x()/k,y=(float)e.y()/k;
            if(grip!=null)stretch(x,y);
            else move(x-offsetX,y-offsetY,snap&&!e.hasAltDown());
        }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(pressed>=0&&e.button()==MOUSE_BUTTON_LEFT){
            int i=pressed;pressed=-1;
            if(button((float)e.x()/k,(float)e.y()/k)==i&&!disabled(i))switch(i){
                case 0->onClose();
                case 1->undo();
                case 2->{remember();draft.pins.clear();OwnPlaces.KEYS.forEach(draft::reset);draft.hidden.clear();select(null);}
                case 3->snap=!snap;
                case 4,5->resize(find(selected),i==4?-5:5);
                case 6->save();
            }
            return true;
        }
        if(dragging&&e.button()==MOUSE_BUTTON_LEFT){
            if(!undo.isEmpty()&&undo.getLast().same(draft))undo.removeLast();
            dragging=false;grip=null;guideX=guideY=-1;
        }
        return true;
    }
    //#if MC>=1_20_02
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
    //#else
    //$$ @Override public boolean mouseScrolled(double x,double y,double dy){
    //#endif
        if(picking){
            //#if MC>=1_20_05
            firstLayer=Math.clamp(firstLayer-(int)Math.signum(dy)*2,0,boxes.size()-rows());
            //#else
            //$$ firstLayer=dev.hyperion.client.Java17.clamp(firstLayer-(int)Math.signum(dy)*2,0,boxes.size()-rows());
            //#endif
            return true;
        }
        if(!dragging&&pressed<0&&dy!=0&&!overDock((float)x/k,(float)y/k)){
            var b=hit((float)x/k,(float)y/k);
            if(b!=null){selected=b.key();resize(b,dy>0?5:-5);}
        }
        return true;
    }
    @Override public boolean keyPressed(KeyEvent e){
        int code=e.key();
        if(picking){picking=false;if(code!=KEY_TAB)return true;}
        if(pressed>=0){if(code==KEY_ESCAPE)pressed=-1;return true;}
        if(code==KEY_ESCAPE){if(dragging)undo();else onClose();return true;}
        if(code==KEY_Z&&e.hasControlDown()){undo();return true;}
        if(dragging)return true;
        if(code==KEY_RETURN||code==KEY_NUMPADENTER){save();return true;}
        if(code==KEY_TAB&&!boxes.isEmpty()){
            var order=new LinkedHashSet<>(draft.elements());
            for(var box:boxes)order.add(box.key());
            var list=order.stream().filter(t->find(t)!=null).toList();
            int n=list.indexOf(selected==null?"":selected);
            select(find(list.get(Math.floorMod(n+(e.hasShiftDown()?-1:1),list.size()))));
        }
        if(selected!=null){
            var b=find(selected);if(b==null)return true;
            if(code==KEY_BACKSPACE){remember();draft.reset(selected);}
            if(code==KEY_DELETE&&draft.menu)menuAction(0);
            float dx=code==KEY_LEFT?-1:code==KEY_RIGHT?1:0,dy=code==KEY_UP?-1:code==KEY_DOWN?1:0;
            if(dx!=0||dy!=0){
                remember();float step=e.hasShiftDown()?10:1;
                // These mods store whole GUI pixels, which can be wider than one of our units.
                if(OwnPlaces.KEYS.contains(selected))step=Math.max(step,1/k);
                move(b.x()+dx*step,b.y()+dy*step,false);
            }
        }
        return true;
    }
    void save(){
        if(importing!=null)return;
        var original=draft.menu?new HudLayout(hud.settings,true):hud.layout;
        boolean enabled=hud.settings.enabled("custom_home");
        draft.save(hud.settings);
        if(draft.menu)hud.settings.set("custom_home",true);
        try{
            hud.settings.save();
            if(!draft.menu){
                hud.layout=new HudLayout(draft);
                hud.layout.foreign.clear();
                if(!OwnPlaces.save(draft.foreign,foreignBefore)){saveError=true;return;}
            }
            onClose();
        }catch(IOException|SecurityException ex){
            original.save(hud.settings);hud.settings.set("custom_home",enabled);
            saveError=true;HyperionClient.report(ex);
        }
    }
    //#if MC>=26_02_00
    @Override public void onClose(){minecraft.gui.setScreen(parent);}
    //#else
    //$$ @Override public void onClose(){minecraft.setScreen(parent);}
    //#endif
    @Override public void removed(){
        if(importing!=null){importing.interrupt();importing=null;}
        super.removed();
    }
    private int extras(float x,float y){
        float start=w/2-238,top=topDock?138:h-53;
        if(y<top||y>top+36||x<start||x>=start+476)return -1;
        if(x>=start+440)return 5;
        return (x-start)%88<84?(int)((x-start)/88):-1;
    }
    private String status="";
    private void menuTools(Canvas c,float mx,float my){
        float top=topDock?138:h-53;
        String[] labels={selected!=null&&draft.hidden.contains(selected)?UiLang.tr("layout.show"):UiLang.tr("layout.hide"),
            UiLang.tr("layout.picture"),UiLang.tr("layout.video"),UiLang.format("layout.dim",draft.shade+"%"),UiLang.tr("layout.default")};
        int over=extras(mx,my);
        int active=draft.picture.isEmpty()?4:MenuBackdrop.movie(draft.picture)?2:1;
        for(int i=0;i<labels.length;i++){
            float x=w/2-238+88*i;
            boolean enabled=i==0?selected!=null&&!selected.equals("edit"):i==3||importing==null;
            boolean hot=i==over&&enabled;
            c.sliced("hudBg",x,top,84,36,9,hot?hud.settings.hue().fill:0x1a1a1a,.94f);
            c.centered(labels[i],x+42,top+18,15,true,!enabled?0x838383:i==active&&!hot?hud.settings.hue().rgb:WHITE,76);
            //#if MC>=1_21_09
            if(hot)c.g.requestCursor(CursorTypes.POINTING_HAND);
            //#else
            //$$ if(hot)LegacyCursor.request(LegacyCursor.POINTING_HAND);
            //#endif
        }
        boolean pick=over==5&&importing==null;
        c.sliced("hudBg",w/2+202,top,36,36,9,pick?hud.settings.hue().fill:0x1a1a1a,.94f);
        c.icon("plus",w/2+220,top+18,19,importing==null?WHITE:0x838383);
        //#if MC>=1_21_09
        if(pick)c.g.requestCursor(CursorTypes.POINTING_HAND);
        //#else
        //$$ if(pick)LegacyCursor.request(LegacyCursor.POINTING_HAND);
        //#endif
        String hint=importing!=null?"layout.importing":pick?"layout.pick":!status.isEmpty()?status:MenuBackdrop.problem(draft.picture);
        if(hint.isEmpty()&&(over==1||over==2))hint=over==1?"layout.drop":"layout.drop_video";
        if(hint.isEmpty()&&active==2&&!MenuBackdrop.playing())hint="layout.loading_video";
        if(!hint.isEmpty()){
            hint=UiLang.tr(hint);
            float extent=Math.min(w-28,c.width(hint,16,false)+38);
            float yy=topDock?h-68:32;
            c.sliced("hudBg",w/2-extent/2,yy,extent,36,9,0x181818,.97f);
            c.centered(hint,w/2,yy+18,16,false,BODY,extent-24);
        }
    }
    private void menuAction(int i){
        status="";
        switch(i){
            case 0->{
                if(selected!=null&&!selected.equals("edit")){
                    remember();
                    if(!draft.hidden.add(selected))draft.hidden.remove(selected);
                }
            }
            case 1,2->{
                if(importing!=null)return;
                try{
                    java.nio.file.Files.createDirectories(MenuBackdrop.DIR);
                    try(var entries=java.nio.file.Files.list(MenuBackdrop.DIR)){
                        var list=entries.filter(MenuBackdrop::valid).map(p->p.getFileName().toString())
                                .filter(s->MenuBackdrop.movie(s)==(i==2)).sorted().toList();
                        if(list.isEmpty()){status=i==2?"layout.drop_video":"layout.drop";return;}
                        String next=list.get((list.indexOf(draft.picture)+1)%list.size());
                        if(!next.equals(draft.picture)){remember();draft.picture=next;}
                        else if(!MenuBackdrop.problem(next).isEmpty())MenuBackdrop.invalidate();
                    }
                }catch(IOException e){status=i==2?"layout.bad_video":"layout.bad_image";}
            }
            case 3->{remember();draft.shade=draft.shade>=90?0:10*(draft.shade/10+1);}
            case 4->{if(importing==null&&!draft.picture.isEmpty()){remember();draft.picture="";}}
            case 5->{if(importing==null)BackdropPicker.open(this);}
        }
    }
    void pickerFailed(){status="layout.unsupported";}
    @Override public void onFilesDrop(List<java.nio.file.Path> paths){
        if(!draft.menu||paths.isEmpty()||importing!=null)return;
        //#if MC>=1_20_05
        var file=paths.getFirst();
        //#else
        //$$ var file=paths.get(0);
        //#endif
        if(!MenuBackdrop.valid(file)){status="layout.unsupported";return;}
        //#if MC>=1_20_05
        importing=Thread.ofPlatform().daemon().name("Hyperion background import").unstarted(()->{
        //#else
        //$$ importing=Java17.daemon("Hyperion background import").newThread(()->{
        //#endif
            Thread task=Thread.currentThread();
            try{
                String name=MenuBackdrop.importMedia(file);
                minecraft.execute(()->finishImport(task,name,""));
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            catch(IOException|RuntimeException ex){
                String reason=ex instanceof MenuVideo.MissingDecoder?"layout.no_decoder":
                    MenuBackdrop.movie(file.toString())?"layout.bad_video":"layout.bad_image";
                minecraft.execute(()->finishImport(task,"",reason));
            }
        });
        importing.start();
    }
    private void finishImport(Thread task,String name,String reason){
        if(importing!=task)return;
        importing=null;status=reason;
        if(!name.isEmpty()){
            remember();draft.picture=name;
            MenuBackdrop.invalidate();
        }
    }
}
