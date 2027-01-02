package dev.hyperion.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.fabricmc.loader.api.*;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.extensibility.*;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.*;
import org.spongepowered.asm.service.IClassTracker;
import org.spongepowered.asm.service.MixinService;
import org.slf4j.*;

/**
 * Logs which supported mods were found and whether our mixins took effect.
 * With debug=true in hyperion.properties, every failure also gets a file with its cause and stack trace.
 * It runs while classes are being transformed, so it must never touch a Minecraft class.
 */
public final class Diagnostics {
    private enum State {
        FAILED("应用时出错","error"),TARGET("目标类不存在","class not found"),METHOD("目标方法不存在","method not found"),
        POINT("找不到注入点","injection point not found"),
        PARTIAL("部分目标没有命中","partially injected"),
        IDLE("没有参与目标类的注入","not applied"),
        MISSING("此版本没有目标类","target not in this version"),
        WAITING("目标类尚未加载","waiting"),APPLIED("已注入","injected"),
        SKIPPED("主动停用","skipped"),ABSENT("未安装对应模组","not found");
        final String text,english;
        State(String text,String english){this.text=text;this.english=english;}
        boolean problem(){return ordinal()<=IDLE.ordinal();}
    }
    private static final class Entry {
        final String name,mod;
        final boolean accessor;
        final Set<String> targets=new LinkedHashSet<>(),done=new HashSet<>();
        /** Targets loaded without this mixin taking part, kept apart from the notes. */
        final Set<String> idle=new LinkedHashSet<>();
        /** State and subject already written, so one cause is not reported twice. */
        final Set<String> said=new HashSet<>();
        final List<MixinScan.Hook> hooks=new ArrayList<>();
        State state=State.WAITING;
        String note="";
        Entry(String name,String mod,ClassNode node){
            this.name=name;this.mod=mod;
            accessor=(node.access&Opcodes.ACC_INTERFACE)!=0;
        }
        String shortName(){return name.substring(PACKAGE.length());}
    }
    private static final String PACKAGE="dev.hyperion.client.mixin.";
    private static final String MERGED="Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final int LIMIT=200;
    /** How many methods of the target class one call graph walk may visit. */
    private static final int REACH=400;
    private static final Logger logger=LoggerFactory.getLogger("Hyperion");
    private static void info(String message,Object... args){logger.info("[Hyperion] "+message,args);}
    private static void warn(String message,Object... args){logger.warn("[Hyperion] "+message,args);}
    /** Null unless debugging, and cleared if the reports cannot be written. */
    private static Path folder=folder();
    private static final Map<String,Entry> entries=new TreeMap<>();
    private static final Set<String> watched=new HashSet<>();
    /** Mixin and target class pairs the config plugins saw through to the end. */
    private static final Set<String> pairs=new HashSet<>();
    /** Supported mods and what was found of them. */
    private static final Map<String,String> mods=new LinkedHashMap<>();
    private static final Set<String> links=new LinkedHashSet<>(),limits=new LinkedHashSet<>();
    private static final Set<String> files=new HashSet<>();
    /** Class files of an integration by their simple name, looked up once per mod. */
    private static final Map<String,Map<String,List<String>>> scans=new HashMap<>();
    private static boolean started;
    private Diagnostics(){}

    private static Path folder(){
        var loader=FabricLoader.getInstance();
        var file=loader.getConfigDir().resolve("hyperion.properties");
        if(Files.notExists(file))return null;
        var config=new Properties();
        try(var reader=Files.newBufferedReader(file,StandardCharsets.UTF_8)){config.load(reader);}
        catch(IOException|IllegalArgumentException e){return null;}
        if(!"true".equalsIgnoreCase(config.getProperty("debug","").strip()))return null;
        return loader.getGameDir().resolve("logs/hyperion")
            .resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")));
    }

