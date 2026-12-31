package dev.hyperion.client;

import java.lang.reflect.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import static dev.hyperion.client.HudLayout.*;

/** Jade keeps its own place and size. While editing, Jade itself draws its example there, and only saving keeps the change. */
public final class JadePlace {
    static final String KEY="jade";
    static final Identifier LAYER=Identifier.fromNamespaceAndPath("jade","main");
    /** The range of Jade's own setting. */
    static final int MIN=20,MAX=200;
    private static boolean unavailable=!FabricLoader.getInstance().isModLoaded("jade");
    private static Api api;
    /** Of the example without any scale, once Jade has drawn it. */
    private static int contentW=108,contentH=26;
    /** What to go back to when the editor is left without saving. */
    private static Place kept;
    private static boolean shown,drawing;
    private JadePlace(){}

    /** Fractions as Jade stores them. Its vertical position counts from the bottom. */
    record Place(float x,float y,float anchorX,float anchorY,float scale){
        Place sized(int percent){return new Place(x,y,anchorX,anchorY,percent*.01f);}
    }
    private record Api(Method config,Method general,Method overlay,Method access,Method save,Method enabled,Method flip,
            Method[] get,Method[] set,Method threshold,Method handler,Field root,Method clear,Method render,Method clearLinger,
            Field expected,Field rect,Field scale,Method width,Method height,Method setWidth){
        static Api load() throws ReflectiveOperationException {
            var config=type("snownee.jade.api.config.IWailaConfig");
            var overlay=type("snownee.jade.api.config.IWailaConfig$Overlay");
            var handler=type("snownee.jade.overlay.WailaTickHandler");
            var animation=type("snownee.jade.api.ui.TooltipAnimation");
            var rect=type("snownee.jade.api.ui.Rect2f");
            String[] names={"OverlayPosX","OverlayPosY","AnchorX","AnchorY","OverlayScale"};
            var get=new Method[names.length];
            var set=new Method[names.length];
            for(int i=0;i<names.length;i++){
                get[i]=overlay.getMethod("get"+names[i]);
                set[i]=overlay.getMethod("set"+names[i],float.class);
            }
            return new Api(config.getMethod("get"),config.getMethod("general"),config.getMethod("overlay"),
                config.getMethod("accessibility"),config.getMethod("save"),
                type("snownee.jade.api.config.IWailaConfig$General").getMethod("shouldDisplayTooltip"),
                type("snownee.jade.api.config.IWailaConfig$Accessibility").getMethod("tryFlip",float.class),
                get,set,overlay.getMethod("getAutoScaleThreshold"),
                type("snownee.jade.JadeClient").getMethod("tickHandler"),handler.getField("rootElement"),
                handler.getMethod("clearState"),
                type("snownee.jade.overlay.OverlayRenderer").getMethod("renderOverlay478757",GuiGraphicsExtractor.class,float.class),
                type("snownee.jade.overlay.OverlayRenderer").getMethod("clearLingerTooltip"),
                animation.getField("expectedRect"),animation.getField("rect"),animation.getField("scale"),
                rect.getMethod("getWidth"),rect.getMethod("getHeight"),rect.getMethod("setWidth",float.class));
        }
        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(name,true,JadePlace.class.getClassLoader());
        }
        Object options() throws ReflectiveOperationException {return overlay.invoke(config.invoke(null));}
        Place read() throws ReflectiveOperationException {
            var from=options();
            var v=new float[get.length];
            for(int i=0;i<v.length;i++)v[i]=(float)get[i].invoke(from);
            return new Place(v[0],v[1],v[2],v[3],v[4]);
        }
        void write(Place p) throws ReflectiveOperationException {
            var to=options();
            float[] v={p.x,p.y,p.anchorX,p.anchorY,p.scale};
            for(int i=0;i<v.length;i++)set[i].invoke(to,v[i]);
        }
        /** Jade can mirror its place for left-handed players. Doing it twice changes nothing. */
        float flip(float x) throws ReflectiveOperationException {return (float)flip.invoke(access.invoke(config.invoke(null)),x);}
        /** Jade shrinks what would be too tall for the window. */
        float zoom(Place p,int screen) throws ReflectiveOperationException {
            float limit=screen*(float)threshold.invoke(options());
            return contentH*p.scale>limit?Math.max(p.scale*.5f,limit/contentH):p.scale;
        }
    }
    private interface Call<T>{T run(Api api) throws ReflectiveOperationException;}
    private static <T> T call(T fallback,Call<T> action){
        if(unavailable)return fallback;
        try{
            if(api==null)api=Api.load();
            return action.run(api);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){
            unavailable=true;HyperionClient.report(e);
            return fallback;
        }
    }

    /** Null while Jade is off, hidden for privacy or cannot be read. */
    static Place placement(){
        return HyperionClient.hiding()?null:call(null,a->
            (boolean)a.enabled.invoke(a.general.invoke(a.config.invoke(null)))?a.read():null);
    }
    static Place standard(){return new Place(.5f,1,.5f,0,1);}
    static int percent(Place place){return Math.round(place.scale*100);}
    /** As in Jade's own layout. */
    static Box box(Place p,float k,int width,int height){
        return call(null,a->{
            float zoom=a.zoom(p,height);
            int w=(int)(contentW*zoom),h=(int)(contentH*zoom);
            int x=(int)(width*a.flip(p.x)-w*a.flip(p.anchorX)),y=(int)(height*(1-p.y)-h*p.anchorY);
            return new Box(KEY,x/k,y/k,w/k,h/k,zoom/k);
        });
    }
    /** The same fraction for the screen and the box, so that it stays on screen whatever Jade has to show. */
    static Place move(Place place,float left,float top,float k,int width,int height,int percent){
        return call(place,a->{
            var sized=new Place(0,0,0,0,percent==percent(place)?place.scale:percent*.01f);
            float zoom=a.zoom(sized,height);
            float x=a.flip(fraction(left*k,width-(int)(contentW*zoom))),y=fraction(top*k,height-(int)(contentH*zoom));
            return new Place(x,1-y,x,y,sized.scale);
        });
    }
    /** Jade cuts off fractions of a pixel, so aim for the middle of one. */
    static float fraction(float at,int room){
        if(room<=0||Math.abs(at-room*.5f)<.25f)return .5f;
        int pixel=Math.round(at);
        return pixel<=0?0:pixel>=room?1:(pixel+.5f)/room;
    }
    static boolean save(Place place){
        return call(false,a->{
            a.write(place);
            a.save.invoke(a.config.invoke(null));
            kept=null;
            return true;
        });
    }

    private static Place draft(){
        return !unavailable&&Minecraft.getInstance().gui.screen() instanceof LayoutScreen screen&&
            screen.draft.foreign.get(KEY) instanceof Place place?place:null;
    }
    /** Whether Jade should show its example, as it does in its own editor. */
    public static boolean editing(){return draft()!=null;}
    /** Whether to skip what Jade would draw below the editor, if it has been set to stay visible there. */
    public static boolean covered(){return !drawing&&editing();}
    /** Jade usually draws nothing while a screen is open, and nothing at all outside of a world. */
    static void draw(Canvas c,Box box,Place place,float k){
        if(Minecraft.getInstance().level==null){
            c.sliced("hudBg",box.x(),box.y(),box.w(),box.h(),9,0x101010,.8f);
            c.centered(UiLang.tr("option.jade"),box.centerX(),box.centerY(),Math.min(16,box.h()*.5f),true,Canvas.BODY,box.w()-8);
            return;
        }
        c.g.pose().pushMatrix();
        c.g.pose().scale(1/k);
        drawing=true;
        try{
            call(null,a->{
                prepare(a,place);
                return a.render.invoke(null,c.g,1f);
            });
        }finally{
            drawing=false;
            c.g.pose().popMatrix();
        }
    }
    private static void prepare(Api a,Place place) throws ReflectiveOperationException {
        shown=true;
        var handler=a.handler.invoke(null);
        // Otherwise what was looked at before stays in place of the example.
        if(a.root.get(handler)!=null)a.clear.invoke(handler);
        var now=a.read();
        if(!now.equals(place)){
            if(kept==null)kept=now;
            a.write(place);
        }
    }
    /** After Jade has laid out its box. */
    public static void measure(Object animation){
        if(!editing())return;
        call(null,a->{
            float zoom=a.scale.getFloat(animation);
            var box=a.expected.get(animation);
            int w=(int)Math.ceil((float)a.width.invoke(box)/zoom-.001f),h=(int)Math.ceil((float)a.height.invoke(box)/zoom-.001f);
            if(w>0&&h>0){contentW=w;contentH=h;}
            // Without a previous box there is no transition, which would trail behind the pointer.
            a.setWidth.invoke(a.rect.get(animation),0f);
            return null;
        });
    }
    /** When the editor closes, saved or not. */
    static void finish(){
        if(!shown)return;
        shown=false;
        call(null,a->{
            if(kept!=null)a.write(kept);
            a.clearLinger.invoke(null);
            return null;
        });
        kept=null;
    }
}
