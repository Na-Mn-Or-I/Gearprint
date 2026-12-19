package com.gearprint;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class GearRecord {
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.UK);
    final int id;
    final String name;
    long ticks, first, last, damage, taken, highest, deaths, loot, biggest, dropDate, drops;
    String biggestName = "—";
    boolean weapon, favourite;
    String notes = "";
    long trackedLoot;
    String personalGoals="";
    final Map<String,Long> achieved=new TreeMap<>();
    void addSupply(String name,long quantity,long totalCostTwelfths,boolean priced){
        supplies.computeIfAbsent(name,x->new SupplyStat()).add(quantity,totalCostTwelfths,priced);
    }
    final Map<String, SupplyStat> supplies = new TreeMap<>();
    void addSupply(String name,long costTwelfths,boolean priced){
        supplies.computeIfAbsent(name, x->new SupplyStat()).add(costTwelfths,priced);
    }
    long supplyCost(){return supplies.values().stream().mapToLong(v->v.costTwelfths).sum();}
    long unpriced(){return supplies.values().stream().mapToLong(v->v.unpriced).sum();}
    static String gp(long twelfths){return String.format(Locale.UK,"%,.2f gp",twelfths/12.0);}
    List<Map.Entry<String,Long>> topBosses(){
        List<Map.Entry<String,Long>> list=new ArrayList<>(bosses.entrySet());
        list.sort(Map.Entry.<String,Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        return list;
    }
    void resetStats(){
        ticks=damage=taken=highest=deaths=loot=biggest=dropDate=drops=trackedLoot=0;
        biggestName="—";bosses.clear();collections.clear();supplies.clear();achieved.clear();
    }
    final Map<String,Long> bosses = new TreeMap<>();
    final Set<String> collections = new TreeSet<>();
    GearRecord(int id, String name, long ticks, long first, long last) {
        this.id=id; this.name=name; this.ticks=ticks; this.first=first; this.last=last;
    }
    void markWorn(long now) { if(first==0) first=now; last=now; }
    void observe(long now) { markWorn(now); ticks++; }
    long bossTotal() { return bosses.values().stream().mapToLong(Long::longValue).sum(); }
    static String number(long n) { return String.format(Locale.UK, "%,d", n); }
    String duration() {
        long s=ticks*3/5;
        return String.format("%dh %02dm %02ds",s/3600,s/60%60,s%60);
    }
    String date(long ms) {
        return ms==0 ? "Unknown" : DATE.format(Instant.ofEpochMilli(ms).atZone(ZoneId.of("Europe/London")));
    }
    GearRecord copy() { Properties p=new Properties(); write(p); return read(id,p); }
    void write(Properties p) {
        String k=id+".";
        p.setProperty(k+"name",name);
        long[] values={ticks,first,last,damage,taken,highest,deaths,loot,biggest,dropDate,drops};
        String[] keys={"ticks","first","last","damage","taken","highest","deaths","loot","biggest","dropDate","drops"};
        for(int i=0;i<keys.length;i++) p.setProperty(k+keys[i],Long.toString(values[i]));
        p.setProperty(k+"biggestName",biggestName); p.setProperty(k+"weapon",Boolean.toString(weapon));
        bosses.forEach((n,v)->p.setProperty(k+"boss."+n,Long.toString(v)));
        p.setProperty(k+"favourite",Boolean.toString(favourite));
        p.setProperty(k+"notes",notes);
        p.setProperty(k+"trackedLoot",Long.toString(trackedLoot));
        p.setProperty(k+"personalGoals",personalGoals);
        achieved.forEach((n,v)->p.setProperty(k+"achieved."+n,Long.toString(v)));
        supplies.forEach((n,v)->p.setProperty(k+"supply."+n,v.quantity+","+v.costTwelfths+","+v.unpriced));
        int i=0; for(String n:collections) p.setProperty(k+"col."+(i++),n);
    }
    static long get(Properties p,String k){return Long.parseLong(p.getProperty(k,"0"));}
    static GearRecord read(int id,Properties p){
        String k=id+".";
        GearRecord r=new GearRecord(id,p.getProperty(k+"name"),get(p,k+"ticks"),get(p,k+"first"),get(p,k+"last"));
        r.damage=get(p,k+"damage");r.taken=get(p,k+"taken");r.highest=get(p,k+"highest");r.deaths=get(p,k+"deaths");
        r.loot=get(p,k+"loot");r.biggest=get(p,k+"biggest");r.dropDate=get(p,k+"dropDate");r.drops=get(p,k+"drops");
        r.biggestName=p.getProperty(k+"biggestName","—");r.weapon=Boolean.parseBoolean(p.getProperty(k+"weapon","false"));
        r.favourite=Boolean.parseBoolean(p.getProperty(k+"favourite","false"));
        r.notes=p.getProperty(k+"notes","");
        r.trackedLoot=get(p,k+"trackedLoot");
        r.personalGoals=p.getProperty(k+"personalGoals","");
        for(String key:p.stringPropertyNames())if(key.startsWith(k+"achieved."))
            r.achieved.put(key.substring((k+"achieved.").length()),get(p,key));
        for(String key:p.stringPropertyNames()){
            if(key.startsWith(k+"supply.")){
                String[] parts=p.getProperty(key).split(",");
                SupplyStat stat=new SupplyStat();
                stat.quantity=Long.parseLong(parts[0]);stat.costTwelfths=Long.parseLong(parts[1]);stat.unpriced=Long.parseLong(parts[2]);
                r.supplies.put(key.substring((k+"supply.").length()),stat);
            }
            if(key.startsWith(k+"boss."))r.bosses.put(key.substring((k+"boss.").length()),get(p,key));
            if(key.startsWith(k+"col."))r.collections.add(p.getProperty(key));
        }
        return r;
    }
    String summary() {
        return name+"\nTime equipped: "+duration()+"\nFirst equipped: "+date(first)+"\nLast equipped: "+date(last)
                +"\nFirst observed drop: "+date(dropDate)+"\nBoss completions: "+number(bossTotal())
                +"\nDeaths: "+number(deaths)+"\nDamage taken while worn: "+number(taken)
                +(weapon?"\nTotal damage dealt: "+number(damage)+"\nHighest hit: "+number(highest):"")
                +"\nObserved loot: "+number(loot)+" gp\nBiggest drop: "+biggestName+" ("+number(biggest)+" gp)"
                +"\nCollection log unlocks: "+collections.size()
                +"\nTop bosses: "+topBosses().stream().limit(5).map(x->x.getKey()+": "+x.getValue()).collect(java.util.stream.Collectors.joining(", "))
                +"\nSupplies (recorded since v1): "+supplies.entrySet().stream().map(x->x.getKey()+": "+number(x.getValue().quantity)).collect(java.util.stream.Collectors.joining(", "))
                +"\nKnown supply value: "+gp(supplyCost())+"; unpriced uses: "+number(unpriced())
                +"\nEstimated tracked margin: "+gp(trackedLoot*12-supplyCost())+" (partial costs)"
                +(notes.isEmpty()?"":"\nNotes: "+notes);
    }
}

