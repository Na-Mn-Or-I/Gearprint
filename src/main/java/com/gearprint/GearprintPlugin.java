package com.gearprint;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import net.runelite.client.util.Filepath;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.*;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.inject.Inject;
import com.google.inject.Provides;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.client.Notifier;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemVariationMapping;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ChatMessageType;
import net.runelite.api.widgets.Widget;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.game.ItemStack;
import net.runelite.client.game.ItemStats;
import net.runelite.client.plugins.loottracker.LootReceived;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

@PluginDescriptor(name="Gearprint", internalName="gearprint", legacyDataDirectory="gearprint", description="Your personal equipment history", tags={"gear","history","equipment"})
public class GearprintPlugin extends Plugin {
    private static final Logger LOG = Logger.getLogger(GearprintPlugin.class.getName());
    private Filepath directory;
    @Inject private Client client;
    @Inject private Notifier notifier;
    @Inject private ClientThread clientThread;
    @Inject private GearprintConfig config;
    @Inject private ConfigManager configManager;
    @Provides GearprintConfig provideConfig(ConfigManager manager){return manager.getConfig(GearprintConfig.class);}
    @Inject private ItemManager items;
    @Inject private ClientToolbar toolbar;
    private GearprintPanel panel;
    private NavigationButton nav;
    private final Map<Integer,GearRecord> records = new HashMap<>();
    private final List<DropSnapshot> bigDrops=new ArrayList<>();
    private long account = -1L;
    private int elapsed;
    private boolean dirty;
    private boolean storageFailed;
    private Set<Integer> equipped = new HashSet<>();
    private static final int[] SLOTS={0,1,2,3,4,5,7,9,10,12,13};
    private final Map<Integer,Integer> currentSlots=new LinkedHashMap<>();
    private final Map<Integer,BufferedImage> icons=new HashMap<>();
    private final Map<String,Long> lastKc=new HashMap<>();
    private static final Pattern KC=Pattern.compile("^Your (.+?) (?:kill|completion) count is: ([0-9,]+)\\.?$",Pattern.CASE_INSENSITIVE);
    private static final String CLOG="New item added to your collection log: ";
    private boolean deathRecorded=false;
    private final Map<Integer,Set<String>> completedBaseline=new HashMap<>();
    private void resetCombatSupplies(){completedBaseline.clear();}
    private void checkGoals(Set<Integer> worn){
        List<String> notifications=new ArrayList<>();
        for(int id:worn){
            GearRecord r=records.get(id);if(r==null)continue;
            Set<String> prev=completedBaseline.get(id);
            Set<String> current=new HashSet<>();
            for(Map.Entry<String,Long> g:MilestoneGoals.targets(config,r).entrySet()){
                String key=MilestoneGoals.id(g.getKey(),g.getValue());
                if(MilestoneGoals.value(r,g.getKey())<g.getValue())continue;
                current.add(key);
                if(prev!=null&&!prev.contains(key)&&!r.achieved.containsKey(key)){
                    r.achieved.put(key,System.currentTimeMillis());dirty=true;
                    if(config.notifyGoals())notifications.add(r.name+": "+g.getKey());
                }
            }
            completedBaseline.put(id,current);
        }
        if(!notifications.isEmpty())notifier.notify("Gearprint milestone: "+notifications.get(0)+(notifications.size()>1?" (+"+(notifications.size()-1)+" more)":""));
    }
    private final Deque<PendingSupply> pendingSupplies=new ArrayDeque<>();
    private static final class PendingSupply {
        final SupplyUsage usage; final int id, tick;
        PendingSupply(SupplyUsage u,int i,int t){usage=u;id=i;tick=t;}
    }
    @Subscribe public synchronized void onMenuOptionClicked(MenuOptionClicked event){
        if(!ready())return;
        MenuEntry entry=event.getMenuEntry();
        int group=entry.getParam1()>>>16;
        String option=entry.getOption();
        if(group!=InterfaceID.INVENTORY)return;
        if(!"Eat".equalsIgnoreCase(option)&&!"Drink".equalsIgnoreCase(option))return;
        int id=entry.getItemId();
        if(id<=0&&entry.getWidget()!=null)id=entry.getWidget().getItemId();
        if(id<=0)return;
        SupplyUsage usage=SupplyUsage.from(items.getItemComposition(id).getName(),"Drink".equalsIgnoreCase(option));
        if(usage==null)return;
        pendingSupplies.removeIf(x->elapsed-x.tick>4);
        if(pendingSupplies.size()>=24)pendingSupplies.removeFirst();
        pendingSupplies.addLast(new PendingSupply(usage,id,elapsed));
    }
    private void observeSupply(String msg){
        pendingSupplies.removeIf(x->elapsed-x.tick>4);
        Iterator<PendingSupply> it=pendingSupplies.iterator();
        while(it.hasNext()){
            PendingSupply pending=it.next();
            SupplyUsage u=pending.usage;
            if(!u.confirms(msg))continue;
            it.remove();
            // Prefer full potion or food price, divided by its number of doses/bites.
            int priceId=pending.id, portions=u.portions;
            if(u.fullPortions>1){
                for(int variant:ItemVariationMapping.getVariations(ItemVariationMapping.map(pending.id))){
                    String name=items.getItemComposition(variant).getName();
                    SupplyUsage other=SupplyUsage.from(name,u.drink);
                    if(other!=null&&other.base.equalsIgnoreCase(u.base)&&other.portions==u.fullPortions){
                        priceId=variant;portions=other.portions;break;
                    }
                }
            }
            long price=items.getItemPriceWithSource(priceId,true);
            if(price<=0&&priceId!=pending.id){price=items.getItemPriceWithSource(pending.id,true);portions=u.portions;}
            long cost=u.cost(price,portions);
            for(GearRecord r:wornNow())r.addSupply(u.key,Math.max(0,cost),cost>=0);
            dirty=true;
            return;
        }
    }
    private synchronized void editRecord(long expectedAccount,int id,String action,String value){
        if(!ready()||account!=expectedAccount||storageFailed)return;
        GearRecord r=records.get(id);
        if(r==null)return;
        GearRecord before=r.copy();
        switch(action){
            case "delete":
                ItemContainer c=client.getItemContainer(InventoryID.WORN);
                if(c==null)return;
                for(int slot:SLOTS){Item i=c.getItem(slot);if(i!=null&&i.getId()==id&&i.getQuantity()>0){publish("Unequip item before deleting");return;}}
                records.remove(id);break;
            case "reset":r.resetStats();completedBaseline.remove(id);break;
            case "goals":r.personalGoals=value;completedBaseline.remove(id);break;
            case "favourite":r.favourite=Boolean.parseBoolean(value);break;
            case "notes":r.notes=value;break;
            default:return;
        }
        dirty=true;save();
        if(storageFailed)records.put(id,before);
        publish(storageFailed?"Storage error - history not saved":"Live equipment history");
    }
    private boolean ready(){return account!=-1L && client.getGameState()==GameState.LOGGED_IN && client.getAccountHash()==account;}
    private synchronized void deleteDrop(DropSnapshot drop) {
        if (!ready() || storageFailed || drop == null) return;

        int index = bigDrops.indexOf(drop);
        if (index < 0) return;

        bigDrops.remove(index);
        dirty = true;
        save();

        if (storageFailed) {
            bigDrops.add(index, drop);
        }

        publish(storageFailed
                ? "Storage error - history not saved"
                : "Live equipment history");
    }
    private GearRecord record(int id){
        GearRecord r=records.get(id);
        if(r==null){
            r=new GearRecord(id,items.getItemComposition(id).getName(),0,0,0);
            records.put(id,r);dirty=true;
        }
        if(!icons.containsKey(id)) icons.put(id,items.getImage(id));
        return r;
    }
    private List<GearRecord> wornNow(){
        List<GearRecord> out=new ArrayList<>();
        ItemContainer c=client.getItemContainer(InventoryID.WORN);
        if(c==null)return out;
        Set<Integer> seen=new HashSet<>();
        for(int slot:SLOTS){
            Item i=c.getItem(slot);
            if(i==null||i.getId()<=0||i.getQuantity()<=0||!seen.add(i.getId()))continue;
            GearRecord r=record(i.getId());r.markWorn(System.currentTimeMillis());dirty=true;if(slot==3)r.weapon=true;out.add(r);
        }
        return out;
    }
    @Subscribe public synchronized void onHitsplatApplied(HitsplatApplied e){
        if(!ready()||e.getHitsplat().getAmount()<=0)return;
        int amount=e.getHitsplat().getAmount();
        if(e.getActor()==client.getLocalPlayer()){
            for(GearRecord r:wornNow())r.taken+=amount;
            dirty=true;
        }else if(e.getHitsplat().isMine()){
            ItemContainer c=client.getItemContainer(InventoryID.WORN);
            Item w=c==null?null:c.getItem(3);
            if(w!=null&&w.getId()>0){
                GearRecord r=record(w.getId());r.markWorn(System.currentTimeMillis());r.weapon=true;r.damage+=amount;r.highest=Math.max(r.highest,amount);dirty=true;
            }
        }
    }
    @Subscribe public synchronized void onActorDeath(ActorDeath e){
        if(!ready()||e.getActor()!=client.getLocalPlayer()||deathRecorded)return;
        deathRecorded=true;
        for(GearRecord r:wornNow())r.deaths++;
        dirty=true;
    }
    @Subscribe public synchronized void onChatMessage(ChatMessage e){
        if(!ready())return;
        if(e.getType()!=ChatMessageType.GAMEMESSAGE&&e.getType()!=ChatMessageType.SPAM)return;
        String msg=e.getMessage().replaceAll("<[^>]*>","").trim();
        observeSupply(msg);
        if(e.getType()!=ChatMessageType.GAMEMESSAGE)return;
        Matcher m=KC.matcher(msg);
        if(m.matches()){
            String boss=m.group(1);
            long count=Long.parseLong(m.group(2).replace(",",""));
            Long previous=lastKc.put(boss,count);
            if(previous==null||count>previous){
                for(GearRecord r:wornNow())r.bosses.merge(boss,1L,Long::sum);
                dirty=true;
            }
        }else if(msg.startsWith(CLOG)){
            String drop=msg.substring(CLOG.length()).trim();
            if(!drop.isEmpty()){
                for(GearRecord r:wornNow())r.collections.add(drop);
                dirty=true;
            }
        }
    }
    private static final Set<String> FORMATTED_GOALS=Set.of("goalHours","goalDamage","goalTaken","goalBosses","goalLoot","goalCost");
    private void formatNumericSetting(String key,String raw){
        Long parsed=DropSnapshot.parseMinimum(raw);
        if(parsed==null)return;
        String formatted=GearRecord.number(parsed);
        if(!formatted.equals(raw))SwingUtilities.invokeLater(()->{
            if(Objects.equals(raw,configManager.getConfiguration("gearprint",key)))
                configManager.setConfiguration("gearprint",key,formatted);
        });
    }
    @Subscribe public void onConfigChanged(ConfigChanged e){
        if(!"gearprint".equals(e.getGroup()))return;
        String key=e.getKey();
        if("minimumDropValue".equals(key)||FORMATTED_GOALS.contains(key))
            formatNumericSetting(key,e.getNewValue());
        if(!"minimumDropValue".equals(key)&&!"expandedSections".equals(key))
            clientThread.invokeLater(()->{completedBaseline.clear();if(ready())publish("Live equipment history");});
    }
    @Subscribe public synchronized void onLootReceived(LootReceived e){
        if(!ready())return;
        long total=0,best=0;String bestName="—";
        long minimum=DropSnapshot.minimum(config.minimumDropValue());
        Map<Integer,String> setup=new LinkedHashMap<>();
        ItemContainer equipment=client.getItemContainer(InventoryID.WORN);
        if(equipment!=null)for(int slot:SLOTS){
            Item i=equipment.getItem(slot);
            if(i!=null&&i.getId()>0&&i.getQuantity()>0)
                setup.put(slot,items.getItemComposition(i.getId()).getName());
        }
        long now=System.currentTimeMillis();
        int previousDropCount=bigDrops.size();
        for(ItemStack stack:e.getItems()){
            if(stack.getId()<=0||stack.getQuantity()<=0)continue;
            long price=Math.max(0L,(long)items.getItemPrice(stack.getId()))*stack.getQuantity();
            total+=price;
            if(price>0&&price>=minimum&&equipment!=null){
                String source=e.getName()==null?"Unknown":e.getName();
                bigDrops.add(new DropSnapshot(stack.getId(),stack.getQuantity(),items.getItemComposition(stack.getId()).getName(),source,price,now,setup));
                if(!icons.containsKey(stack.getId()))icons.put(stack.getId(),items.getImage(stack.getId()));
            }
            if(price>best){best=price;bestName=items.getItemComposition(stack.getId()).getName();}
            ItemStats stats=items.getItemStats(stack.getId());
            if(stats!=null&&stats.isEquipable()){
                GearRecord r=record(stack.getId());
                if(r.dropDate==0)r.dropDate=now;
                r.drops++;
                dirty=true;
            }
        }
        for(GearRecord r:wornNow()){
            r.loot+=total; r.trackedLoot+=total;
            if(best>r.biggest){r.biggest=best;r.biggestName=bestName;}
        }
        dirty=true;
        if(bigDrops.size()!=previousDropCount)save();
    }
    @Subscribe public synchronized void onMenuOpened(MenuOpened e){
        if(!ready())return;
        for(MenuEntry entry:e.getMenuEntries()){
            int group=entry.getParam1()>>>16;
            boolean worn=group==InterfaceID.WORNITEMS||group==84;
            if(group!=InterfaceID.INVENTORY&&group!=InterfaceID.BANKMAIN&&group!=InterfaceID.BANKSIDE&&!worn&&group!=InterfaceID.EQUIPMENT_SIDE)continue;
            if(entry.getOption().toLowerCase(Locale.ROOT).contains("equipment stats")){
                client.getMenu().createMenuEntry(1).setOption("View Full Setup").setTarget("Gearprint").setType(MenuAction.RUNELITE).onClick(x->openSetup());
                return;
            }
            int id=entry.getItemId();
            if(id<=0){Widget widget=entry.getWidget();if(widget!=null)id=widget.getItemId();}
            if(id<=0)continue;
            final int itemId=items.canonicalize(id);
            ItemStats stats=items.getItemStats(itemId);
            if(!worn&&!records.containsKey(itemId)&&(stats==null||!stats.isEquipable()))continue;
            client.getMenu().createMenuEntry(1).setOption("View Gearprint").setTarget(entry.getTarget()).setType(MenuAction.RUNELITE).onClick(x->openRecord(itemId));
            return;
        }
    }
    private synchronized void openRecord(int id){
        if(!ready())return;
        record(id);
        publish("Live equipment history");
        SwingUtilities.invokeLater(()->{panel.selectItem(id);toolbar.openPanel(nav);});
    }
    @Subscribe public synchronized void onWidgetLoaded(WidgetLoaded e){if(ready()&&e.getGroupId()==84)openSetup();}
    private void openSetup(){SwingUtilities.invokeLater(()->{panel.showSetup();toolbar.openPanel(nav);});}


