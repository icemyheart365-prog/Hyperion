package dev.hyperion.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import static dev.hyperion.client.HudLayout.*;

/** Elements whose mods keep their own place and size. The editor changes a copy, which goes back to the mod when saved. */
final class OwnPlaces {
    static final List<String> KEYS=List.of(XaeroMap.KEY,JadePlace.KEY,DetailArmor.DURABILITY,DetailArmor.ARMOR);
    private OwnPlaces(){}

    static Map<String,Object> read(){
        var map=new LinkedHashMap<String,Object>();
        var place=XaeroMap.placement();
        if(place!=null)map.put(XaeroMap.KEY,place);
        var jade=JadePlace.placement();
        if(jade!=null)map.put(JadePlace.KEY,jade);
        map.putAll(DetailArmor.placements());
        return map;
    }
    static Object standard(String key){
        return key.equals(XaeroMap.KEY)?XaeroMap.standard():key.equals(JadePlace.KEY)?JadePlace.standard():DetailArmor.standard(key);
    }
    /** A percentage, or the size of the map in Xaero's own units. */
    static int size(Object place){
        return place instanceof XaeroMap.Place map?XaeroMap.size(map):
            place instanceof JadePlace.Place jade?JadePlace.percent(jade):DetailArmor.percent(place);
    }
    static int least(String key){
        if(key.equals(JadePlace.KEY))return JadePlace.MIN;
        return !key.equals(XaeroMap.KEY)?50:XaeroMap.locked()?Integer.MAX_VALUE:XaeroMap.MIN;
    }
    static int limit(String key){
        if(key.equals(JadePlace.KEY))return JadePlace.MAX;
        if(!key.equals(XaeroMap.KEY))return DetailArmor.LIMIT;
        var win=Minecraft.getInstance().getWindow();
        return XaeroMap.locked()?0:XaeroMap.limit(win.getGuiScaledWidth(),win.getGuiScaledHeight());
    }
    static Box box(String key,Object place,float k,int width,int height){
        return place instanceof XaeroMap.Place map?XaeroMap.box(map,k,width,height):
            place instanceof JadePlace.Place jade?JadePlace.box(jade,k,width,height):DetailArmor.box(key,place,k,width,height);
    }
    static Object move(String key,Object place,float left,float top,float k,int width,int height,int size){
        return place instanceof XaeroMap.Place map?XaeroMap.move(map,left,top,k,width,height,size):
            place instanceof JadePlace.Place jade?JadePlace.move(jade,left,top,k,width,height,size):
            DetailArmor.move(key,place,left,top,k,width,height,size);
    }
    /** Writes only what has changed. */
    static boolean save(Map<String,Object> places,Map<String,Object> before){
        var changed=new LinkedHashMap<>(places);
        changed.entrySet().removeIf(entry->entry.getValue().equals(before.get(entry.getKey())));
        boolean saved=!(changed.remove(XaeroMap.KEY) instanceof XaeroMap.Place map)||
            XaeroMap.save(map,(XaeroMap.Place)before.get(XaeroMap.KEY));
        if(changed.remove(JadePlace.KEY) instanceof JadePlace.Place jade)saved&=JadePlace.save(jade);
        return (changed.isEmpty()||DetailArmor.save(changed))&&saved;
    }
}
