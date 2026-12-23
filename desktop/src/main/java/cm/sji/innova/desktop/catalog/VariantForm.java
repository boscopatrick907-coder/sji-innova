package cm.sji.innova.desktop.catalog;

import cm.sji.innova.core.product.*;
import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.*;

/** A scrollable product form; custom pairs and categories stay optional. */
public final class VariantForm extends JPanel {
    private final JTextField name=new JTextField(),price=new JTextField(),buying=new JTextField(),model=new JTextField();
    private final JComboBox<String> family=new JComboBox<>(),category=new JComboBox<>();
    private final JComboBox<String> unit=new JComboBox<>(new String[]{"piece","bag","kg","litre"});
    private final JPanel specs=CatalogStyle.panel(new GridLayout(0,1,0,8));
    private final JLabel error=new JLabel(" ");
    private FeedbackStrip feedback;
    private final JButton save,cancel,add;
    private boolean pending;
    private UUID retainedFamily;
    private String retainedName;
    public VariantForm(ProductService products,ProductFamilyService families,UUID shop,ResourceBundle messages,
                       List<ProductFamily> groups,List<Product> items,UUID selectedFamily,
                       Runnable onCancel,Consumer<Product> onSaved,Consumer<Boolean> onPending){
        this(products,families,shop,messages,groups,items,selectedFamily,null,onCancel,onSaved,onPending);
    }
    /** With {@code editing}, the form starts from that saved product and corrects it; its unit stays as it is. */
    VariantForm(ProductService products,ProductFamilyService families,UUID shop,ResourceBundle messages,
                       List<ProductFamily> groups,List<Product> items,UUID selectedFamily,Product editing,
                       Runnable onCancel,Consumer<Product> onSaved,Consumer<Boolean> onPending){
        super(new BorderLayout(0,15));setOpaque(false);
        java.util.function.Function<String,String> t=messages::getString;
        JLabel title=CatalogStyle.label(t.apply(editing!=null?"catalog.editProduct":selectedFamily==null?"catalog.addProduct":"catalog.addVariant"),27,true);add(title,BorderLayout.NORTH);
        family.setEditable(true);((JTextField)family.getEditor().getEditorComponent()).putClientProperty("JTextField.placeholderText",t.apply("catalog.familyExample"));family.addItem("");for(var f:groups)family.addItem(f.name());
        if(selectedFamily!=null)groups.stream().filter(f->f.id().equals(selectedFamily)).findFirst().ifPresent(f->family.setSelectedItem(f.name()));
        category.setEditable(true);category.addItem("");TreeSet<String> categories=new TreeSet<>();for(var p:items)if(p.category()!=null)categories.add(p.category());for(var f:groups)if(f.category()!=null)categories.add(f.category());categories.forEach(category::addItem);
        unit.setRenderer(new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?> l,Object value,int i,boolean selected,boolean focus){return super.getListCellRendererComponent(l,t.apply("unit."+value),i,selected,focus);}});
        JPanel fields=CatalogStyle.surface(new GridBagLayout());GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.gridy=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(0,0,12,0);
        field(fields,c,t.apply("catalog.familyOptional"),family);field(fields,c,t.apply("catalog.variantName"),name);field(fields,c,t.apply("catalog.sellingRequired"),price);field(fields,c,t.apply("product.unit")+" *",unit);
        JPanel optional=CatalogStyle.panel(new GridBagLayout());GridBagConstraints d=(GridBagConstraints)c.clone();d.gridy=0;
        field(optional,d,t.apply("product.category"),category);field(optional,d,t.apply("product.buyingPrice"),buying);field(optional,d,t.apply("product.modelReference"),model);
        add=CatalogStyle.button(t.apply("catalog.addInformation"),false);
        Specification addRow=(savedKey,savedValue)->{JPanel row=CatalogStyle.panel(new BorderLayout(8,0));JPanel pair=CatalogStyle.panel(new GridLayout(1,2,8,0));JTextField key=new JTextField(savedKey),value=new JTextField(savedValue);key.putClientProperty("JTextField.placeholderText",t.apply("catalog.infoName"));value.putClientProperty("JTextField.placeholderText",t.apply("catalog.infoValue"));key.getAccessibleContext().setAccessibleName(t.apply("catalog.infoName"));value.getAccessibleContext().setAccessibleName(t.apply("catalog.infoValue"));pair.add(key);pair.add(value);row.add(pair);JButton remove=CatalogStyle.button(t.apply("catalog.remove"),false);remove.addActionListener(ev->{specs.remove(row);specs.revalidate();specs.repaint();});row.add(remove,BorderLayout.EAST);specs.add(row);specs.revalidate();specs.repaint();};
        add.addActionListener(e->addRow.add("",""));
        optional.add(specs,d);d.gridy++;optional.add(add,d);optional.setVisible(false);
        JToggleButton more=new JToggleButton(t.apply("catalog.optional"));more.setIcon(new CatalogStyle.ArrowIcon(1));more.setSelectedIcon(new CatalogStyle.ArrowIcon(2));more.setName("variantOptionalDetails");more.setIconTextGap(10);more.putClientProperty("FlatLaf.style","arc: 12");more.putClientProperty("JComponent.minimumHeight",40);more.setHorizontalAlignment(SwingConstants.LEFT);more.addActionListener(e->{optional.setVisible(more.isSelected());revalidate();});fields.add(more,c);c.gridy++;fields.add(optional,c);c.gridy++;
        JLabel stockHint=new JLabel(t.apply(editing==null?"catalog.stockHint":"catalog.editHint"));stockHint.setForeground(CatalogStyle.MUTED);fields.add(stockHint,c);
        JPanel wrapper=CatalogStyle.panel(new BorderLayout());wrapper.add(CatalogStyle.widthLimited(fields,720),BorderLayout.NORTH);JScrollPane scroll=new JScrollPane(wrapper);scroll.setBorder(null);scroll.getVerticalScrollBar().setUnitIncrement(18);scroll.getViewport().setBackground(CatalogStyle.PAPER);add(scroll,BorderLayout.CENTER);
        save=CatalogStyle.button(t.apply("action.save"),true);cancel=CatalogStyle.arrowButton(t.apply("catalog.cancel"),false,true);cancel.addActionListener(e->onCancel.run());
        JPanel footer=CatalogStyle.panel(new BorderLayout());feedback=CatalogStyle.feedback(error,FeedbackStrip.Tone.ERROR);footer.add(feedback,BorderLayout.NORTH);JPanel buttons=CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT));buttons.add(cancel);buttons.add(save);footer.add(buttons,BorderLayout.SOUTH);JPanel formGroup=CatalogStyle.panel(new BorderLayout(0,16));formGroup.add(fields,BorderLayout.NORTH);formGroup.add(footer,BorderLayout.SOUTH);wrapper.removeAll();wrapper.add(CatalogStyle.widthLimited(formGroup,720),BorderLayout.NORTH);
        if(editing!=null){
            name.setText(editing.name());price.setText(Long.toString(editing.unitPrice()));unit.setSelectedItem(editing.unit());unit.setEnabled(false);
            category.setSelectedItem(Objects.toString(editing.category(),""));model.setText(Objects.toString(editing.modelReference(),""));
            buying.setText(editing.costPrice()==null?"":editing.costPrice().toString());editing.specifications().forEach(addRow::add);
            // Family names can repeat: leaving the name alone must keep this product's own family.
            retainedFamily=editing.familyId();
            retainedName=groups.stream().filter(f->f.id().equals(editing.familyId())).map(ProductFamily::name).findFirst().orElse(null);
        }
        save.addActionListener(e->{
            if(pending)return;
            feedback.setTone(FeedbackStrip.Tone.ERROR);
            final String productName=name.getText().strip(),familyName=String.valueOf(family.getEditor().getItem()).strip(),cat=String.valueOf(category.getEditor().getItem()).strip(),ref=model.getText().strip(),unitCode=(String)unit.getSelectedItem();
            final long selling;final Long cost;Map<String,String> values=new LinkedHashMap<>();
            try{
                if(productName.isBlank())throw new IllegalArgumentException(t.apply("error.requiredName"));
                selling=Long.parseLong(price.getText().strip());cost=buying.getText().isBlank()?null:Long.parseLong(buying.getText().strip());
                if(selling<0||(cost!=null&&cost<0))throw new NumberFormatException();
                for(Component component:specs.getComponents()){
                    JPanel pair=(JPanel)((JPanel)component).getComponent(0);String k=((JTextField)pair.getComponent(0)).getText().strip(),v=((JTextField)pair.getComponent(1)).getText().strip();
                    if(k.isEmpty()&&v.isEmpty())continue;
                    if(k.isEmpty()||v.isEmpty()||values.putIfAbsent(k,v)!=null)throw new IllegalArgumentException(t.apply("error.invalidSpecifications"));
                }
            }catch(NumberFormatException ex){error.setText(t.apply("error.invalidPrice"));return;}catch(IllegalArgumentException ex){error.setText(ex.getMessage());return;}
            pending=true;setEnabledTree(fields,false);save.setEnabled(false);cancel.setEnabled(false);feedback.setTone(FeedbackStrip.Tone.INFO);error.setText(t.apply("state.saving"));onPending.accept(true);
            new SwingWorker<Product,Void>(){
                protected Product doInBackground() throws Exception{
                    if(familyName.isEmpty()&&editing!=null)return products.update(editing,null,productName,selling,ref,cost,cat,values);
                    if(familyName.isEmpty())return products.create(shop,productName,selling,ref,cost,cat,unitCode,values);
                    UUID id=familyName.equals(retainedName)?retainedFamily:null;
                    if(id==null)id=groups.stream().filter(f->f.name().equalsIgnoreCase(familyName)).map(ProductFamily::id).findFirst().orElse(null);
                    if(id==null){var created=families.create(shop,familyName,cat);id=created.id();retainedFamily=id;retainedName=familyName;}
                    if(editing!=null)return products.update(editing,id,productName,selling,ref,cost,cat,values);
                    return families.createVariant(shop,id,productName,selling,ref,cost,cat,unitCode,values);
                }
                protected void done(){
                    Product saved=null;
                    try{saved=get();}catch(Exception ex){feedback.setTone(FeedbackStrip.Tone.ERROR);error.setText(t.apply(ex.getCause() instanceof ProductChangedException?"error.productChanged":"error.saveProduct"));}
                    finally{pending=false;setEnabledTree(fields,true);unit.setEnabled(editing==null);save.setEnabled(true);cancel.setEnabled(true);onPending.accept(false);}
                    if(saved!=null)onSaved.accept(saved);
                }
            }.execute();
        });
        name.setName("variantName");unit.setName("productUnit");buying.setName("buyingPrice");error.setName("variantError");price.setName("sellingPrice");family.setName("productFamily");save.setName("saveVariant");cancel.setName("cancelVariant");
    }
    @FunctionalInterface private interface Specification{void add(String name,String value);}
    private static void field(JPanel panel,GridBagConstraints c,String text,JComponent input){JPanel row=CatalogStyle.panel(new BorderLayout(0,6));JLabel label=new JLabel(text);label.setLabelFor(input);row.add(label,BorderLayout.NORTH);row.add(input);input.setPreferredSize(new Dimension(230,36));panel.add(row,c);c.gridy++;}
    private static void setEnabledTree(Component c,boolean enabled){c.setEnabled(enabled);if(c instanceof Container p)for(Component child:p.getComponents())setEnabledTree(child,enabled);}
}
