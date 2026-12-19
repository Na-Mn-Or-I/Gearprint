package com.gearprint;

import java.util.*;
final class MilestoneGoals {
    static final String AMMO=" (ammo)", RUNE=" (combat rune)", CHARGE=" (charge)";
    static final String[] SECTIONS={"Equipment history","Combat statistics","Boss statistics","Loot & biggest drops","Supplies consumed","Profit analysis","Personal milestones","Collection log","Personal notes","Manage item history"};
    static Map<String,Long> targets(GearprintConfig c,GearRecord r){
        Map<String,Long> t=new LinkedHashMap<>();
        put(t,"Hours equipped",c.goalHours());put(t,"Damage dealt",c.goalDamage());put(t,"Damage taken",c.goalTaken());put(t,"Boss kills",c.goalBosses());
        put(t,"Loot value (GP)",c.goalLoot());put(t,"Supply cost (GP)",c.goalCost());
        parse(t,c.customSupplyGoals());parse(t,r.personalGoals);
        t.entrySet().removeIf(e->e.getValue()==0||Set.of("ammunition used","runes used","weapon charges used").contains(e.getKey().toLowerCase(Locale.ROOT))||(!r.weapon&&e.getKey().equalsIgnoreCase("Damage dealt")));
        return t;
    }
    static void put(Map<String,Long> t,String name,String input){
        Long n=DropSnapshot.parseMinimum(input);
        if(n==null||name.isBlank()||name.length()>100)return;
        String key=t.keySet().stream().filter(k->k.equalsIgnoreCase(name)).findFirst().orElse(name);
        t.put(key,n);
    }
    static void parse(Map<String,Long> t,String s){
        if(s==null)return;
        for(String part:s.split("[;\\n]")){
            int i=part.lastIndexOf('=');
            if(i>0)put(t,part.substring(0,i).trim(),part.substring(i+1).trim());
        }
    }
    static long value(GearRecord r,String key){
        switch(key.toLowerCase(Locale.ROOT)){
            case "hours equipped":return r.ticks/6000;
            case "damage dealt":return r.damage;
            case "damage taken":return r.taken;
            case "boss kills":return r.bossTotal();
            case "loot value (gp)":return r.loot;
            case "supply cost (gp)":return r.supplyCost()/12;
        }
        long count=0;
        for(Map.Entry<String,SupplyStat> e:r.supplies.entrySet()){
            String k=e.getKey();
            String plain=k.replaceFirst(" \\((?:doses|portions|ammo|combat rune|charge)\\)$","");
            if(k.equalsIgnoreCase(key)||plain.equalsIgnoreCase(key))count+=e.getValue().quantity;
        }
        return count;
    }
    static long quantity(GearRecord r,String suffix){
        return r.supplies.entrySet().stream().filter(e->e.getKey().endsWith(suffix)).mapToLong(e->e.getValue().quantity).sum();
    }
    static String id(String name,long target){return name.toLowerCase(Locale.ROOT)+"="+target;}
    static Set<String> hidden(GearprintConfig c){
        boolean[] show={c.showHistory(),c.showCombat(),c.showBosses(),c.showLoot(),c.showSupplies(),c.showProfit(),c.showGoals(),c.showCollections(),c.showNotes(),c.showManage()};
        Set<String> hidden=new HashSet<>();
        for(int i=0;i<show.length;i++)if(!show[i])hidden.add(SECTIONS[i]);
        return hidden;
    }
}