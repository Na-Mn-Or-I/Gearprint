package com.gearprint;

import net.runelite.client.ui.PluginPanel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

final class GearprintPanel extends PluginPanel {
    private final JLabel status=new JLabel("Log in to start tracking", SwingConstants.CENTER);
    private final JLabel heading=new JLabel("Gearprint", SwingConstants.CENTER);
    private String character="";
    private int previewId=-1;
    private boolean rebuilding;
    private final JTextField search=new JTextField();
    private final JComboBox<String> mode=new JComboBox<>(new String[]{"Full setup","Item history","Most used","Top loot","Most damage dealt","Biggest drops","Recently worn","Most boss completions"});
    private final DefaultListModel<Row> model=new DefaultListModel<>();
    private final JList<Row> list=new JList<>(model);
    private final JPanel details=new DetailsPanel();
    private static final class DetailsPanel extends JPanel implements Scrollable {
        public Dimension getPreferredScrollableViewportSize(){return new Dimension(185,300);}
        public int getScrollableUnitIncrement(Rectangle visible,int orientation,int direction){return 14;}
        public int getScrollableBlockIncrement(Rectangle visible,int orientation,int direction){return Math.max(14,visible.height-14);}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return false;}
    }
    private JScrollPane info;
    private JPanel draft;
    private GearprintConfig config=new GearprintConfig(){};
    void setConfig(GearprintConfig c){config=c;lastRender="";showRecord();}
    private long account=-1L;
    private final Set<String> expanded=new HashSet<>(Arrays.asList("Equipment history","Boss statistics"));
    private boolean allBosses;
    private String lastRender="";
    private int lastItem=-1;
    private final RecordEdit edit;
    private final java.util.function.Consumer<String> saveSections;
    private final Color card=new Color(48,48,48);
    interface RecordEdit{void accept(long account,int id,String action,String value);}
    private final JButton copy=new JButton("Copy item stats");
    private final Color gold=new Color(220,174,91);
    private final Map<Integer,GearRecord> records=new HashMap<>();
    private Map<Integer,Integer> slots=new LinkedHashMap<>();
    private Map<Integer,BufferedImage> icons=new HashMap<>();
    private List<DropSnapshot> drops=Collections.emptyList();
    private static final int[] SLOTS={0,1,2,3,4,5,7,9,10,12,13};
    private static final String[] LABELS={"Head","Cape","Neck","Weapon","Body","Shield","Legs","Hands","Feet","Ring","Ammo"};
    private static final class Row {
        final int id;final String label;final String slot;final DropSnapshot drop;
        Row(int id,String label,String slot){this(id,label,slot,null);}
        Row(int id,String label,String slot,DropSnapshot drop){this.id=id;this.label=label;this.slot=slot;this.drop=drop;}
    }
    GearprintPanel(java.util.function.BiConsumer<Long,DropSnapshot> deleteDrop,RecordEdit edit,String savedSections,java.util.function.Consumer<String> saveSections){
        this.edit=edit;this.saveSections=saveSections;
        if(savedSections!=null){expanded.clear();if(!savedSections.isEmpty())expanded.addAll(Arrays.asList(savedSections.split("\\|")));if(expanded.remove("Milestones"))expanded.add("Personal milestones");}
        setLayout(new BorderLayout(0,8));
        JPanel top=new JPanel();top.setLayout(new BoxLayout(top,BoxLayout.Y_AXIS));
        heading.setForeground(gold);heading.setFont(heading.getFont().deriveFont(Font.BOLD,22f));
        for(JLabel label:new JLabel[]{heading,status}){
            label.setAlignmentX(Component.CENTER_ALIGNMENT);
            label.setMaximumSize(new Dimension(Integer.MAX_VALUE,label.getPreferredSize().height));
        }
        top.add(heading);top.add(Box.createVerticalStrut(5));top.add(status);top.add(Box.createVerticalStrut(8));
        mode.setAlignmentX(Component.CENTER_ALIGNMENT);search.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel searchLabel=new JLabel("Search gear", SwingConstants.CENTER);searchLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        top.add(mode);top.add(Box.createVerticalStrut(5));top.add(searchLabel);top.add(search);
        top.addComponentListener(new java.awt.event.ComponentAdapter(){
            private int width;
            @Override public void componentResized(java.awt.event.ComponentEvent e){
                if(width!=top.getWidth()){width=top.getWidth();refreshHeading();}
            }
        });
        add(top,BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                if (!SwingUtilities.isRightMouseButton(e)) return;
                int index=list.locationToIndex(e.getPoint());
                if(index<0||!list.getCellBounds(index,index).contains(e.getPoint()))return;
                Row row=model.get(index); list.setSelectedIndex(index);
                long expected=account;
                JPopupMenu menu=new JPopupMenu();
                if(row.drop!=null){
                    JMenuItem remove=new JMenuItem("Delete drop");
                    remove.addActionListener(a->{if(confirm("Delete this drop?"))deleteDrop.accept(expected,row.drop);});
                    menu.add(remove);
                }else{
                    GearRecord r=records.get(row.id);
                    if(r==null)return;
                    JMenuItem favourite=new JMenuItem(r.favourite?"Remove favourite":"Favourite item");
                    favourite.addActionListener(a->edit.accept(expected,r.id,"favourite",Boolean.toString(!r.favourite)));
                    menu.add(favourite);
                    JMenuItem notes=new JMenuItem("Edit personal notes");
                    notes.addActionListener(a->editNotes(expected,r));menu.add(notes);
                    JMenuItem reset=new JMenuItem("Reset item statistics");
                    reset.addActionListener(a->{if(confirm("Reset statistics for "+r.name+"? Notes and equipment dates will be retained."))edit.accept(expected,r.id,"reset","");});
                    menu.add(reset);
                    JMenuItem remove=new JMenuItem("Delete item history");
                    remove.setEnabled(!slots.containsValue(r.id));
                    if(!remove.isEnabled())remove.setToolTipText("Unequip this item first");
                    remove.addActionListener(a->{if(confirm("Permanently delete "+r.name+" history? Drop snapshots are kept."))edit.accept(expected,r.id,"delete","");});
                    menu.add(remove);
                }
                menu.show(list,e.getX(),e.getY());
            }
        });
        list.setCellRenderer((l,r,i,selected,focus)->{
            String text=r.slot.isEmpty()?r.label:r.slot+": "+r.label;
            GearRecord item=r.drop==null?records.get(r.id):null;
            if(item!=null){
                if(item.favourite)text="★ "+text;
                if(mode.getSelectedIndex()==4)text+=" - "+GearRecord.number(item.damage);
                if(mode.getSelectedIndex()==7)text+=" - "+GearRecord.number(item.bossTotal());
            }
            JLabel label=new JLabel(text);
            label.setBorder(BorderFactory.createEmptyBorder(3,3,3,3));label.setOpaque(true);
            label.setBackground(selected?new Color(65,65,65):l.getBackground());
            label.setForeground(r.id<0?Color.GRAY:slots.containsValue(r.id)?gold:l.getForeground());
            label.setToolTipText(text);
            int iconId=r.drop==null?r.id:r.drop.itemId;
            if(icons.containsKey(iconId))label.setIcon(new ImageIcon(icons.get(iconId)));
            return label;
        });
        details.setLayout(new BoxLayout(details,BoxLayout.Y_AXIS));
        details.setBackground(new Color(32,32,32));
        details.setBorder(BorderFactory.createEmptyBorder(3,2,3,2));
        JPanel body=new JPanel(new BorderLayout(0,5));
        JScrollPane items=new JScrollPane(list);items.setPreferredSize(new Dimension(185,145));
        info=new JScrollPane(details);
        info.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        info.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        info.getVerticalScrollBar().setUnitIncrement(14);
        info.setPreferredSize(new Dimension(185,300));
        info.getViewport().addComponentListener(new java.awt.event.ComponentAdapter(){
            private int width;
            @Override public void componentResized(java.awt.event.ComponentEvent e){
                int next=info.getViewport().getWidth();
                if(width!=next){width=next;lastRender="";showRecord();}
            }
        });
        body.add(items,BorderLayout.NORTH);body.add(info,BorderLayout.CENTER);
        add(body,BorderLayout.CENTER);add(copy,BorderLayout.SOUTH);
        copy.addActionListener(e->{Row row=list.getSelectedValue();GearRecord r=previewId>0?records.get(previewId):row==null?null:records.get(row.id);
            String summary=row!=null&&row.drop!=null?row.drop.summary():r==null?null:r.summary();
            if(summary!=null)Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(summary),null);});
        mode.addActionListener(e->{previewId=-1;rebuild();});
        list.addListSelectionListener(e->{if(!e.getValueIsAdjusting()&&!rebuilding){previewId=-1;showRecord();}});
        search.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){previewId=-1;rebuild();}
            public void removeUpdate(DocumentEvent e){previewId=-1;rebuild();}
            public void changedUpdate(DocumentEvent e){previewId=-1;rebuild();}
        });
    }
    private void refreshHeading(){
        String title=character.isEmpty()?"Gearprint":"Gearprint - "+character;
        Font base=heading.getFont().deriveFont(Font.BOLD,22f);
        int available=heading.getParent()==null?220:heading.getParent().getWidth();
        if(available<=0)available=220;
        for(float size=22f;size>=9f;size-=1f){
            Font f=base.deriveFont(size);
            heading.setFont(f);
            if(heading.getFontMetrics(f).stringWidth(title)<=available-4)break;
        }
        heading.setText(title);
        heading.setToolTipText(title);
        heading.setMaximumSize(new Dimension(Integer.MAX_VALUE,heading.getFontMetrics(heading.getFont()).getHeight()+2));
    }
    void update(long nextAccount,List<GearRecord> next,Map<Integer,Integer> equipped,Map<Integer,BufferedImage> art,String message,String name,List<DropSnapshot> nextDrops){
        String nextName=name==null?"":name;
        if(account!=nextAccount||!character.equals(nextName)){account=nextAccount;character=nextName;previewId=-1;lastRender="";allBosses=false;list.clearSelection();refreshHeading();}
        drops=nextDrops;records.clear();for(GearRecord r:next)records.put(r.id,r);slots=equipped;icons=art;status.setText(message);rebuild();
    }
    void showSetup(){previewId=-1;mode.setSelectedIndex(0);search.setText("");rebuild();}
    void selectItem(int id){
        previewId=-1;mode.setSelectedIndex(1);search.setText("");rebuild();
        for(int i=0;i<model.size();i++)if(model.get(i).id==id){list.setSelectedIndex(i);list.ensureIndexIsVisible(i);return;}
        list.clearSelection();previewId=id;showRecord();
    }
    private void rebuild(){
        Row selected=list.getSelectedValue();int current=selected==null?-1:selected.id;
        String q=search.getText().trim().toLowerCase(Locale.ROOT);
        List<Row> rows=new ArrayList<>();
        if(mode.getSelectedIndex()==0){
            for(int i=0;i<SLOTS.length;i++){
                int id=slots.getOrDefault(SLOTS[i],-1);
                GearRecord r=records.get(id);
                String n=r==null?"Empty":r.name;
                if(q.isEmpty()||(LABELS[i]+" "+n).toLowerCase(Locale.ROOT).contains(q))rows.add(new Row(id,n,LABELS[i]));
            }
        }else if(mode.getSelectedIndex()==5){
            for(int i=0;i<drops.size();i++){
                DropSnapshot d=drops.get(i);
                if((d.item+" "+d.source).toLowerCase(Locale.ROOT).contains(q))
                    rows.add(new Row(i+1,d.title()+" - "+GearRecord.number(d.value)+" gp","",d));
            }
            rows.sort(Comparator.comparingLong((Row r)->r.drop.value).reversed().thenComparing(Comparator.comparingLong((Row r)->r.drop.time).reversed()));
        }else{
            List<GearRecord> sorted=new ArrayList<>(records.values());
            sorted.removeIf(r->r.first<=0&&r.ticks<=0&&!slots.containsValue(r.id));
            Comparator<GearRecord> cmp=Comparator.comparing(r->r.name,String.CASE_INSENSITIVE_ORDER);
            if(mode.getSelectedIndex()==2)cmp=Comparator.comparingLong((GearRecord r)->r.ticks).reversed().thenComparing(cmp);
            if(mode.getSelectedIndex()==3)cmp=Comparator.comparingLong((GearRecord r)->r.loot).reversed().thenComparing(cmp);
            if(mode.getSelectedIndex()==4){
                sorted.removeIf(r->!r.weapon||r.damage<=0);
                cmp=Comparator.comparingLong((GearRecord r)->r.damage).reversed().thenComparing(cmp);
            }
            if(mode.getSelectedIndex()==6)cmp=Comparator.comparingLong((GearRecord r)->r.last).reversed().thenComparing(cmp);
            if(mode.getSelectedIndex()==7){sorted.removeIf(r->r.bossTotal()<=0);cmp=Comparator.comparingLong(GearRecord::bossTotal).reversed().thenComparing(cmp);}
            sorted.sort(Comparator.comparing((GearRecord r)->!r.favourite).thenComparing(cmp));
            for(GearRecord r:sorted)if(r.name.toLowerCase(Locale.ROOT).contains(q))rows.add(new Row(r.id,r.name,""));
        }
        boolean same=rows.size()==model.size();
        if(same)for(int i=0;i<rows.size();i++){Row a=rows.get(i),b=model.get(i);if(a.id!=b.id||!a.label.equals(b.label)||!a.slot.equals(b.slot)||a.drop!=b.drop){same=false;break;}}
        if(!same){
            rebuilding=true;
            model.clear();int index=-1;
            for(Row r:rows){if(selected!=null&&(selected.drop!=null?r.drop==selected.drop:r.drop==null&&current>0&&r.id==current))index=model.size();model.addElement(r);}
            if(index>=0)list.setSelectedIndex(index);
            else for(int i=0;i<model.size();i++){if(model.get(i).id>0){list.setSelectedIndex(i);break;}}
        }
        rebuilding=false;
        list.repaint();showRecord();
    }
    private boolean confirm(String text){return JOptionPane.showConfirmDialog(this,text,"Gearprint",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;}
    private void editNotes(long expected,GearRecord r){
        JTextArea input=new JTextArea(r.notes,5,22);input.setLineWrap(true);input.setWrapStyleWord(true);
        if(JOptionPane.showConfirmDialog(this,new JScrollPane(input),"Notes - "+r.name,JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION)
            edit.accept(expected,r.id,"notes",input.getText().substring(0,Math.min(4000,input.getText().length())));
    }
    private int cardWidth(){
        int w=info.getViewport().getExtentSize().width;
        return Math.max(40,(w>0?w:185)-16);
    }
    private JTextArea wrapped(String text){return wrapAt(text,cardWidth());}
    private JTextArea wrapAt(String text,int width){
        JTextArea a=new JTextArea(text);a.setEditable(false);a.setLineWrap(true);a.setWrapStyleWord(true);
        a.setFont(UIManager.getFont("Label.font"));a.setForeground(new Color(220,220,220));a.setOpaque(false);
        a.setBorder(BorderFactory.createEmptyBorder(2,2,2,2));
        width=Math.max(1,width);
        a.setSize(new Dimension(width,Short.MAX_VALUE));
        int height=a.getPreferredSize().height;
        a.setPreferredSize(new Dimension(width,height));
        a.setMinimumSize(new Dimension(1,height));
        a.setMaximumSize(new Dimension(width,height));
        return a;
    }
    private JPanel vertical(Color color){
        JPanel p=new JPanel();p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setBackground(color);
        p.setBorder(BorderFactory.createEmptyBorder(6,6,6,6));p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }
    private void append(JPanel p,Component c){
        if(c instanceof JComponent)((JComponent)c).setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(c);
    }
    private void addCard(JPanel p){
        if(MilestoneGoals.hidden(config).contains(p.getName()))return;
        int height=p.getPreferredSize().height;
        p.setPreferredSize(new Dimension(cardWidth()+12,height));
        p.setMinimumSize(new Dimension(1,height));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE,height));
        draft.add(p);draft.add(Box.createVerticalStrut(5));
    }
    private JPanel section(String title){
        JPanel p=vertical(card);p.setName(title);
        JButton header=new JButton(title+(expanded.contains(title)?"  ▴":"  ▾"));
        header.setHorizontalAlignment(SwingConstants.LEFT);header.setForeground(gold);header.setFont(header.getFont().deriveFont(Font.BOLD));
        header.setBorder(BorderFactory.createEmptyBorder(2,0,4,0));header.setContentAreaFilled(false);
        while(header.getPreferredSize().width>cardWidth()&&header.getFont().getSize2D()>9f)
            header.setFont(header.getFont().deriveFont(header.getFont().getSize2D()-0.5f));
        header.setMaximumSize(new Dimension(cardWidth(),header.getPreferredSize().height));
        header.addActionListener(e->{if(!expanded.remove(title))expanded.add(title);saveSections.accept(String.join("|",expanded));lastRender="";showRecord();});
        append(p,header);
        return p;
    }
    private void line(JPanel p,String name,String value){
        JPanel row=new JPanel(new BorderLayout(5,0));row.setOpaque(false);
        JLabel val=new JLabel(value,SwingConstants.RIGHT);
        val.setForeground(new Color(230,230,230));val.setFont(val.getFont().deriveFont(Font.BOLD));
        int width=cardWidth();
        int vw=val.getPreferredSize().width;
        if(vw>width*0.62||width-vw-5<45){
            append(p,wrapAt(name+": "+value,width));return;
        }
        JTextArea label=wrapAt(name,width-vw-5);
        row.add(label,BorderLayout.CENTER);row.add(val,BorderLayout.EAST);
        row.setMaximumSize(new Dimension(width,row.getPreferredSize().height));
        row.setMinimumSize(new Dimension(1,row.getPreferredSize().height));
        append(p,row);
    }
    private void lines(JPanel p,String... pairs){for(int i=0;i<pairs.length;i+=2)line(p,pairs[i],pairs[i+1]);}
    private JButton action(String title,Runnable run){
        JButton b=new JButton(title);b.addActionListener(e->run.run());
        b.setMargin(new Insets(3,4,3,4));
        while(b.getPreferredSize().width>cardWidth()&&b.getFont().getSize2D()>9f)
            b.setFont(b.getFont().deriveFont(b.getFont().getSize2D()-0.5f));
        b.setMaximumSize(new Dimension(cardWidth(),b.getPreferredSize().height));return b;
    }
    private String n(long value){return GearRecord.number(value);}
    private String displayGp(long twelfths){return n(Math.round(twelfths / 12.0))+" gp";}
    private void showRecord(){
        Row row=list.getSelectedValue();
        GearRecord r=previewId>0?records.get(previewId):row==null?null:records.get(row.id);
        boolean dropMode=mode.getSelectedIndex()==5;
        String copyText=dropMode?"Copy drop details":"Copy item stats";
        if(!copyText.equals(copy.getText()))copy.setText(copyText);
        copy.setEnabled(dropMode?row!=null&&row.drop!=null:r!=null);
        String fingerprint;
        if(dropMode)fingerprint="drop:"+(row==null||row.drop==null?"none":row.drop.summary());
        else if(r==null)fingerprint="empty";
        else {Properties props=new Properties();r.write(props);fingerprint=props.toString()+expanded+allBosses+slots.containsValue(r.id)+MilestoneGoals.targets(config,r)+MilestoneGoals.hidden(config);}
        if(fingerprint.equals(lastRender))return;
        lastRender=fingerprint;
        int selectedId=dropMode||r==null?-1:r.id;
        boolean newSelection=selectedId!=lastItem;
        lastItem=selectedId;
        draft=new JPanel();
        draft.setLayout(new BoxLayout(draft,BoxLayout.Y_AXIS));
        if(dropMode){append(draft,wrapped(row==null||row.drop==null?"No qualifying drops yet. Set Minimum drop value in Gearprint settings.":row.drop.summary()));}
        else if(r==null){append(draft,wrapped("Select a tracked item."));}
        else{
            long expected=account;
            JPanel identity=vertical(card);
            JPanel name=new JPanel(new BorderLayout(4,0));name.setOpaque(false);
            BufferedImage img=icons.get(r.id);
            if(img!=null)name.add(new JLabel(new ImageIcon(img)),BorderLayout.WEST);
            JButton star=new JButton(r.favourite?"★":"☆");star.setForeground(gold);
            star.setMargin(new Insets(2,4,2,4));
            int nameWidth=cardWidth()-star.getPreferredSize().width-4-(img==null?0:img.getWidth()+4);
            name.add(wrapAt(r.name+"\nLifetime statistics",nameWidth),BorderLayout.CENTER);
            star.setToolTipText(r.favourite?"Remove favourite":"Favourite item");
            star.addActionListener(e->edit.accept(expected,r.id,"favourite",Boolean.toString(!r.favourite)));
            name.add(star,BorderLayout.EAST);
            name.setMaximumSize(new Dimension(cardWidth(),name.getPreferredSize().height));
            append(identity,name);addCard(identity);
            JPanel history=section("Equipment history");
            if(expanded.contains("Equipment history"))lines(history,"Time equipped",r.duration(),"First equipped",r.date(r.first),"Last equipped",r.date(r.last),"First observed drop",r.date(r.dropDate));
            addCard(history);
            JPanel combat=section("Combat statistics");
            if(expanded.contains("Combat statistics")){
                lines(combat,"Damage taken",n(r.taken));
                if(r.weapon)lines(combat,"Damage dealt",n(r.damage),"Highest hit",n(r.highest));
                else append(combat,wrapped("Damage dealt is tracked for weapons."));
            }
            addCard(combat);
            JPanel boss=section("Boss statistics");
            if(expanded.contains("Boss statistics")){
                lines(boss,"Total bosses killed",n(r.bossTotal()),"Deaths",n(r.deaths));
                List<Map.Entry<String,Long>> ranked=r.topBosses();
                if(ranked.isEmpty())append(boss,wrapped("No boss kills recorded."));
                else{
                    JTextArea title=wrapped(allBosses?"All bosses killed":"Top 5 bosses killed");title.setForeground(gold);append(boss,title);
                    for(int i=0;i<Math.min(allBosses?ranked.size():5,ranked.size());i++)line(boss,ranked.get(i).getKey(),n(ranked.get(i).getValue()));
                    if(ranked.size()>5)append(boss,action(allBosses?"Show top 5":"View all bosses",()->{allBosses=!allBosses;lastRender="";showRecord();}));
                }
            }
            addCard(boss);
            JPanel loot=section("Loot & biggest drops");
            if(expanded.contains("Loot & biggest drops"))lines(loot,"Observed loot",n(r.loot)+" gp","Biggest drop",r.biggestName+" ("+n(r.biggest)+" gp)","Times received as loot",n(r.drops));
            addCard(loot);
            JPanel supplies=section("Supplies consumed");
            if(expanded.contains("Supplies consumed")){
                if(r.supplies.isEmpty())append(supplies,wrapped("No food or potion use recorded yet."));
                String[] categories={"Food & potions"};
                for(int i=0;i<categories.length;i++){
                    boolean first=true;
                    for(Map.Entry<String,SupplyStat> e:r.supplies.entrySet()){
                        String key=e.getKey();
                        int kind=key.endsWith(MilestoneGoals.AMMO)?1:key.endsWith(MilestoneGoals.RUNE)?2:key.endsWith(MilestoneGoals.CHARGE)?3:0;
                        if(kind!=i)continue;
                        if(first){JTextArea label=wrapped(categories[i]);label.setForeground(gold);append(supplies,label);first=false;}
                        SupplyStat v=e.getValue();
                        String display=kind==0?key:key.substring(0,key.lastIndexOf(" ("));
                        line(supplies,display,n(v.quantity)+" / "+displayGp(v.costTwelfths)+(v.unpriced>0?" ("+n(v.unpriced)+" unpriced)":""));
                    }
                }
                lines(supplies,"Known supply cost",displayGp(r.supplyCost()));
                append(supplies,wrapped("Costs use RuneLite prices at observation. Only food and potion consumption is tracked."));
            }
            addCard(supplies);
            JPanel profit=section("Profit analysis");
            if(expanded.contains("Profit analysis")){
                lines(profit,"Loot since v1",n(r.trackedLoot)+" gp","Known supply cost",displayGp(r.supplyCost()),"Estimated tracked margin",displayGp(r.trackedLoot*12-r.supplyCost()));
                if(r.unpriced()>0)line(profit,"Unpriced supply uses",n(r.unpriced()));
                append(profit,wrapped("Partial estimated margin. Ammunition, runes, weapon charges and other unrecorded costs are excluded. Do not sum across equipment."));
            }
            addCard(profit);
            JPanel milestone=section("Personal milestones");
            if(expanded.contains("Personal milestones")){
                for(Map.Entry<String,Long> goal:MilestoneGoals.targets(config,r).entrySet()){
                    String key=goal.getKey();long target=goal.getValue(),value=MilestoneGoals.value(r,key);
                    line(milestone,key,n(value)+" / "+n(target));
                    JProgressBar bar=new JProgressBar(0,100);
                    bar.setValue((int)Math.min(100,value*100.0/target));
                    bar.setForeground(value>=target?new Color(94,171,97):gold);
                    bar.setMaximumSize(new Dimension(Integer.MAX_VALUE,9));append(milestone,bar);
                    if(value>=target){
                        Long date=r.achieved.get(MilestoneGoals.id(key,target));
                        append(milestone,wrapped(date==null?"Completed":"Completed "+r.date(date)));
                    }
                }
                append(milestone,action("Edit item targets",()->{
                    JTextArea input=new JTextArea(r.personalGoals,8,22);input.setLineWrap(true);
                    JPanel dialog=new JPanel(new BorderLayout(0,5));
                    dialog.add(new JLabel("One target per line: Damage dealt=1m"),BorderLayout.NORTH);
                    dialog.add(new JScrollPane(input),BorderLayout.CENTER);
                    if(JOptionPane.showConfirmDialog(this,dialog,"Item targets (0 disables)",JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION)
                        edit.accept(expected,r.id,"goals",input.getText().substring(0,Math.min(input.getText().length(),4000)));
                }));
                append(milestone,wrapped("Defaults in plugin settings. Item targets override matching defaults. Leave blank to inherit."));
            }
            addCard(milestone);
            JPanel collections=section("Collection log");
            if(expanded.contains("Collection log")){
                line(collections,"Unlocks",n(r.collections.size()));
                for(String item:r.collections)append(collections,wrapped(item));
            }
            addCard(collections);
            JPanel notes=section("Personal notes");
            if(expanded.contains("Personal notes")){append(notes,wrapped(r.notes.isEmpty()?"No notes yet.":r.notes));append(notes,action("Edit notes",()->editNotes(expected,r)));}
            addCard(notes);
            JPanel manage=section("Manage item history");
            if(expanded.contains("Manage item history")){
                append(manage,action("Reset stats",()->{if(confirm("Reset "+r.name+" statistics? Dates and notes are kept."))edit.accept(expected,r.id,"reset","");}));
                JButton delete=action("Delete item history",()->{if(confirm("Permanently delete "+r.name+" history? Drop snapshots are kept."))edit.accept(expected,r.id,"delete","");});
                delete.setEnabled(!slots.containsValue(r.id));
                if(!delete.isEnabled())delete.setToolTipText("Unequip this item first");
                append(manage,delete);
            }
            addCard(manage);
            append(draft,wrapped("Statistics reflect gear worn at observed events. Loot is estimated, not proof of pickup."));
        }
        syncPanel(details,draft);
        draft=null;
        if(newSelection)info.getVerticalScrollBar().setValue(0);
    }
    // Keep visible Swing components attached during periodic statistic updates.
    private void syncPanel(JPanel live,JPanel next){
        Component[] old=live.getComponents(), fresh=next.getComponents();
        int common=Math.min(old.length,fresh.length);
        for(int i=0;i<common;i++){
            Component a=old[i], b=fresh[i];
            if(a.getClass()!=b.getClass()||!Objects.equals(a.getName(),b.getName())){
                replaceChild(live,next,a,b,i);
                continue;
            }
            if(a instanceof JPanel){
                JPanel pa=(JPanel)a,pb=(JPanel)b;
                if(!pa.getLayout().getClass().equals(pb.getLayout().getClass())){
                    replaceChild(live,next,a,b,i);continue;
                }
                // BorderLayout children can change roles when an image becomes available.
                if(pa.getLayout() instanceof BorderLayout && !sameConstraints(pa,pb)){
                    replaceChild(live,next,a,b,i);continue;
                }
                syncPanel(pa,pb);
            }else if(a instanceof JTextArea){
                JTextArea x=(JTextArea)a,y=(JTextArea)b;
                if(!x.getText().equals(y.getText()))x.setText(y.getText());
            }else if(a instanceof JLabel){
                JLabel x=(JLabel)a,y=(JLabel)b;
                if(!Objects.equals(x.getText(),y.getText()))x.setText(y.getText());
                Icon xi=x.getIcon(), yi=y.getIcon();
                if(xi instanceof ImageIcon && yi instanceof ImageIcon){
                    if(((ImageIcon)xi).getImage()!=((ImageIcon)yi).getImage())x.setIcon(yi);
                }else if(!Objects.equals(xi,yi))x.setIcon(yi);
            }else if(a instanceof JButton){
                JButton x=(JButton)a,y=(JButton)b;
                if(!Objects.equals(x.getText(),y.getText()))x.setText(y.getText());
                if(x.isEnabled()!=y.isEnabled())x.setEnabled(y.isEnabled());
                if(!Objects.equals(x.getToolTipText(),y.getToolTipText()))x.setToolTipText(y.getToolTipText());
                // Actions must refer to the most recent item/account snapshot.
                for(java.awt.event.ActionListener l:x.getActionListeners())x.removeActionListener(l);
                for(java.awt.event.ActionListener l:y.getActionListeners())x.addActionListener(l);
            }else if(a instanceof JProgressBar){
                JProgressBar x=(JProgressBar)a,y=(JProgressBar)b;
                if(x.getValue()!=y.getValue())x.setValue(y.getValue());
            }
            if(!Objects.equals(a.getFont(),b.getFont()))a.setFont(b.getFont());
            if(!Objects.equals(a.getForeground(),b.getForeground()))a.setForeground(b.getForeground());
            if(b.isPreferredSizeSet()&&!Objects.equals(a.getPreferredSize(),b.getPreferredSize()))a.setPreferredSize(b.getPreferredSize());
            if(b.isMinimumSizeSet()&&!Objects.equals(a.getMinimumSize(),b.getMinimumSize()))a.setMinimumSize(b.getMinimumSize());
            if(b.isMaximumSizeSet()&&!Objects.equals(a.getMaximumSize(),b.getMaximumSize()))a.setMaximumSize(b.getMaximumSize());
        }
        for(int i=old.length-1;i>=fresh.length;i--)live.remove(i);
        for(int i=common;i<fresh.length;i++)insertChild(live,next,fresh[i],i);
        if(old.length!=fresh.length){live.revalidate();live.repaint();}
    }
    private boolean sameConstraints(JPanel a,JPanel b){
        Component[] x=a.getComponents(),y=b.getComponents();
        if(x.length!=y.length)return false;
        BorderLayout ax=(BorderLayout)a.getLayout(),by=(BorderLayout)b.getLayout();
        for(int i=0;i<x.length;i++)if(!Objects.equals(ax.getConstraints(x[i]),by.getConstraints(y[i])))return false;
        return true;
    }
    private void replaceChild(JPanel live,JPanel next,Component old,Component fresh,int i){
        live.remove(old);
        insertChild(live,next,fresh,i);
        live.revalidate();live.repaint();
    }
    private void insertChild(JPanel live,JPanel next,Component fresh,int i){
        Object constraint=next.getLayout() instanceof BorderLayout?((BorderLayout)next.getLayout()).getConstraints(fresh):null;
        live.add(fresh,constraint,i);
    }
    private void milestone(JPanel p,String label,long value,long... goals){
        long goal=goals[goals.length-1];for(long x:goals){if(value<x){goal=x;break;}}
        boolean hours=label.equals("Hours equipped");
        long v=hours?value/6000:value,g=hours?goal/6000:goal;
        line(p,label,n(v)+" / "+n(g));
        JProgressBar bar=new JProgressBar(0,100);bar.setValue((int)Math.min(100,value*100.0/goal));
        bar.setForeground(gold);bar.setMaximumSize(new Dimension(Integer.MAX_VALUE,9));append(p,bar);
    }
}