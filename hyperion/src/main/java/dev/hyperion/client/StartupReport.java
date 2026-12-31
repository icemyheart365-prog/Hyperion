package dev.hyperion.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Ranks this launch among the earlier ones on this computer. Nothing is sent or fetched. */
final class StartupReport {
    private static final SystemToast.SystemToastId ID=new SystemToast.SystemToastId();
    private static final String HISTORY="startup_times";
    private static final int LIMIT=100;
    private static boolean done;

    /** Runs once, as soon as the menu can be used. */
    static void tick(Minecraft mc,Appearance settings){
        if(done||!mc.isGameLoadFinished()||mc.gui.overlay()!=null)return;
        done=true;
        if(!settings.enabled("startup_report"))return;
        long time=ManagementFactory.getRuntimeMXBean().getUptime();
        var history=parse(settings.extra(HISTORY,""));
        String rank=history.isEmpty()?UiLang.tr("startup.first"):
            UiLang.format("startup.rank",beaten(history,time))+"\n"+UiLang.format("startup.sample",history.size());
        SystemToast.addOrUpdate(mc.gui.toastManager(),ID,
            Component.literal(UiLang.format("startup.time",String.format(Locale.ROOT,"%.1f",time/1000d))),Component.literal(rank));
        try{settings.saveExtras(Map.of(HISTORY,append(history,time)));}
        catch(IOException|RuntimeException e){HyperionClient.report(e);}
    }
    static List<Long> parse(String text){
        var times=new ArrayList<Long>();
        for(String part:text.split(",")){
            try{
                long time=Long.parseLong(part.strip());
                if(time>0)times.add(time);
            }catch(NumberFormatException ignored){
                // A damaged entry does not discard the others.
            }
        }
        return times;
    }
    /** Percentage of earlier launches that took longer. */
    static int beaten(List<Long> history,long time){
        return (int)(history.stream().filter(t->t>time).count()*100/history.size());
    }
    static String append(List<Long> history,long time){
        var times=new ArrayList<>(history);
        times.add(time);
        return String.join(",",times.subList(Math.max(0,times.size()-LIMIT),times.size()).stream().map(String::valueOf).toList());
    }
    private StartupReport(){}
}