    /** Called by the mixin plugins, before any mixin is prepared. */
    static synchronized void start(){
        if(started)return;
        started=true;
        // The reports are extra. Losing them must not cost the warnings in latest.log as well.
        if(folder!=null)try{
            Files.createDirectories(folder);
            info("Debug mode is on, reports are in {}",folder);
        }catch(IOException|RuntimeException e){
            warn("Could not create {}, only the log will have the diagnosis",folder,e);
            folder=null;
        }
        try{
            discover();
            for(var container:FabricLoader.getInstance().getModContainer("hyperion").orElseThrow().getRootPaths()){
                var root=container.resolve("dev/hyperion/client/mixin");
                if(Files.notExists(root))continue;
                try(var tree=Files.walk(root)){
                    for(var path:(Iterable<Path>)tree.filter(p->p.toString().endsWith(".class"))::iterator)read(Files.readAllBytes(path));
                }
            }
            Mixins.registerErrorHandlerClass(Errors.class.getName());
            var transformer=(IMixinTransformer)MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
            ((Extensions)transformer.getExtensions()).add(new Applied());
            for(var entry:entries.values()){
                watched.addAll(entry.targets);
                locate(entry);
            }
            summary();
        }catch(IOException|RuntimeException|LinkageError e){warn("Could not check the integrations",e);}
    }
    /** The ranges in fabric.mod.json only affect this report. A mod outside of them is still tried. */
    private static void discover(){
        var absent=new ArrayList<String>();
        var loader=FabricLoader.getInstance();
        var ranges=loader.getModContainer("hyperion").orElseThrow().getMetadata().getCustomValue("hyperion:integrations");
        if(ranges==null)return;
        for(var item:ranges.getAsObject()){
            String id=item.getKey(),range=item.getValue().getAsString();
            var container=loader.getModContainer(id);
            if(container.isEmpty()){mods.put(id,"not found");absent.add(id);continue;}
            var version=container.get().getMetadata().getVersion();
            boolean supported=true;
            try{supported=VersionPredicate.parse(range).test(version);}
            catch(VersionParsingException e){warn("Invalid version range {} for {}",range,id);}
            if(supported){
                mods.put(id,"found "+version.getFriendlyString());
                info("found: {} {}",id,version.getFriendlyString());
            }else{
                mods.put(id,"unsupported version "+version.getFriendlyString()+", needs "+range);
                warn("unsupported version: {} {}, needs {}. Trying anyway",id,version.getFriendlyString(),range);
            }
        }
        if(!absent.isEmpty())info("not found: {}",String.join(", ",absent));
    }

    private static void read(byte[] bytes){
        var node=new ClassNode();
        new ClassReader(bytes).accept(node,ClassReader.SKIP_CODE|ClassReader.SKIP_FRAMES);
        var mixin=MixinScan.find(node.visibleAnnotations,node.invisibleAnnotations,"Lorg/spongepowered/asm/mixin/Mixin;");
        if(mixin==null)return;
        var name=node.name.replace('/','.');
        var entry=new Entry(name,CompatMixinPlugin.owner(name.substring(PACKAGE.length())),node);
        for(Object type:MixinScan.list(MixinScan.value(mixin,"value")))entry.targets.add(((Type)type).getClassName());
        for(Object type:MixinScan.list(MixinScan.value(mixin,"targets")))entry.targets.add(type.toString().replace('/','.'));
        for(var method:node.methods){
            for(var annotations:Arrays.asList(method.visibleAnnotations,method.invisibleAnnotations)){
                if(annotations==null)continue;
                for(var a:annotations){
                    if(!a.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/")&&
                        !a.desc.startsWith("Lcom/llamalad7/mixinextras/injector/"))continue;
                    var methods=new ArrayList<String>();
                    for(Object target:MixinScan.list(MixinScan.value(a,"method")))methods.add(target.toString());
                    var points=new ArrayList<String>();
                    for(Object at:MixinScan.list(MixinScan.value(a,"at")))if(at instanceof AnnotationNode point)points.add(at(point));
                    // Two injections can share a method and an injection point, and differ only by their slice.
                    var slices=new ArrayList<String>();
                    for(Object slice:MixinScan.list(MixinScan.value(a,"slice")))if(slice instanceof AnnotationNode cut){
                        var text=new StringBuilder();
                        if(MixinScan.value(cut,"from") instanceof AnnotationNode from)text.append("从 ").append(at(from));
                        if(MixinScan.value(cut,"to") instanceof AnnotationNode to)
                            text.append(text.length()==0?"":"，").append("到 ").append(at(to));
                        if(text.length()>0)slices.add(text.toString());
                    }
                    entry.hooks.add(new MixinScan.Hook(method.name,a.desc.substring(a.desc.lastIndexOf('/')+1,a.desc.length()-1),
                        methods,points,slices));
                }
            }
        }
        entries.put(name,entry);
    }
    private static String at(AnnotationNode point){
        var target=MixinScan.value(point,"target");
        var ordinal=MixinScan.value(point,"ordinal");
        var shift=MixinScan.value(point,"shift");
        return MixinScan.value(point,"value")+(target==null?"":" "+target)
            +(ordinal==null?"":" ordinal="+ordinal)
            +(shift==null?"":" shift="+constant(shift));
    }
    /** ASM gives an enum constant as its descriptor and name. */
    private static String constant(Object value){
        return value instanceof String[] pair&&pair.length==2?pair[1]:String.valueOf(value);
    }