    @Override protected void startUp() throws IOException { directory = getPluginDirectory();
        panel = new GearprintPanel(
                (expected,drop)->clientThread.invokeLater(()->{if(account==expected)deleteDrop(drop);}),
                (expected,id,action,value)->clientThread.invokeLater(()->editRecord(expected,id,action,value)),
                configManager.getConfiguration("gearprint","expandedSections"),
                sections->configManager.setConfiguration("gearprint","expandedSections",sections));
        panel.setConfig(config);
        BufferedImage icon = new BufferedImage(24,24,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = icon.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(220,174,91));
        g.setStroke(new BasicStroke(2.2f));
        g.drawRoundRect(3,3,18,18,5,5);
        g.drawLine(8,8,16,8); g.drawLine(8,12,16,12); g.drawLine(8,16,13,16);
        g.dispose();
        nav = NavigationButton.builder().tooltip("Gearprint").icon(icon).priority(10).panel(panel).build();
        toolbar.addNavigation(nav);
        for(String key:FORMATTED_GOALS)
            formatNumericSetting(key,configManager.getConfiguration("gearprint",key));
    }

    @Override protected synchronized void shutDown() {
        save();
        if (nav != null) toolbar.removeNavigation(nav);
        records.clear(); bigDrops.clear(); equipped.clear(); currentSlots.clear(); icons.clear(); lastKc.clear(); pendingSupplies.clear(); resetCombatSupplies(); account = -1L;
        dirty = false; storageFailed = false; elapsed = 0;
    }

