package dev.hyperion.client;

import java.lang.reflect.*;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static dev.hyperion.client.HudLayout.*;

/**
 * The info lines of MiniHUD, which keeps one of nine alignments and an offset. The alignment follows the ninth
 * of the screen they are in, so that they stay there in a window of any size.
 */
final class MiniHudPlace {
    static final String KEY="minihud";
    static final int MIN=20,MAX=300;
    private static final int LINE=11;
    private static final List<String> SAMPLE=List.of("60 fps","XYZ: 0.00 / 64.0000 / 0.00","Facing: north (Negative Z)");
    private static boolean unavailable=!FabricLoader.getInstance().isModLoaded("minihud");
    private static Api api;
    private MiniHudPlace(){}

    /** Below 0 it is at the left or top, above 0 at the right or bottom. The offset is in pixels of the scaled text, never negative. */
    record Place(int column,int row,int x,int y,double scale){
        Place sized(int percent){return new Place(column,row,x,y,percent*.01);}
        private String alignment(){
            String v=row<0?"TOP":row>0?"BOTTOM":"CENTER",h=column<0?"LEFT":column>0?"RIGHT":"CENTER";
            return column==0&&row==0?"CENTER":v+"_"+h;
        }
    }
    private record Api(Object shown,Method on,Object alignment,Method option,Method choose,Class<?> alignments,
            Object x,Object y,Method integer,Method setInteger,Object scale,Method decimal,Method setDecimal,
            Object color,Object back,Method argb,Object plate,Object shadow,Method flag,
            Object handler,Field lines,Method context,Method render,Method save){
        static Api load() throws ReflectiveOperationException {
            String options="fi.dy.masa.malilib.config.options.";
            var generic=type("fi.dy.masa.minihud.config.Configs$Generic");
            var colors=type("fi.dy.masa.minihud.config.Configs$Colors");
            var list=type(options+"ConfigOptionList");
            var integer=type(options+"ConfigInteger");
            var decimal=type(options+"ConfigDouble");
            var alignments=type("fi.dy.masa.malilib.config.HudAlignment");
            var context=type("fi.dy.masa.malilib.render.GuiContext");
            var handler=type("fi.dy.masa.minihud.event.RenderHandler");
            var lines=handler.getDeclaredField("lines");
            lines.setAccessible(true);
            return new Api(value(generic,"MAIN_RENDERING_TOGGLE"),type(options+"ConfigBooleanHotkeyed").getMethod("getBooleanValue"),
                value(generic,"HUD_ALIGNMENT"),list.getMethod("getOptionListValue"),
                list.getMethod("setOptionListValue",type("fi.dy.masa.malilib.config.IConfigOptionListEntry")),alignments,
                value(generic,"TEXT_POS_X"),value(generic,"TEXT_POS_Y"),
                integer.getMethod("getIntegerValue"),integer.getMethod("setIntegerValue",int.class),
                value(generic,"FONT_SCALE"),decimal.getMethod("getDoubleValue"),decimal.getMethod("setDoubleValue",double.class),
                value(colors,"TEXT_COLOR"),value(colors,"TEXT_BACKGROUND_COLOR"),type(options+"ConfigColor").getMethod("getIntegerValue"),
                value(generic,"USE_TEXT_BACKGROUND"),value(generic,"USE_FONT_SHADOW"),type(options+"ConfigBoolean").getMethod("getBooleanValue"),
                handler.getMethod("getInstance").invoke(null),lines,context.getMethod("fromGuiGraphics",GuiGraphicsExtractor.class),
                type("fi.dy.masa.malilib.render.RenderUtils").getMethod("renderText",context,int.class,int.class,double.class,
                    int.class,int.class,alignments,boolean.class,boolean.class,boolean.class,List.class),
                type("fi.dy.masa.minihud.config.Configs").getMethod("saveToFile"));
        }
        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(name,true,MiniHudPlace.class.getClassLoader());
        }
        private static Object value(Class<?> owner,String name) throws ReflectiveOperationException {return owner.getField(name).get(null);}
        private Object constant(Place p) throws ReflectiveOperationException {return alignments.getField(p.alignment()).get(null);}
        Place read() throws ReflectiveOperationException {
            String at=((Enum<?>)option.invoke(alignment)).name();
            return new Place(at.endsWith("LEFT")?-1:at.endsWith("RIGHT")?1:0,at.startsWith("TOP")?-1:at.startsWith("BOTTOM")?1:0,
                (int)integer.invoke(x),(int)integer.invoke(y),(double)decimal.invoke(scale));
        }
        /** What was last shown. MiniHUD does not refresh it while a screen is open, and has nothing to show outside of a world. */
        List<?> text() throws ReflectiveOperationException {
            var text=(List<?>)lines.get(handler);
            return text.isEmpty()||Minecraft.getInstance().level==null?SAMPLE:text;
        }
        int width() throws ReflectiveOperationException {
            int width=0;
            for(var line:text())width=Math.max(width,Minecraft.getInstance().font.width((String)line));
            return width;
        }
        int height() throws ReflectiveOperationException {return text().size()*LINE;}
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

