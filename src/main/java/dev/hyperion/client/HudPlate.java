package dev.hyperion.client;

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
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/** The same atlas corners, border and fill for the HUD and the optional Jade root overlay. */
public final class HudPlate {
    //#if MC>=1_21_11
    private static final Identifier ROOT=Identifier.withDefaultNamespace("root");
    //#elseif MC>=1_21_00
    //$$ private static final ResourceLocation ROOT=ResourceLocation.withDefaultNamespace("root");
    //#else
    //$$ private static final ResourceLocation ROOT=new ResourceLocation("root");
    //#endif
    private static MethodHandle expected;
    private static boolean unsupported;
    private static List<HudLayout.Box> last=List.of();
    private static long measured;
    public interface Rect {
        float hyperion$x();
        float hyperion$y();
        float hyperion$width();
        float hyperion$height();
        void hyperion$y(float value);
    }
    static void remember(List<HudLayout.Box> boxes){
        last=boxes;
        measured=System.nanoTime();
    }
    /** Move Jade's layout rectangle before its animation and mouse mapping, never just the pixels. */
    //#if MC>=1_21_11
    public static void avoid(Identifier tag,Object animation){
    //#else
    //$$ public static void avoid(ResourceLocation tag,Object animation){
    //#endif
        var a=HyperionClient.preferences;
        if(unsupported||a==null||!ROOT.equals(tag)||!a.enabled("jade_style")||last.isEmpty()||
                System.nanoTime()-measured>250_000_000L)return;
        Minecraft mc=Minecraft.getInstance();
        //#if MC>=26_02_00
        if(mc.gui.screen()!=null||mc.level==null||mc.gui.hud.isHidden())return;
        //#else
        //$$ if(mc.screen!=null||mc.level==null||mc.options.hideGui)return;
        //#endif
        Rect r;
        try{
            if(expected==null)expected=MethodHandles.publicLookup().unreflectGetter(animation.getClass()
                    .getField("expectedRect")).asType(MethodType.methodType(Object.class,Object.class));
            if(!((Object)expected.invokeExact(animation) instanceof Rect target))return;
            r=target;
        }catch(Throwable e){unsupported=true;Diagnostics.link("jade",e);return;}
        float k=HudLayout.scale(mc),gap=5*k;
        float x=r.hyperion$x(),y=r.hyperion$y(),w=r.hyperion$width(),h=r.hyperion$height(),top=y;
        // Only resolve overlaps with visible notices. Respect Jade's anchor and its own boss bar offset.
        for(int pass=0;pass<3;pass++){
            float previous=top;
            for(var b:last){
                if(!b.key().equals("music")&&!b.key().endsWith("_warn"))continue;
                if(x<b.right()*k+gap&&x+w>b.x()*k-gap&&top<b.bottom()*k+gap&&top+h>b.y()*k-gap)
                    top=(float)Math.ceil(b.bottom()*k+gap);
            }
            if(top==previous)break;
        }
        if(top!=y&&top+h<=mc.getWindow().getGuiScaledHeight())r.hyperion$y(top);
    }
    private HudPlate(){}
    static void draw(Canvas c,float x,float y,float w,float h,FrameStyle style,float opacity){
        if(!style.classic()){
            FrameSkin.draw(c,x,y,w,h,style,opacity);
            return;
        }
        c.sliced("hudBg",x,y,w,h,9,0x101010,opacity);
        c.sliced("hudRim",x,y,w,h,9,Canvas.WHITE,.21f*opacity);
    }
    //#if MC>=26_01_00
    public static boolean jade(GuiGraphicsExtractor g,Identifier tag,float x,float y,float w,float h,float alpha){
    //#elseif MC>=1_21_11
    //$$ public static boolean jade(GuiGraphics g,Identifier tag,float x,float y,float w,float h,float alpha){
    //#else
    //$$ public static boolean jade(GuiGraphics g,ResourceLocation tag,float x,float y,float w,float h,float alpha){
    //#endif
        return ROOT.equals(tag)&&plate(g,x,y,w,h,alpha);
    }
    //#if MC<1_20_02
    /**
     * Jade 11 has no tag on the main background: it draws that one straight from the overlay, so the
     * caller has already established which box this is.
     */
    //$$ public static boolean jadeMain(GuiGraphics g,float x,float y,float w,float h,float alpha){
        //$$ jadeFade=alpha;
        //$$ return plate(g,x,y,w,h,alpha);
    //$$ }
    /**
     * Jade 11 passes the fade only to the main background, which it draws before the child boxes of
     * the same frame; their own render has no alpha to offer, so they read the value left here.
     */
    //$$ private static float jadeFade=1f;
    //$$ public static float jadeFade(){return jadeFade;}
    //#endif
    //#if MC>=26_01_00
    private static boolean plate(GuiGraphicsExtractor g,float x,float y,float w,float h,float alpha){
    //#else
    //$$ private static boolean plate(GuiGraphics g,float x,float y,float w,float h,float alpha){
    //#endif
        var a=HyperionClient.preferences;
        if(a==null||!a.enabled("jade_style")||w<=0||h<=0)return false;
        var mc=Minecraft.getInstance();
        //#if MC>=1_21_06
        var m=g.pose();
        //#else
        //$$ var m=LegacyPose.of(g);
        //#endif
        float local=(float)Math.hypot(m.m00(),m.m01());
        if(!Float.isFinite(local)||local<=0)return false;
        float scale=HudLayout.scale(mc)*a.percent("hud_scale")*.01f/local;
        // Jade gives its default theme an opacity of .70. Normalize that value once,
        // while preserving its show/hide transition and custom opacity adjustments.
        var style=a.frame(true);
        float opacity=Canvas.clamp(style.opacity()*(alpha/.70f));
        m.pushMatrix();
        try{
            m.translate(x,y).scale(scale);
            draw(new Canvas(g,mc.font),0,0,w/scale,h/scale,style,opacity);
        }finally{m.popMatrix();}
        return true;
    }
}