    @Subscribe public synchronized void onGameStateChanged(GameStateChanged event) {
        if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING ||
                event.getGameState() == GameState.CONNECTION_LOST) {
            save();
            equipped.clear(); currentSlots.clear(); pendingSupplies.clear();resetCombatSupplies();
            GearprintPanel target=panel;
            if(target!=null) SwingUtilities.invokeLater(()->target.update(-1L,Collections.emptyList(),Collections.emptyMap(),Collections.emptyMap(),"Paused - log in to track gear","",Collections.emptyList()));
        }
    }

    @Subscribe public synchronized void onGameTick(GameTick event) {
        if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null) return;
        long current = client.getAccountHash();
        if (current == -1L) return;
        if (account != current) {
            save();
            records.clear(); bigDrops.clear(); equipped.clear(); currentSlots.clear(); icons.clear(); lastKc.clear(); pendingSupplies.clear();resetCombatSupplies(); deathRecorded=false; elapsed = 0; dirty = false;
            storageFailed = false; account = current; load();
        }
        ItemContainer container = client.getItemContainer(InventoryID.WORN);
        if (container == null) {
            equipped.clear();
            currentSlots.clear();resetCombatSupplies();
            publish(storageFailed ? "Storage error - history not saved" : "Live equipment history");
            return;
        }
        Set<Integer> nowEquipped = new HashSet<>();
        long now = System.currentTimeMillis();
        currentSlots.clear();
        for(int slot:SLOTS) {
            Item item=container.getItem(slot);
            if(item==null||item.getId()<=0||item.getQuantity()<=0)continue;
            int id=item.getId(); currentSlots.put(slot,id);
            if(!nowEquipped.add(id))continue;
            GearRecord r=record(id);
            if(slot==3)r.weapon=true;
            r.observe(now);dirty=true;
        }
        if(client.getLocalPlayer().getHealthRatio()>0)deathRecorded=false;
        boolean changed = !nowEquipped.equals(equipped);
        equipped = nowEquipped;
        checkGoals(nowEquipped);
        elapsed++;
        pendingSupplies.removeIf(x->elapsed-x.tick>4);
        if (elapsed % 50 == 0) save();
        if (changed || elapsed % 5 == 1) publish(storageFailed ? "Storage error — history not saved" : "Live equipment history");
    }
    private Filepath file() { return directory.join(Long.toUnsignedString(account) + ".properties"); }
    private void load() {
        if (!file().exists()) return;
        Properties p = new Properties();
        try (InputStream in = file().openInputStream()) {
            p.load(in);
            int count=Integer.parseInt(p.getProperty("snapshotCount","0"));
            for(int i=0;i<count;i++)bigDrops.add(DropSnapshot.read(p,i));
            for(String key:p.stringPropertyNames()) if(key.startsWith("kc.")) lastKc.put(key.substring(3),Long.parseLong(p.getProperty(key)));
            for (String key : p.stringPropertyNames()) {
                if (key.matches("[0-9]+\\.name")) {
                    int id = Integer.parseInt(key.substring(0, key.length()-5));
                    records.put(id, GearRecord.read(id, p));
                }
            }
        } catch (IOException | RuntimeException ex) {
            storageFailed = true; records.clear();bigDrops.clear();
            LOG.log(Level.WARNING, "Gearprint could not load history; original file protected", ex);
        }
    }
    private void save() {
        if (account == -1L || !dirty || storageFailed) return;
        Properties p = new Properties();
        for (GearRecord r : records.values()) r.write(p);
        p.setProperty("snapshotCount",Integer.toString(bigDrops.size()));
        for(int i=0;i<bigDrops.size();i++)bigDrops.get(i).write(p,i);
        lastKc.forEach((k,v)->p.setProperty("kc."+k,Long.toString(v)));
        try {
            directory.createDirectories();
            Filepath tmp = directory.createTempFile("gearprint-", ".tmp");
            try {
                try (OutputStream out = tmp.openOutputStream()) { p.store(out, "Gearprint history"); }
                try { tmp.moveTo(file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException ex) { tmp.moveTo(file(), StandardCopyOption.REPLACE_EXISTING); }
                dirty = false;
            } finally { tmp.deleteIfExists(); }
        } catch (IOException ex) {
            storageFailed = true;
            LOG.log(Level.WARNING, "Gearprint could not save history", ex);
        }
    }
    private void publish(String status) {
        List<GearRecord> snapshot = new ArrayList<>();
        for (GearRecord r : records.values()) {
            snapshot.add(r.copy());
            if(!icons.containsKey(r.id))icons.put(r.id,items.getImage(r.id));
        }
        Map<Integer,Integer> worn = new LinkedHashMap<>(currentSlots);
        for(DropSnapshot drop:bigDrops)if(!icons.containsKey(drop.itemId))icons.put(drop.itemId,items.getImage(drop.itemId));
        Map<Integer,BufferedImage> art=new HashMap<>(icons);
        List<DropSnapshot> drops=new ArrayList<>(bigDrops);
        GearprintPanel target = panel;
        String name=client.getLocalPlayer()==null?"":client.getLocalPlayer().getName();
        long snapshotAccount=account;
        if (target != null) SwingUtilities.invokeLater(() -> target.update(snapshotAccount,snapshot, worn, art, status, name, drops));
    }
}