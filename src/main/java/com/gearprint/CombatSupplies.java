package com.gearprint;
import java.util.*;
/** Conservative net losses; transfers between inventory, equipment and pouch cancel out. */
final class CombatSupplies {
    static Map<Integer,Integer> losses(Map<Integer,Integer> before,Map<Integer,Integer> after){
        Map<Integer,Integer> result=new HashMap<>();
        before.forEach((id,qty)->{int loss=qty-after.getOrDefault(id,0);if(loss>0)result.put(id,loss);});
        return result;
    }
    static boolean ammo(String name){
        String n=name.toLowerCase(Locale.ROOT);
        return !n.contains("unfinished")&&(n.matches(".*(?:arrow|bolt|javelin|dart|knife|thrownaxe|chinchompa)(?:s)?(?:\\s*\\([^)]*\\))?$")||n.equals("bolt rack"));
    }
    static boolean rune(String name){return name.toLowerCase(Locale.ROOT).endsWith(" rune");}
    static void add(Map<Integer,Integer> map,int id,int count){if(id>0&&count>0)map.merge(id,count,Integer::sum);}
}