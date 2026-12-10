package burn;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;

final class BurnStyle {
    static final Color CANVAS = new Color(248,247,243);
    static final Color INK = new Color(44,42,39);
    static final Color LINE = new Color(219,215,205);
    static final Color EMBER = new Color(153,61,31);
    static final Color TINT = new Color(250,232,219);

    static void install() {
        var font = new FontUIResource("Dialog",Font.PLAIN,13);
        for (String key : new String[]{"Label","TextArea","Table","TextField","ComboBox","CheckBox","Button","ToggleButton","TabbedPane","TableHeader"})
            UIManager.put(key+".font",font);
        for (String key : new String[]{"Panel","CheckBox","Viewport","TabbedPane"})
            UIManager.put(key+".background",new ColorUIResource(CANVAS));
        UIManager.put("Label.foreground",new ColorUIResource(INK));
        UIManager.put("TabbedPane.selected",Color.WHITE);
        UIManager.put("TabbedPane.tabInsets",new Insets(9,16,9,16));
        UIManager.put("ToggleButton.select",TINT);
        UIManager.put("ProgressBar.selectionBackground",INK);
        UIManager.put("ProgressBar.selectionForeground",Color.WHITE);
    }

    static Border padding(int y,int x) { return BorderFactory.createEmptyBorder(y,x,y,x); }

    static JLabel title(String text) {
        var label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD,23f));
        return label;
    }

    static void card(JComponent component) {
        component.setOpaque(true);
        component.setBackground(Color.WHITE);
        component.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),padding(14,16)));
    }

    static void primary(JButton button) {
        button.setBackground(EMBER);
        button.setForeground(Color.WHITE);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.setBorder(padding(9,18));
    }

    static JPanel masthead() {
        var bar = new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));
        bar.setBorder(padding(9,20));
        bar.setBackground(INK);
        var brand = new JLabel("Burn");
        brand.setFont(new Font("Dialog",Font.BOLD,23));
        brand.setForeground(Color.WHITE);
        brand.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0,4,0,0,new Color(255,153,94)),padding(0,10)));
        bar.add(brand);
        return bar;
    }
}
