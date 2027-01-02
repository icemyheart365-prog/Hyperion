package dev.hyperion.client;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The judgements the diagnosis makes about a target class, against classes built by hand. Each case
 * here stands for one way a real target drifted away from what an injection declared.
 */
class MixinScanTest {
    private static final String MIXIN="dev.hyperion.client.mixin.LegacyHudMixin";
    private static final String TARGET="net/minecraft/client/gui/Gui";

    private static ClassNode target(){
        var node=new ClassNode();
        node.name=TARGET;
        node.methods=new java.util.ArrayList<>();
        return node;
    }
    private static MethodNode method(ClassNode node,String name,String desc){
        var method=new MethodNode(Opcodes.ACC_PRIVATE,name,desc,null,null);
        node.methods.add(method);
        return method;
    }
    /** The handler a mixin merged into the target, named the way Mixin renames one. */
    private static MethodNode handler(ClassNode node,String name,String owner){
        var method=method(node,name,"()V");
        method.visibleAnnotations=new java.util.ArrayList<>();
        var mark=new AnnotationNode(MixinScan.MERGED);
        mark.values=List.of("mixin",owner);
        method.visibleAnnotations.add(mark);
        return method;
    }
    private static void calls(MethodNode from,String name,String desc){
        from.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,TARGET,name,desc,false));
    }
    private static MixinScan.Hook hook(String name,String... methods){
        return new MixinScan.Hook(name,"Inject",List.of(methods),List.of("HEAD"),List.of());
    }

    /**
     * One injection covering five methods. When a target method is removed outright, its selector must
     * stay in the count: four hits out of five declared, not four out of four.
     */
    @Test void aRemovedTargetStillCounts(){
        var node=target();
        var names=new String[]{"renderHearts","renderArmor","renderFood","renderAir","renderChat"};
        var hook=hook("hyperion$private",names);
        handler(node,"hyperion$private",MIXIN);
        // Every method but renderChat is there, and every one of them calls the handler.
        for(var name:names){
            if(name.equals("renderChat"))continue;
            calls(method(node,name,"()V"),"hyperion$private","()V");
        }
        var report=MixinScan.inspect(node,MIXIN,hook,1);
        assertFalse(report.complete(),"a declaration is missing, so this is not a clean hit");
        assertEquals(5,report.declared());
        assertEquals(1,report.lost(),"only renderChat is lost");
        assertEquals(List.of("renderChat"),report.missing());
        assertTrue(report.missed().isEmpty(),"the four that are there all reach the handler");
    }

    /**
     * Two targets that must each guard their own entry. The game calls one from the other, and that
     * ordinary call is not a way in: the second still has nothing at its own head.
     */
    @Test void anOrdinaryCallBetweenTargetsIsNotAHit(){
        var node=target();
        var hook=hook("hyperion$guard","startDestroyBlock","continueDestroyBlock");
        handler(node,"hyperion$guard",MIXIN);
        calls(method(node,"startDestroyBlock","()V"),"hyperion$guard","()V");
        // The game's own call, on the branch that switches target. No injection of ours rides on it.
        calls(method(node,"continueDestroyBlock","()V"),"startDestroyBlock","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,1);
        assertFalse(report.complete(),"continueDestroyBlock has no guard of its own");
        assertEquals(List.of("continueDestroyBlock()V"),report.missed());
        assertEquals(1,report.lost());
    }

    /** A helper the compiler made is a way in, so a target that only calls that still counts as hit. */
    @Test void aSyntheticHelperIsAWayIn(){
        var node=target();
        var hook=hook("hyperion$guard","renderHearts");
        handler(node,"hyperion$guard",MIXIN);
        var bridge=new MethodNode(Opcodes.ACC_PRIVATE|Opcodes.ACC_SYNTHETIC,"lambda$render$0","()V",null,null);
        node.methods.add(bridge);
        calls(bridge,"hyperion$guard","()V");
        calls(method(node,"renderHearts","()V"),"lambda$render$0","()V");
        assertTrue(MixinScan.inspect(node,MIXIN,hook,1).complete());
    }

    /**
     * Another mod overwrote the target and left its own merge mark on it. The method is still ours to
     * reach, so it must not drop out of the candidates and be reported as gone.
     */
    @Test void aMethodAnotherModMergedIsStillATarget(){
        var node=target();
        var hook=hook("hyperion$plate","render");
        handler(node,"hyperion$plate",MIXIN);
        var render=handler(node,"render","some.other.mod.mixin.BoxStyleMixin");
        render.name="render";
        calls(render,"hyperion$plate","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,1);
        assertTrue(report.complete(),"the overwritten method carries our injection");
        assertFalse(report.nothing(),"it must not be reported as a missing target method");
    }

    /** A plain name takes at most one method, so an overload added later is not a second target. */
    @Test void anOverloadIsNotASecondTarget(){
        var node=target();
        var hook=hook("hyperion$offset","getHudOffsetForPotions");
        handler(node,"hyperion$offset",MIXIN);
        calls(method(node,"getHudOffsetForPotions","()I"),"hyperion$offset","()V");
        method(node,"getHudOffsetForPotions","(Z)I");
        assertTrue(MixinScan.inspect(node,MIXIN,hook,1).complete(),"the overload is not declared");
    }

    /**
     * One selector over two target classes. The refmap holds a name per class and hands the whole list
     * to each, so the name meant for the other class must not count against this one: one of one, hit.
     */
    @Test void aNameTheRefmapGaveAnotherClassIsNotMissing(){
        var node=target();
        // What the refmap makes of method="getBounds" when the mixin spans two render states.
        var hook=hook("hyperion$bounds","method_71526","method_71527");
        handler(node,"hyperion$bounds",MIXIN);
        calls(method(node,"method_71526","()V"),"hyperion$bounds","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,2);
        assertTrue(report.complete(),"this class carries the injection on the name that is its own");
        assertEquals(1,report.declared(),"the other class's name is not a declaration here");
        assertEquals(0,report.lost());
    }

    /** The same shape with one target class is a method that went: it still counts against the hook. */
    @Test void withOneTargetClassAMissingNameStillCounts(){
        var node=target();
        var hook=hook("hyperion$bounds","renderHearts","renderChat");
        handler(node,"hyperion$bounds",MIXIN);
        calls(method(node,"renderHearts","()V"),"hyperion$bounds","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,1);
        assertFalse(report.complete());
        assertEquals(2,report.declared());
        assertEquals(List.of("renderChat"),report.missing());
    }

    /** Across classes too, a target that is there but unreached is a real miss, not a remapped name. */
    @Test void acrossClassesAnUnreachedTargetIsStillAMiss(){
        var node=target();
        var hook=hook("hyperion$bounds","method_71526","method_71527");
        handler(node,"hyperion$bounds",MIXIN);
        calls(method(node,"method_71526","()V"),"hyperion$bounds","()V");
        method(node,"method_71527","()V");   // 本类确有此方法，却没有注入
        var report=MixinScan.inspect(node,MIXIN,hook,2);
        assertFalse(report.complete(),"a method that is here and unreached is a miss");
        assertEquals(List.of("method_71527()V"),report.missed());
    }

    /** Nothing of the kind the hook names: the target method is gone for good. */
    @Test void aVanishedMethodIsReportedAsMissing(){
        var node=target();
        var hook=hook("hyperion$plate","update");
        handler(node,"hyperion$plate",MIXIN);
        method(node,"render","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,1);
        assertTrue(report.nothing());
        assertEquals(List.of("update"),report.missing());
    }

    /**
     * Across classes, with every selector coming up empty on this one: the names cannot all belong to
     * the other target, so the hook found nothing here and must not pass for a complete one.
     */
    @Test void acrossClassesAClassWithNoTargetAtAllIsNotComplete(){
        var node=target();
        var hook=hook("hyperion$bounds","method_71526","method_71527");
        handler(node,"hyperion$bounds",MIXIN);
        method(node,"renderSomethingElse","()V");   // 目标方法都改了名，一个也不在
        var report=MixinScan.inspect(node,MIXIN,hook,2);
        assertTrue(report.nothing(),"not one method of this hook is here");
        assertFalse(report.complete(),"zero hits is never a success");
        assertEquals(List.of("method_71526","method_71527"),report.missing());
    }

    /** The alias case still holds: one name lands here, the other is the refmap's for the other class. */
    @Test void acrossClassesOneHitKeepsTheOtherNameAnAlias(){
        var node=target();
        var hook=hook("hyperion$bounds","getBounds","method_71527");
        handler(node,"hyperion$bounds",MIXIN);
        calls(method(node,"getBounds","()V"),"hyperion$bounds","()V");
        var report=MixinScan.inspect(node,MIXIN,hook,2);
        assertTrue(report.complete());
        assertEquals(List.of(),report.missing());
    }
}
