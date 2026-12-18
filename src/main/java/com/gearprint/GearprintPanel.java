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
    private final JTextArea details=new JTextArea("Select an item");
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
    GearprintPanel(java.util.function.Consumer<DropSnapshot> deleteDrop){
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
            @Override public void componentResized(java.awt.event.ComponentEvent e){refreshHeading();}
        });
        add(top,BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                if (!SwingUtilities.isRightMouseButton(e)) return;
                if (mode.getSelectedIndex() != 5) return;

                int index = list.locationToIndex(e.getPoint());
                if (index < 0) return;
                if (!list.getCellBounds(index, index).contains(e.getPoint())) return;

                Row row = model.get(index);
                if (row.drop == null) return;

                list.setSelectedIndex(index);

                JPopupMenu menu = new JPopupMenu();
                JMenuItem remove = new JMenuItem("Delete drop");

                remove.addActionListener(a -> {
                    int confirm = JOptionPane.showConfirmDialog(
                            list,
                            "Delete this drop?",
                            "Confirm deletion",
                            JOptionPane.YES_NO_OPTION
                    );

                    if (confirm == JOptionPane.YES_OPTION) {
                        deleteDrop.accept(row.drop);
                    }
                });

                menu.add(remove);
                menu.show(list, e.getX(), e.getY());
            }
        });
        list.setCellRenderer((l,r,i,selected,focus)->{
            String text=r.slot.isEmpty()?r.label:r.slot+": "+r.label;
            GearRecord item=r.drop==null?records.get(r.id):null;
            if(item!=null){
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
        details.setEditable(false);details.setLineWrap(true);details.setWrapStyleWord(true);
        details.setBackground(new Color(32,32,32));details.setForeground(new Color(230,230,230));
        details.setBorder(BorderFactory.createEmptyBorder(8,6,8,6));
        JPanel body=new JPanel(new BorderLayout(0,5));
        JScrollPane items=new JScrollPane(list);items.setPreferredSize(new Dimension(185,220));
        JScrollPane info=new JScrollPane(details);info.setPreferredSize(new Dimension(185,260));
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
    void update(List<GearRecord> next,Map<Integer,Integer> equipped,Map<Integer,BufferedImage> art,String message,String name,List<DropSnapshot> nextDrops){
        String nextName=name==null?"":name;
        if(!character.equals(nextName)){character=nextName;previewId=-1;refreshHeading();}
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
            sorted.sort(cmp);
            for(GearRecord r:sorted)if(r.name.toLowerCase(Locale.ROOT).contains(q))rows.add(new Row(r.id,r.name,""));
        }
        boolean same=rows.size()==model.size();
        if(same)for(int i=0;i<rows.size();i++){Row a=rows.get(i),b=model.get(i);if(a.id!=b.id||!a.label.equals(b.label)||!a.slot.equals(b.slot)||a.drop!=b.drop){same=false;break;}}
        if(!same){
            rebuilding=true;
            model.clear();int index=-1;
            for(Row r:rows){if(current>0&&r.id==current)index=model.size();model.addElement(r);}
            if(index>=0)list.setSelectedIndex(index);
            else for(int i=0;i<model.size();i++){if(model.get(i).id>0){list.setSelectedIndex(i);break;}}
        }
        rebuilding=false;
list.repaint();showRecord();
    }
    private void showRecord(){
        Row row=list.getSelectedValue();
        if(mode.getSelectedIndex()==5){
            copy.setEnabled(row!=null&&row.drop!=null);
            copy.setText("Copy drop details");
            String text=row==null||row.drop==null?"No qualifying drops yet. Set Minimum drop value (GP) in Gearprint settings.":row.drop.summary();
            if(!text.equals(details.getText()))details.setText(text);
            return;
        }
        copy.setText("Copy item stats");
        GearRecord r=previewId>0?records.get(previewId):row==null?null:records.get(row.id);
        copy.setEnabled(r!=null);
        if(r==null){details.setText(mode.getSelectedIndex()==4&&model.isEmpty()?"No weapons with recorded damage match this view.":"Select a tracked item.");return;}
        StringBuilder b=new StringBuilder(r.summary());
        if(!r.bosses.isEmpty()){b.append("\n\nBOSS BREAKDOWN");r.bosses.forEach((n,v)->b.append("\n").append(n).append(": ").append(v));}
        if(!r.collections.isEmpty()){b.append("\n\nCOLLECTION LOG");for(String n:r.collections)b.append("\n").append(n);}
        b.append("\n\nCombat and loot are attributed to gear worn at the observed event. Loot is estimated value, not profit. A drop date does not confirm pickup.");
        String text=b.toString();
        if(!text.equals(details.getText())){int caret=details.getCaretPosition();details.setText(text);details.setCaretPosition(Math.min(caret,text.length()));}
    }
}