    /** A pseudo mixin ignores a missing target without any error, so look for the class files first. */
    private static void locate(Entry entry){
        var loader=FabricLoader.getInstance();
        if(!entry.mod.isEmpty()&&!loader.isModLoaded(entry.mod)){entry.state=State.ABSENT;return;}
        var missing=new ArrayList<String>();
        var wrong=new ArrayList<String>();
        for(var target:entry.targets){
            var bytes=bytecode(target);
            if(bytes==null){missing.add(target);continue;}
            // A config with required: false drops this silently, and nothing later corrects the state.
            if(!entry.accessor&&(bytes.access&Opcodes.ACC_INTERFACE)!=0)wrong.add(target);
        }
        if(!wrong.isEmpty()){
            var detail=new StringBuilder();
            for(var target:wrong)detail.append("目标类现在是接口，Mixin 是类：").append(target).append('\n');
            entry.done.addAll(wrong);
            problem(entry,State.FAILED,String.join(", ",wrong),detail.toString(),null);
        }
        if(missing.isEmpty())return;
        var detail=new StringBuilder();
        for(var target:missing){
            detail.append("缺少的类：").append(target).append('\n');
            for(var other:similar(entry.mod,target))detail.append("  同名的类：").append(other).append('\n');
        }
        entry.done.addAll(missing);
        problem(entry,entry.mod.isEmpty()?State.TARGET:State.MISSING,String.join(", ",missing),detail.toString(),null);
    }
    /** The header of a target class, or null when it is not on the class path at all. */
    private static ClassNode bytecode(String type){
        try(var stream=Diagnostics.class.getClassLoader().getResourceAsStream(type.replace('.','/')+".class")){
            if(stream==null)return null;
            var node=new ClassNode();
            new ClassReader(stream.readAllBytes()).accept(node,ClassReader.SKIP_CODE|ClassReader.SKIP_FRAMES|ClassReader.SKIP_DEBUG);
            return node;
        }catch(IOException|RuntimeException e){return null;}
    }
    /** Only for the reports: walking a mod's jar costs too much to do for a plain warning. */
    private static List<String> similar(String mod,String type){
        if(folder==null||mod.isEmpty())return List.of();
        var found=classes(mod).get(type.substring(type.lastIndexOf('.')+1));
        return found==null?List.of():found;
    }
    private static Map<String,List<String>> classes(String mod){
        var cached=scans.get(mod);
        if(cached!=null)return cached;
        var found=new HashMap<String,List<String>>();
        scans.put(mod,found);
        var container=FabricLoader.getInstance().getModContainer(mod);
        if(container.isEmpty())return found;
        for(var root:container.get().getRootPaths())try(var tree=Files.walk(root)){
            for(var path:(Iterable<Path>)tree.filter(p->p.toString().endsWith(".class"))::iterator){
                var file=path.getFileName().toString();
                var list=found.computeIfAbsent(file.substring(0,file.length()-".class".length()),k->new ArrayList<>());
                if(list.size()<5)list.add(root.relativize(path).toString().replace('\\','/').replace('/','.')
                    .replaceFirst("\\.class$",""));
            }
        }catch(IOException|RuntimeException ignored){}
        return found;
    }

    static synchronized void skipped(String mixin,String reason){
        var entry=started?entries.get(mixin):null;
        if(entry==null||entry.state!=State.WAITING)return;
        entry.state=State.SKIPPED;entry.note=reason;
        summary();
    }
    /** Called by the config plugins once a mixin has been applied to a target without throwing. */
    static synchronized void applied(String mixin,String target){pairs.add(mixin+" "+target);}