    /** Null while MiniHUD is off, hidden for privacy or cannot be read. */
    static Place placement(){
        return HyperionClient.hiding()?null:call(null,a->(boolean)a.on.invoke(a.shown)?a.read():null);
    }
    static Place standard(){return new Place(-1,-1,4,4,.5);}
    static int percent(Place place){return (int)Math.round(place.scale*100);}
    /**
     * As in MaLiLib's own layout, with the margin of 2 that it draws around the text. Without the shift for the
     * effect icons in the top right corner, which comes and goes with them.
     */
    static Box box(Place p,float k,int width,int height){
        return call(null,a->{
            if(p.scale<.0125)return null;
            int w=a.width(),h=a.height();
            double sw=width/p.scale,sh=height/p.scale;
            int x=p.column<0?p.x+2:(int)(p.column>0?sw-w-p.x-2:sw/2-w/2.-p.x);
            int y=p.row<0?p.y+2:(int)(p.row>0?sh-(h-2)-p.y:sh/2-(h-2)/2.+p.y);
            float unit=(float)p.scale/k;
            return new Box(KEY,(x-2)*unit,(y-2)*unit,(w+2)*unit,h*unit,unit);
        });
    }
    /**
     * Each axis is aligned to the third of the screen that the middle of the lines is in. MiniHUD can only move
     * them left and down from the middle, so to the right of it or above it, the nearest edge is used instead.
     */
    static Place move(Place place,float left,float top,float k,int width,int height,int percent){
        return call(place,a->{
            double scale=percent==percent(place)?place.scale:percent*.01;
            int w=a.width(),h=a.height();
            double sw=width/scale,sh=height/scale,x=left*k/scale+2,y=top*k/scale+2;
            double midX=(x+w/2.)/sw,midY=(y-2+h/2.)/sh;
            int column=midX<1/3.?-1:midX>2/3.?1:0,row=midY<1/3.?-1:midY>2/3.?1:0;
            double atX=sw/2-w/2.-x,atY=y-(sh/2-(h-2)/2.);
            // The margin puts the lines up to a pixel and a half off when they are exactly in the middle.
            if(column==0&&atX<-1.5)column=1;
            if(row==0&&atY<-1.5)row=-1;
            // MaLiLib cuts off fractions of a pixel, so these undo exactly that.
            int px=column<0?(int)Math.round(x-2):floor(column>0?sw-w-2-x:atX);
            int py=row<0?(int)Math.round(y-2):row>0?floor(sh-(h-2)-y):-floor(-atY);
            return new Place(column,row,Math.max(0,px),Math.max(0,py),scale);
        });
    }
    private static int floor(double at){return (int)Math.floor(at+.02);}
    static void draw(Canvas c,Place p,float k){
        c.g.pose().pushMatrix();
        c.g.pose().scale(1/k);
        try{
            call(null,a->a.render.invoke(null,a.context.invoke(null,c.g),p.x,p.y,p.scale,a.argb.invoke(a.color),a.argb.invoke(a.back),
                a.constant(p),a.flag.invoke(a.plate),a.flag.invoke(a.shadow),false,a.text()));
        }finally{c.g.pose().popMatrix();}
    }
    static boolean save(Place p){
        return call(false,a->{
            a.choose.invoke(a.alignment,a.constant(p));
            a.setInteger.invoke(a.x,p.x);
            a.setInteger.invoke(a.y,p.y);
            a.setDecimal.invoke(a.scale,p.scale);
            a.save.invoke(null);
            return true;
        });
    }
}
