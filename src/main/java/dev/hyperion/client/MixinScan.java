package dev.hyperion.client;

import java.util.*;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * The bytecode half of the diagnosis: what an injection declares and whether the target class carries it.
 * Nothing here touches Mixin or the game, so the judgement can be checked against a class built by hand.
 */
final class MixinScan {
    static final String MERGED="Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    /** A class can hold many helpers. Stop rather than walk a pathological one. */
    private static final int REACH=400;
    private MixinScan(){}

    record Hook(String name,String kind,List<String> methods,List<String> points,List<String> slices){}
    /** What one selector of a hook found: a plain name takes one method, a wildcard may take several. */
    record Found(String selector,List<MethodNode> matching,List<MethodNode> named){}
    record Match(List<Found> found){
        List<MethodNode> matching(){
            var all=new ArrayList<MethodNode>();
            for(var one:found)all.addAll(one.matching());
            return all;
        }
        List<MethodNode> named(){
            var all=new ArrayList<MethodNode>();
            for(var one:found)all.addAll(one.named());
            return all;
        }
    }
    /**
     * The methods of the target a hook may name. Another mod's overwrite leaves its own merge mark on a
     * method that is still ours to reach, so only the handlers this mixin brought are not targets.
     */
    static List<MethodNode> targets(ClassNode node,String mixin){
        var own=new ArrayList<MethodNode>();
        for(var method:node.methods)if(!mixin.equals(origin(method)))own.add(method);
        return own;
    }
    static boolean merged(ClassNode node,String mixin){
        for(var method:node.methods)if(mixin.equals(origin(method)))return true;
        return false;
    }
    static String origin(MethodNode method){
        var mark=find(method.visibleAnnotations,method.invisibleAnnotations,MERGED);
        return mark==null?null:String.valueOf(value(mark,"mixin"));
    }
    /** What one hook achieved in one target class. */
    /**
     * @param elsewhere selectors the refmap gave for one of the mixin's other target classes. A mixin
     *                  over several classes has one name per class for the same method, and the whole
     *                  list reaches every class, so a name absent here says nothing about this target.
     */
    record Report(Match match,List<String> missing,List<MethodNode> present,List<String> missed,
                  List<String> elsewhere){
        /** Selectors this target was expected to carry. */
        int declared(){return match.found().size()-elsewhere.size();}
        boolean nothing(){return present.isEmpty();}
        boolean complete(){return missing.isEmpty()&&missed.isEmpty();}
        /** Every method a selector found was missed, and no selector came up empty. */
        boolean reached(){return missing.isEmpty()&&missed.size()==present.size();}
        /** Declarations that did not land. A selector whose method is gone counts as one. */
        int lost(){
            int lost=missing.size();
            for(var one:match.found()){
                if(one.matching().isEmpty())continue;
                boolean any=false;
                for(var method:one.matching())if(!missed.contains(method.name+method.desc)){any=true;break;}
                if(!any)lost++;
            }
            return lost;
        }
        List<String> names(){
            var all=new ArrayList<String>(missing);
            all.addAll(missed);
            return all;
        }
    }
    /**
     * Judge one hook against a target class the game has loaded. With more than one target class, a
     * selector that names nothing here is taken to be the refmap's name for one of the others, as long
     * as this class carries the hook at all: that is what tells a remapped name from a method that went.
     */
    static Report inspect(ClassNode node,String mixin,Hook hook,int targetClasses){
        var match=match(hook,targets(node,mixin));
        var missing=new ArrayList<String>();
        var elsewhere=new ArrayList<String>();
        var present=new ArrayList<MethodNode>();
        for(var one:match.found()){
            if(!one.matching().isEmpty()){present.addAll(one.matching());continue;}
            // A name with no method of that name at all, in a mixin that spans classes, is another's.
            if(targetClasses>1&&one.named().isEmpty())elsewhere.add(one.selector());
            else missing.add(one.selector());
        }
        // Nothing of this hook is here, so no selector can be read as another target's remapped name:
        // they are names this class was meant to carry. Dropping them would leave nothing missing,
        // and a hook that found not one method would pass for a complete one.
        if(present.isEmpty()){missing.addAll(elsewhere);elsewhere.clear();}
        var missed=present.isEmpty()?List.<String>of():uncalled(node,mixin,hook,present);
        return new Report(match,missing,present,missed,elsewhere);
    }
    /** Which methods of the target a hook names. One hook can be responsible for several. */
    static Match match(Hook hook,List<MethodNode> own){
        var found=new ArrayList<Found>();
        for(var selector:hook.methods){
            var s=selector.startsWith("L")&&selector.indexOf(';')>0&&(selector.indexOf('(')<0||selector.indexOf(';')<selector.indexOf('('))?
                selector.substring(selector.indexOf(';')+1):selector;
            int split=s.indexOf('(');
            var head=split<0?s:s.substring(0,split);
            boolean wildcard=head.endsWith("*")||head.endsWith("+")||head.endsWith("}");
            var name=head.replaceAll("[*+]$|\\{.*}$","");
            var matching=new ArrayList<MethodNode>();
            var named=new ArrayList<MethodNode>();
            for(var method:own){
                if(wildcard?!method.name.startsWith(name):!method.name.equals(name))continue;
                named.add(method);
                if(split<0||method.desc.equals(s.substring(split)))matching.add(method);
                // Mixin gives a plain name at most one method; only a wildcard may take several.
                if(!wildcard&&!matching.isEmpty())break;
            }
            found.add(new Found(selector,matching,named));
        }
        return new Match(found);
    }
    /** Target methods that never reach the hook, so one hit cannot hide the rest. */
    static List<String> uncalled(ClassNode node,String mixin,Hook hook,List<MethodNode> targets){
        var handlers=new HashSet<String>();
        for(var method:node.methods)
            if(mixin.equals(origin(method))&&(method.name.equals(hook.name)||method.name.endsWith("$"+hook.name)))
                handlers.add(method.name+method.desc);
        var all=new HashMap<String,MethodNode>();
        for(var method:node.methods)all.put(method.name+method.desc,method);
        var others=new HashSet<String>();
        for(var method:targets)others.add(method.name+method.desc);
        var missed=new ArrayList<String>();
        for(var method:targets){
            var self=method.name+method.desc;
            others.remove(self);
            if(handlers.isEmpty()||!reaches(node,method,handlers,all,others))missed.add(self);
            others.add(self);
        }
        return missed;
    }
    /** A method the compiler or MixinExtras generated. The game's own methods are never a way in. */
    static boolean helper(MethodNode method){
        return (method.access&Opcodes.ACC_SYNTHETIC)!=0||method.name.startsWith("lambda$")
            ||method.name.contains("$mixinextras$")||origin(method)!=null;
    }
    /**
     * MixinExtras and the compiler both move calls into helpers of the same class, so follow those. An
     * ordinary call between two methods of the game is not a way in: a target that only reaches the hook
     * through another target of the same injection still has nothing at its own entry.
     */
    static boolean reaches(ClassNode node,MethodNode from,Set<String> handlers,Map<String,MethodNode> all,
                                   Set<String> others){
        var seen=new HashSet<String>();
        var queue=new ArrayDeque<MethodNode>();
        queue.add(from);
        while(!queue.isEmpty()){
            var method=queue.poll();
            if(!seen.add(method.name+method.desc)||seen.size()>REACH)continue;
            for(var step:method.instructions){
                if(step instanceof MethodInsnNode call&&call.owner.equals(node.name)){
                    if(handlers.contains(call.name+call.desc))return true;
                    step(all,queue,others,call.name+call.desc);
                }else if(step instanceof InvokeDynamicInsnNode dynamic){
                    for(var value:dynamic.bsmArgs)if(value instanceof Handle handle&&handle.getOwner().equals(node.name)){
                        if(handlers.contains(handle.getName()+handle.getDesc()))return true;
                        step(all,queue,others,handle.getName()+handle.getDesc());
                    }
                }
            }
        }
        return false;
    }
    static void step(Map<String,MethodNode> all,Deque<MethodNode> queue,Set<String> others,String key){
        if(others.contains(key))return;
        var next=all.get(key);
        if(next!=null&&helper(next))queue.add(next);
    }
    static List<?> list(Object value){return value==null?List.of():value instanceof List<?> all?all:List.of(value);}
    static Object value(AnnotationNode annotation,String key){
        if(annotation.values!=null)for(int i=0;i<annotation.values.size();i+=2)
            if(annotation.values.get(i).equals(key))return annotation.values.get(i+1);
        return null;
    }
    static AnnotationNode find(List<AnnotationNode> visible,List<AnnotationNode> invisible,String type){
        for(var annotations:Arrays.asList(visible,invisible))if(annotations!=null)
            for(var annotation:annotations)if(annotation.desc.equals(type))return annotation;
        return null;
    }
}