    /** A failed optional injector is still merged, but nothing calls it. */
    private static void check(ClassNode node){
        var type=node.name.replace('/','.');
        if(!watched.contains(type))return;
        boolean changed=false;
        for(var entry:entries.values()){
            if(!entry.targets.contains(type)||entry.state==State.SKIPPED||entry.state==State.FAILED
                ||entry.state==State.ABSENT||entry.state==State.MISSING||!entry.done.add(type))continue;
            changed=true;
            // Mixin runs this before it hands out the errors an optional mixin saved up, so judging
            // a pair it never finished would contradict the real cause that arrives right after.
            if(!pairs.contains(entry.name+" "+type)){
                if(entry.state==State.WAITING){
                    entry.state=State.IDLE;
                    entry.idle.add(type);
                }
                continue;
            }
            if(entry.accessor&&entry.hooks.isEmpty()&&!node.interfaces.contains(entry.name.replace('.','/'))&&!MixinScan.merged(node,entry.name)){
                problem(entry,State.FAILED,type,"接口没有加到目标类上\n",null);continue;
            }
            for(var hook:entry.hooks){
                var report=MixinScan.inspect(node,entry.name,hook,entry.targets.size());
                if(report.complete())continue;
                if(report.nothing()||report.reached()){explain(entry,hook,node,report.match());continue;}
                partial(entry,hook,node,report);
            }
            if(entry.state==State.WAITING&&entry.done.containsAll(entry.targets)){
                entry.state=State.APPLIED;
                if(!entry.mod.isEmpty())info("injected: {}",entry.shortName());
            }
        }
        if(changed)summary();
    }
    private static StringBuilder wanted(MixinScan.Hook hook,ClassNode node){
        var detail=new StringBuilder("目标类：").append(node.name.replace('/','.')).append("\n注入：@").append(hook.kind()).append(' ')
            .append(hook.name()).append("\n要找的方法：").append(String.join(", ",hook.methods())).append("\n要找的位置：")
            .append(String.join(", ",hook.points())).append('\n');
        if(!hook.slices().isEmpty())detail.append("限定的范围：").append(String.join("；",hook.slices())).append('\n');
        return detail;
    }
    private static void partial(Entry entry,MixinScan.Hook hook,ClassNode node,MixinScan.Report report){
        var detail=wanted(hook,node).append("命中 ").append(report.declared()-report.lost()).append(" / ")
            .append(report.declared()).append(" 个声明，没有命中的是：\n");
        for(var name:report.missing())detail.append("  ").append(name).append("（目标方法不存在）\n");
        for(var name:report.missed())detail.append("  ").append(name).append('\n');
        problem(entry,State.PARTIAL,hook.name()+"（"+String.join(", ",report.names())+"）",detail.toString(),null);
    }
    private static void explain(Entry entry,MixinScan.Hook hook,ClassNode node,MixinScan.Match match){
        var own=MixinScan.targets(node,entry.name);
        var matching=match.matching();
        var named=match.named();
        var detail=wanted(hook,node);
        boolean fields=false;
        // The deciding condition is often a field in the slice, not in the injection point itself.
        for(var point:hook.points())if(point.startsWith("FIELD"))fields=true;
        for(var slice:hook.slices())if(slice.contains("FIELD"))fields=true;
        if(matching.isEmpty()){
            detail.append(named.isEmpty()?"目标类现有的方法：\n":"方法名还在，参数或返回值变了：\n");
            int count=0;
            for(var method:named.isEmpty()?own:named){
                if(++count>LIMIT){detail.append("  ……\n");break;}
                detail.append("  ").append(method.name).append(method.desc).append('\n');
            }
        }else for(var method:matching){
            detail.append(method.name).append(method.desc).append(" 中现有的调用：\n");
            int count=0;
            for(var step:method.instructions)if(step instanceof MethodInsnNode call){
                if(++count>LIMIT){detail.append("  ……\n");break;}
                detail.append("  L").append(call.owner).append(';').append(call.name).append(call.desc).append('\n');
            }
            if(!fields)continue;
            detail.append(method.name).append(method.desc).append(" 中现有的字段访问：\n");
            count=0;
            for(var step:method.instructions)if(step instanceof FieldInsnNode access){
                if(++count>LIMIT){detail.append("  ……\n");break;}
                detail.append("  L").append(access.owner).append(';').append(access.name).append(':').append(access.desc).append('\n');
            }
        }
        // One mixin can hold several targets, so the target goes in the key: the same handler failing
        // the same way in the second class is a report of its own, not a repeat of the first.
        problem(entry,matching.isEmpty()?State.METHOD:State.POINT,hook.name(),
            node.name.replace('/','.')+" "+hook.name(),detail.toString(),null);
    }

