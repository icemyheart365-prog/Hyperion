package dev.hyperion.client;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static dev.hyperion.client.VoxTools.*;
import static dev.hyperion.client.Canvas.*;

/** Reposition the actual renderer buttons so mouse, keyboard, narration and callbacks stay native. */
public final class VoxLibraryDock {
    private static final int WIDTH=VoxPanel.W+VoxPanel.RAIL;
    private final Screen screen;
    private final VoxPanel panel;
    private final List<?> packs;
    private final Map<?,?> actions,sources,states;
    private final AbstractWidget browse,paste,folder,back,skip,primary;
    private final Field feedback,feedbackColor,picking,importing,autoApply,description,primaryField;
    private final Object[] lastStates;
    private Object lastMessage;
    private boolean wasPicking,wasImporting,wasApplying;
    private final Method key,state,describe,progress,total;
    private record Row(String label,String status,String state,float progress,int y){}
    private final List<Row> rows=new ArrayList<>();
    private final Map<AbstractWidget,Float> hot=new IdentityHashMap<>();
    private int h,sourceY,localY,ready,noticeColor;
    private String notice="",count="";
    private float k,x,y;
    private long last=System.nanoTime(),since;
    private AbstractWidget hovered;

    public static VoxLibraryDock attach(Screen screen){
        try{
            if(!(field(screen.getClass(),"parent").get(screen) instanceof VoxPanel panel))return null;
            var dock=new VoxLibraryDock(screen,panel);
            return dock.update(true)?dock:null;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            HyperionClient.report(ex);return null;
        }
    }
    private VoxLibraryDock(Screen screen,VoxPanel panel) throws ReflectiveOperationException {
        this.screen=screen;
        this.panel=panel;
        detachNativeWidgetRenderables();
        Class<?> type=screen.getClass();
        packs=(List<?>)field(type,"packs").get(screen);
        lastStates=new Object[packs.size()];
        actions=(Map<?,?>)field(type,"actions").get(screen);
        states=(Map<?,?>)field(type,"states").get(screen);
        sources=(Map<?,?>)field(type,"sources").get(screen);
        browse=widget("browse");paste=widget("paste");folder=widget("folder");
        back=widget("back");skip=widget("skip");
        primaryField=field(type,"primary");
        primary=(AbstractWidget)primaryField.get(screen);
        description=field(primary.getClass(),"description");
        feedback=field(type,"feedback");
        feedbackColor=field(type,"feedbackColor");
        picking=field(type,"picking");importing=field(type,"importing");
        autoApply=field(type,"applyWhenReady");
        var pack=packs.getFirst();
        Class<?> status=states.get(pack).getClass();
        key=method(pack.getClass(),"key");
        state=method(status,"state");
        progress=method(status,"progress");
        total=method(status,"totalBytes");
        describe=method(type,"describe",status);
    }
    @SuppressWarnings("unchecked")
    private void detachNativeWidgetRenderables() throws ReflectiveOperationException {
        List<Object> renderables=(List<Object>)field(Screen.class,"renderables").get(screen);
        renderables.removeIf(screen.children()::contains);
    }
    private AbstractWidget widget(String id) throws ReflectiveOperationException {
        return (AbstractWidget)field(screen.getClass(),id).get(screen);
    }
    private static String text(String name,Object... args){
        return Component.translatable("voxlumen.lib.dialog."+name,args).getString();
    }
    private static boolean visible(AbstractWidget b){return b!=null&&b.isVisible();}
    private void place(AbstractWidget b,int left,int top,int width,int height){
        if(!visible(b))return;
        int u=Math.round(x+left*k),v=Math.round(y+top*k);
        b.setX(u);b.setY(v);
        b.setSize(Math.max(1,Math.round(x+(left+width)*k)-u),Math.max(1,Math.round(y+(top+height)*k)-v));
    }
    private void line(int top,int height,List<AbstractWidget> buttons){
        int n=buttons.size();
        for(int i=0;i<n;i++){
            int a=i*368/n,b=(i+1)*368/n;
            place(buttons.get(i),20+a,top,b-a-8,height);
        }
    }
    private static List<AbstractWidget> visibleButtons(Collection<?> buttons){
        var result=new ArrayList<AbstractWidget>();
        for(Object o:buttons)if(o instanceof AbstractWidget b&&visible(b))result.add(b);
        return result;
    }
    public boolean update(boolean force){
        try{
            if(primaryField.get(screen)!=primary)return false;
            var msg=(Component)feedback.get(screen);
            boolean choosing=picking.get(screen)!=null,loading=importing.get(screen)!=null,applying=autoApply.getBoolean(screen);
            boolean changed=force||msg!=lastMessage||choosing!=wasPicking||loading!=wasImporting||applying!=wasApplying;
            for(int i=0;i<packs.size();i++){
                var value=states.get(packs.get(i));
                if(!Objects.equals(value,lastStates[i]))changed=true;
                lastStates[i]=value;
            }
            if(!changed)return true;
            lastMessage=msg;wasPicking=choosing;wasImporting=loading;wasApplying=applying;
            var sourceButtons=visibleButtons(sources.values());
            var localButtons=visibleButtons(Arrays.asList(browse,paste,folder));
            var footer=visibleButtons(Arrays.asList(back,skip,primary));
            int top=68;
            rows.clear();ready=0;
            boolean running=false,failed=false;
            for(Object pack:packs){
                var value=states.get(pack);
                String status=((Enum<?>)state.invoke(value)).name();
                if(status.equals("READY"))ready++;
                boolean busy=status.equals("DOWNLOADING");
                running|=busy;
                failed|=status.equals("ERROR");
                String title=Component.translatable("voxlumen."+key.invoke(pack)).getString();
                float amount=busy&&(long)total.invoke(value)>0?(float)progress.invoke(value):-1;
                rows.add(new Row(title,(String)describe.invoke(screen,value),status,amount,top));
                top+=56;
            }
            count=text("count",ready,packs.size());
            sourceY=sourceButtons.isEmpty()?0:top;
            if(sourceY!=0)top+=80;
            localY=localButtons.isEmpty()?0:top;
            if(localY!=0)top+=80;
            h=top+122;
            k=Math.min(panel.k,(screen.height-12f)/h);
            x=VoxPanel.onLeft()?14*k:screen.width-(WIDTH+14)*k;
            y=(screen.height-h*k)*.5f;
            noticeColor=SUB;
            if(choosing)notice=text("selecting");
            else if(loading)notice=text("importing");
            else if(running)notice=text(applying?"waitApply":"wait");
            else if(msg!=null){notice=msg.getString();noticeColor=feedbackColor.getInt(screen)&0xffffff;}
            else if(failed){notice=text("failure");noticeColor=WARM;}
            else if(ready==packs.size()){notice=text(skip!=null?"confirm":"allReady");noticeColor=MINT;}
            else notice=localButtons.isEmpty()?"":text("dropHint");
            for(int i=0;i<packs.size();i++)place((AbstractWidget)actions.get(packs.get(i)),282,rows.get(i).y+9,98,36);
            line(sourceY+31,37,sourceButtons);
            line(localY+31,37,localButtons);
            line(h-54,40,footer);
            return true;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            HyperionClient.report(ex);return false;
        }
    }
    public void background(GuiGraphicsExtractor g){panel.extractBackground(g);}
    public void draw(GuiGraphicsExtractor g){
        var prefs=HyperionClient.preferences;
        int tint=prefs.hue().rgb,ink=blend(tint,WHITE,.55f),fill=prefs.hue().fill;
        long now=System.nanoTime();
        float ease=prefs.enabled("motion")?1-(float)Math.exp(-22*Math.clamp((now-last)*1e-9f,0,.1f)):1;
        last=now;
        var c=new Canvas(g,Minecraft.getInstance().font);
        c.translate(x,y);g.pose().scale(k);
        for(int i=6;i>0;i--)c.sliced("hudBg",-i,3-i,WIDTH+2*i,h+2*i,9,0,.01f*(7-i));
        c.sliced("hudBg",0,0,WIDTH,h,9,0x181819,.978f-prefs.percent("transparency")*.0016f);
        c.sliced("hudRim",0,0,WIDTH,h,9,WHITE,.185f);
        c.icon(Catalog.VOX,37,31,34,WHITE);
        c.bounded(screen.getTitle().getString(),65,22,18,true,BODY,204);
        c.text("VoxLumen",65,43,13,false,SUB);
        c.right(c.fit(count,14,true,112),380,30,14,true,ready==rows.size()?MINT:ink);
        c.rail(20,60,360,3,WHITE,.10f);
        c.rail(20,60,360f*ready/rows.size(),3,MINT,.86f);
        for(Row row:rows){
            int cy=row.y+27;
            int color=switch(row.state){
                case "READY"->MINT;
                case "DOWNLOADING"->ink;
                case "ERROR"->WARM;
                case "CANCELLED"->0xffce79;
                default->SUB;
            };
            c.icon("dot",27,cy-8,7,color);
            c.bounded(row.label,41,cy-9,15,true,BODY,234);
            c.bounded(row.status,41,cy+10,13,false,color,232);
            if(row.state.equals("DOWNLOADING")){
                c.rail(41,cy+22,224,3,WHITE,.13f);
                float start=row.progress<0&&prefs.enabled("motion")?(float)(84+84*Math.sin(now*4e-9)):0;
                c.rail(41+start,cy+22,row.progress<0?56:224*clamp(row.progress),3,tint,1);
            }
            if(row.state.equals("READY"))c.icon("check",331,cy,21,MINT);
        }
        if(sourceY!=0)section(c,sourceY,"sources",ink);
        if(localY!=0)section(c,localY,"localFiles",ink);
        if(!notice.isBlank()){
            var lines=c.wrap(notice,358,2,14);
            for(int i=0;i<lines.size();i++)c.centered(lines.get(i),200,h-94+18*(i-(lines.size()-1)*.5f),14,false,noticeColor,360);
        }
        c.line(20,h-66,360,1,WHITE,.1f);
        AbstractWidget next=null,keyboard=null;
        for(var child:screen.children())if(child instanceof AbstractWidget b&&visible(b)){
            boolean over=b.isMouseOver(g.mouseX(),g.mouseY());
            if(over)next=b;
            if(b.isFocused())keyboard=b;
            if(over&&b.active)g.requestCursor(CursorTypes.POINTING_HAND);
            float hotness=hot.getOrDefault(b,0f);
            hotness+=((over&&b.active?1:0)-hotness)*ease;hot.put(b,hotness);
            float bx=(b.getX()-x)/k,by=(b.getY()-y)/k,w=b.getWidth()/k,bh=b.getHeight()/k;
            int color=b==primary?blend(fill,WHITE,.13f*hotness):WHITE;
            c.sliced("dockButton",bx,by,w,bh,11,color,b==primary&&b.active?1:.07f+.11f*hotness);
            if(b.isFocused())c.sliced("hudRim",bx,by,w,bh,9,ink,.90f);
            c.centered(b.getMessage().getString(),bx+w/2,by+bh/2,15,true,b.active?BODY:SUB,w-14);
        }
        if(next==null)next=keyboard;
        if(next!=hovered){hovered=next;since=now;}
        if(hovered!=null&&(hovered.isFocused()||now-since>450000000L))tip(c,hovered);
        c.restore();ModernText.flush();
    }
    private static void section(Canvas c,int top,String id,int ink){
        c.line(20,top,360,1,WHITE,.09f);
        c.bounded(UiLang.tr("vox."+id),21,top+16,14,true,ink,350);
    }
    private void tip(Canvas c,AbstractWidget b){
        try{
            if(!(description.get(b) instanceof Component help)||help.getString().isBlank())return;
            var lines=c.wrap(help.getString(),324,6,14);
            float height=lines.size()*19+16;
            float by=(b.getY()-y)/k,bottom=by+b.getHeight()/k+6;
            float top=bottom+height<h-6?bottom:Math.max(6,by-height-6);
            c.sliced("hudBg",24,top,352,height,9,0x343436,1);
            c.sliced("hudRim",24,top,352,height,9,WHITE,.25f);
            for(int i=0;i<lines.size();i++)c.bounded(lines.get(i),38,top+17+19*i,14,false,BODY,324);
        }catch(IllegalAccessException ex){HyperionClient.report(ex);}
    }
}
