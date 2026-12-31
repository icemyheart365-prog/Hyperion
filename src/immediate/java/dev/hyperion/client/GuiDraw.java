package dev.hyperion.client;

import net.minecraft.client.gui.GuiGraphics;
//#if MC<1_21_05
//$$ import com.mojang.blaze3d.systems.RenderSystem;
//$$ import com.mojang.blaze3d.vertex.DefaultVertexFormat;
//$$ import com.mojang.blaze3d.vertex.VertexFormat;
//$$ import net.minecraft.client.Minecraft;
//$$ import net.minecraft.client.renderer.GameRenderer;
//#endif
//#if MC>=1_21_05
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
//#endif
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

final class GuiDraw {
    //#if MC>=1_21_02 && MC<1_21_05
    //$$ private static final java.util.Map<ResourceLocation,RenderType> layers=new java.util.WeakHashMap<>();
    //$$ private static RenderType layer(ResourceLocation id){
        //$$ // The stock text shader discards faint pixels, including the edges of translucent shadows.
        //$$ ResourceLocation key=ResourceLocation.fromNamespaceAndPath(id.getNamespace(),id.getPath());
        //$$ return new RenderType("hyperion_ui",DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,
                //$$ 65536,false,false,()->{
            //$$ RenderSystem.enableBlend();
            //$$ RenderSystem.defaultBlendFunc();
            //$$ RenderSystem.setShader(net.minecraft.client.renderer.CoreShaders.POSITION_TEX_COLOR);
            //$$ RenderSystem.setShaderTexture(0,key);
            //$$ if(key.getPath().startsWith("textures/"))Minecraft.getInstance().getTextureManager().getTexture(key).setFilter(true,false);
        //$$ },RenderSystem::disableBlend){};
    //$$ }
    //#elseif MC>=1_21_00 && MC<1_21_05
    //$$ private static final java.util.Map<ResourceLocation,RenderType> layers=new java.util.WeakHashMap<>();
    //$$ private static RenderType layer(ResourceLocation id){
        //$$ // The stock text shader discards faint pixels, including the edges of translucent shadows.
        //$$ ResourceLocation key=ResourceLocation.fromNamespaceAndPath(id.getNamespace(),id.getPath());
        //$$ return new RenderType("hyperion_ui",DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,
                //$$ 65536,false,false,()->{
            //$$ RenderSystem.enableBlend();
            //$$ RenderSystem.defaultBlendFunc();
            //$$ RenderSystem.setShader(SoftAlpha::shader);
            //$$ RenderSystem.setShaderTexture(0,key);
            //$$ if(key.getPath().startsWith("textures/"))Minecraft.getInstance().getTextureManager().getTexture(key).setFilter(true,false);
        //$$ },RenderSystem::disableBlend){};
    //$$ }
    //#elseif MC<1_21_05
    //$$ private static final java.util.Map<ResourceLocation,RenderType> layers=new java.util.WeakHashMap<>();
    //$$ private static RenderType layer(ResourceLocation id){
        //$$ // The stock text shader discards faint pixels, including the edges of translucent shadows.
        //$$ ResourceLocation key=new ResourceLocation(id.getNamespace(),id.getPath());
        //$$ return new RenderType("hyperion_ui",DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,
                //$$ 65536,false,false,()->{
            //$$ RenderSystem.enableBlend();
            //$$ RenderSystem.defaultBlendFunc();
            //$$ RenderSystem.setShader(SoftAlpha::shader);
            //$$ RenderSystem.setShaderTexture(0,key);
            //$$ if(key.getPath().startsWith("textures/"))Minecraft.getInstance().getTextureManager().getTexture(key).setFilter(true,false);
        //$$ },RenderSystem::disableBlend){};
    //$$ }
    //#endif
    //#if MC>=1_21_05
    private static final java.util.Set<ResourceLocation> ready=new java.util.HashSet<>();
    /** Keeps our own images smooth: the stock GUI render type asks for nearest sampling before every draw. */
    private static final class Smooth extends SimpleTexture {
        Smooth(ResourceLocation id){super(id);}
        @Override public void setFilter(boolean blur,boolean mipmap){super.setFilter(true,false);}
    }
    private static RenderType layer(ResourceLocation id){
        if(id.getNamespace().equals("hyperion")&&id.getPath().startsWith("textures/")&&ready.add(id))
            Minecraft.getInstance().getTextureManager().registerAndLoad(id,new Smooth(id));
        return RenderType.guiTextured(id);
    }
    //#endif
    static void blit(GuiGraphics g,ResourceLocation id,int x,int y,float u,float v,int w,int h,int tw,int th,int tint){
        //#if MC>=1_21_05
        g.blit(GuiDraw::layer,id,x,y,u,v,w,h,tw,th,tint);
        //#else
        //$$ blit(g,id,x,y,u,v,w,h,w,h,tw,th,tint);
        //#endif
    }
    static void blit(GuiGraphics g,ResourceLocation id,int x,int y,float u,float v,int w,int h,int sw,int sh,int tw,int th){
        //#if MC>=1_21_05
        g.blit(GuiDraw::layer,id,x,y,u,v,w,h,sw,sh,tw,th);
        //#else
        //$$ blit(g,id,x,y,u,v,w,h,sw,sh,tw,th,-1);
        //#endif
    }
    static void blit(GuiGraphics g,ResourceLocation id,int x,int y,float u,float v,int w,int h,int sw,int sh,int tw,int th,int tint){
        //#if MC>=1_21_05
        g.blit(GuiDraw::layer,id,x,y,u,v,w,h,sw,sh,tw,th,tint);
        //#elseif MC>=1_21_02
        //$$ var buffer=((dev.hyperion.client.mixin.Buffers)(Object)g).hyperion$buffers().getBuffer(layers.computeIfAbsent(id,GuiDraw::layer));
        //$$ var pose=g.pose().last().pose();
        //$$ float u1=(u+sw)/tw,v1=(v+sh)/th;
        //$$ u/=tw;v/=th;
        //$$ buffer.addVertex(pose,x,y,0).setUv(u,v).setColor(tint);
        //$$ buffer.addVertex(pose,x,y+h,0).setUv(u,v1).setColor(tint);
        //$$ buffer.addVertex(pose,x+w,y+h,0).setUv(u1,v1).setColor(tint);
        //$$ buffer.addVertex(pose,x+w,y,0).setUv(u1,v).setColor(tint);
        //#elseif MC>=1_21_00
        //$$ var buffer=g.bufferSource().getBuffer(layers.computeIfAbsent(id,GuiDraw::layer));
        //$$ var pose=g.pose().last().pose();
        //$$ float u1=(u+sw)/tw,v1=(v+sh)/th;
        //$$ u/=tw;v/=th;
        //$$ buffer.addVertex(pose,x,y,0).setUv(u,v).setColor(tint);
        //$$ buffer.addVertex(pose,x,y+h,0).setUv(u,v1).setColor(tint);
        //$$ buffer.addVertex(pose,x+w,y+h,0).setUv(u1,v1).setColor(tint);
        //$$ buffer.addVertex(pose,x+w,y,0).setUv(u1,v).setColor(tint);
        //#else
        //$$ var buffer=g.bufferSource().getBuffer(layers.computeIfAbsent(id,GuiDraw::layer));
        //$$ var pose=g.pose().last().pose();
        //$$ float u1=(u+sw)/tw,v1=(v+sh)/th;
        //$$ u/=tw;v/=th;
        //$$ buffer.vertex(pose,x,y,0).uv(u,v).color(tint).endVertex();
        //$$ buffer.vertex(pose,x,y+h,0).uv(u,v1).color(tint).endVertex();
        //$$ buffer.vertex(pose,x+w,y+h,0).uv(u1,v1).color(tint).endVertex();
        //$$ buffer.vertex(pose,x+w,y,0).uv(u1,v).color(tint).endVertex();
        //#endif
    }
    private GuiDraw(){}
}