    private static synchronized void error(IMixinInfo info,String target,Throwable error){
        if(info==null)return;
        var entry=entries.get(info.getClassName());
        if(entry==null)return;
        problem(entry,State.FAILED,target==null?"准备阶段":target,"",error);
        summary();
    }
    private static void problem(Entry entry,State state,String subject,String detail,Throwable error){
        problem(entry,state,subject,subject,detail,error);
    }
    /** The key is what is said only once; the subject is what the log and the report name. */
    private static void problem(Entry entry,State state,String subject,String key,String detail,Throwable error){
        if(state.ordinal()<entry.state.ordinal())entry.state=state;
        // The same cause can arrive from a pre-check and from the error handler.
        if(!entry.said.add(state+"："+key))return;
        // Nothing was thrown for a skipped injection, so record who made the game load the class.
        if(error==null)error=new IllegalStateException(state.text+"："+subject);
        var file=write(entry.shortName(),state.text+"："+subject,"Mixin："+entry.name+"\n"+mod(entry.mod)+detail,error);
        entry.note+=(entry.note.isEmpty()?"":"；")+subject+(file==null?"":"（"+file+"）");
        warn("{}: {}, {}: {}{}",state.problem()?"injection failed":"integration unavailable",entry.shortName(),state.english,subject,
            folder==null?". Set debug=true in config/hyperion.properties for details":"");
    }

    /** Integrations that use reflection instead of mixins. */
    static synchronized void link(String mod,Throwable error){
        if(!started||folder==null)return;
        var place="Unknown";
        for(var frame:error.getStackTrace()){
            var name=frame.getClassName();
            if(!name.startsWith("dev.hyperion.client.")||name.startsWith(HyperionClient.class.getName()))continue;
            place=name.substring("dev.hyperion.client.".length()).replaceAll("\\$.*","");
            break;
        }
        var line=(mod.isEmpty()?"":mod+" · ")+place+"："+error;
        if(links.size()>=LIMIT||!links.add(line))return;
        write(place,"反射联动失败",line+"\n",error);
        summary();
    }
    /** An integration that loaded but cannot offer everything, such as a missing factory. */
    static synchronized void degraded(String mod,String why){
        if(!started)return;
        var line=mod+"："+why;
        if(limits.size()>=LIMIT||!limits.add(line))return;
        warn("integration limited: {}, {}",mod,why);
        summary();
    }