final class SupplyStat {
    long quantity,costTwelfths,unpriced;
    void add(long cost,boolean priced){add(1,cost,priced);}
    void add(long count,long cost,boolean priced){quantity+=count;if(priced)costTwelfths+=cost;else unpriced+=count;}
}

// Immutable account-local snapshot, independent of later equipment/price changes.
final class DropSnapshot {
    static final long DEFAULT_MIN=1_000_000L;
    final int itemId,quantity;
    final String item,source;
    final long value,time;
    final Map<Integer,String> gear;
    DropSnapshot(int itemId,int quantity,String item,String source,long value,long time,Map<Integer,String> gear){
        this.itemId=itemId;this.quantity=quantity;this.item=item;this.source=source;
        this.value=value;this.time=time;this.gear=Collections.unmodifiableMap(new LinkedHashMap<>(gear));
    }
    static long minimum(String raw){Long n=parseMinimum(raw);return n==null?DEFAULT_MIN:n;}
    static Long parseMinimum(String raw){
        if(raw==null)return null;
        try{
            String s=raw.trim().toLowerCase(Locale.ROOT).replace(",","");
            long factor=1;
            if(s.endsWith("k")||s.endsWith("m")||s.endsWith("b")){
                char suffix=s.charAt(s.length()-1);s=s.substring(0,s.length()-1);
                factor=suffix=='k'?1000L:suffix=='m'?1000000L:1000000000L;
            }
            long n=new java.math.BigDecimal(s).multiply(java.math.BigDecimal.valueOf(factor)).longValueExact();
            return n<0?null:n;
        }catch(RuntimeException ex){return null;}
    }
    void write(Properties p,int idx){
        String k="snapshot."+idx+".";
        p.setProperty(k+"id",Integer.toString(itemId));p.setProperty(k+"qty",Integer.toString(quantity));
        p.setProperty(k+"item",item);p.setProperty(k+"source",source);
        p.setProperty(k+"value",Long.toString(value));p.setProperty(k+"time",Long.toString(time));
        gear.forEach((slot,name)->p.setProperty(k+"slot."+slot,name));
    }
    static DropSnapshot read(Properties p,int idx){
        String k="snapshot."+idx+".";
        Map<Integer,String> gear=new LinkedHashMap<>();
        for(String key:p.stringPropertyNames())if(key.startsWith(k+"slot."))gear.put(Integer.parseInt(key.substring((k+"slot.").length())),p.getProperty(key));
        return new DropSnapshot(Integer.parseInt(p.getProperty(k+"id")),Integer.parseInt(p.getProperty(k+"qty")),
                p.getProperty(k+"item"),p.getProperty(k+"source","Unknown"),GearRecord.get(p,k+"value"),GearRecord.get(p,k+"time"),gear);
    }
    String title(){return item+(quantity>1?" x"+quantity:"");}
    String summary(){
        String[] names={"Head","Cape","Neck","Weapon","Body","Shield","Legs","Hands","Feet","Ring","Ammo"};
        int[] slots={0,1,2,3,4,5,7,9,10,12,13};
        StringBuilder b=new StringBuilder(title()).append("\nValue at drop: ").append(GearRecord.number(value)).append(" gp")
                .append("\nDate: ").append(GearRecord.DATE.format(Instant.ofEpochMilli(time).atZone(ZoneId.of("Europe/London"))))
                .append("\nSource: ").append(source).append("\n\nEQUIPMENT AT DROP");
        for(int i=0;i<slots.length;i++)b.append("\n").append(names[i]).append(": ").append(gear.getOrDefault(slots[i],"Empty"));
        return b.append("\n\nObserved loot and equipment at the event; not proof of pickup.").toString();
    }
}