    private static String mod(String id){
        if(id.isEmpty())return "";
        var container=FabricLoader.getInstance().getModContainer(id);
        return "对应模组："+id+" "+(container.isEmpty()?"未安装":container.get().getMetadata().getVersion().getFriendlyString())+"\n";
    }
    private static String write(String name,String title,String detail,Throwable error){
        if(folder==null)return null;
        var base=name.replaceAll("[^A-Za-z0-9_.-]","_");
        var file=base+".txt";
        for(int i=2;!files.add(file);i++)file=base+"-"+i+".txt";
        var text=new StringWriter();
        error.printStackTrace(new PrintWriter(text,true));
        try{Files.writeString(folder.resolve(file),title+"\n\n"+detail+"\n堆栈：\n"+text);return file;}
        catch(IOException e){warn("Could not write {}",file,e);return null;}
    }
    /**
     * A target that another mod loaded before the mixins were prepared never reaches export, so the entry
     * would sit on "waiting" for good. Once the game is up, ask the class tracker which of them are in.
     */
    static void settle(){
        IClassTracker tracker;
        try{
            tracker=MixinService.getService().getClassTracker();
        }catch(RuntimeException|LinkageError e){warn("Could not settle the diagnosis",e);return;}
        if(tracker!=null)settle(tracker);
    }
    /** Takes the tracker so a test can hold its answer while another thread reports an injection. */
    static void settle(IClassTracker tracker){
        try{
            Unlocked.review(Diagnostics.class,Diagnostics::waiting,
                pair->tracker.isClassLoaded(pair[1]),Diagnostics::idle);
        }catch(RuntimeException|LinkageError e){warn("Could not settle the diagnosis",e);}
    }
    /** Marks the targets that were loaded without this mixin, once each pair is judged again. */
    private static void idle(List<String[]> loaded){
        boolean changed=false;
        for(var pair:loaded){
            var entry=entries.get(pair[0]);
            // The answer is as old as the question: the target may have taken part meanwhile.
            if(entry==null||entry.state!=State.WAITING||entry.done.contains(pair[1])
                ||pairs.contains(entry.name+" "+pair[1]))continue;
            entry.state=State.IDLE;
            entry.idle.add(pair[1]);
            // Say it once per mixin and target, with the reason and a report of its own.
            problem(entry,State.IDLE,pair[1],"目标类："+pair[1]
                +"\n判定依据：游戏启动完成时该类已加载，却没有这个 Mixin 的注入记录\n",null);
            changed=true;
        }
        if(changed)summary();
    }
    /** Mixin and target pairs still waiting, as a snapshot taken under the lock. */
    private static List<String[]> waiting(){
        var out=new ArrayList<String[]>();
        if(!started)return out;
        for(var entry:entries.values()){
            if(entry.state!=State.WAITING)continue;
            for(var target:entry.targets)
                if(!entry.done.contains(target)&&!pairs.contains(entry.name+" "+target))
                    out.add(new String[]{entry.name,target});
        }
        return out;
    }
    private static void summary(){
        if(folder==null)return;
        var out=new StringBuilder("Hyperion 联动诊断\n\n");
        for(var id:List.of("hyperion","minecraft","fabricloader","fabric-api"))FabricLoader.getInstance().getModContainer(id)
            .ifPresent(c->out.append(id).append(' ').append(c.getMetadata().getVersion().getFriendlyString()).append('\n'));
        out.append("java ").append(System.getProperty("java.version")).append("\n\n联动的模组\n");
        mods.forEach((id,status)->out.append("  ").append(id).append("：").append(status).append('\n'));
        for(var state:State.values()){
            var lines=new ArrayList<String>();
            for(var entry:entries.values())if(entry.state==state){
                var detail=state==State.IDLE?String.join("、",entry.idle):entry.note;
                lines.add("  "+entry.shortName()+(detail.isEmpty()?"":"："+detail));
            }
            if(lines.isEmpty())continue;
            out.append(state.problem()?"\n[失败] ":"\n").append(state.text).append(' ').append(lines.size()).append('\n')
                .append(String.join("\n",lines)).append('\n');
        }
        if(!limits.isEmpty())out.append("\n[失败] 功能受限 ").append(limits.size()).append("\n  ").append(String.join("\n  ",limits)).append('\n');
        if(!links.isEmpty())out.append("\n[失败] 反射联动 ").append(links.size()).append("\n  ").append(String.join("\n  ",links)).append('\n');
        try{Files.writeString(folder.resolve("summary.txt"),out);}
        catch(IOException e){warn("Could not write the summary",e);}
    }


    /** Created by Mixin from its name. It only watches and keeps the decision of the config. */
    public static final class Errors implements IMixinErrorHandler {
        @Override public ErrorAction onPrepareError(IMixinConfig config,Throwable error,IMixinInfo mixin,ErrorAction action){
            error(mixin,null,error);return action;
        }
        @Override public ErrorAction onApplyError(String target,Throwable error,IMixinInfo mixin,ErrorAction action){
            error(mixin,target,error);return action;
        }
    }
    private static final class Applied implements IExtension {
        @Override public boolean checkActive(MixinEnvironment environment){return true;}
        @Override public void preApply(ITargetClassContext context){}
        @Override public void postApply(ITargetClassContext context){}
        /** Runs last, once MixinExtras has added its calls as well. */
        @Override public void export(MixinEnvironment environment,String name,boolean force,ClassNode node){
            synchronized(Diagnostics.class){
                try{check(node);}
                catch(RuntimeException|LinkageError e){warn("Could not check {}",name,e);}
            }
        }
    }
}
