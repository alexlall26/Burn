package burn;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;

final class BurnStyle {
    static final Color CANVAS = new Color(44,42,39);
    static final Color SURFACE = new Color(57,55,52);
    static final Color LINE = new Color(97,92,86);
    static final Color EMBER = new Color(255,153,94);

    static JLabel accent(String text) {
        var label = new JLabel(text);
        label.setForeground(EMBER);
        return label;
    }

    static JPanel labelValue(String label, String value) {
        var row = new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));
        row.setOpaque(false);
        row.add(accent(label));
        row.add(Box.createHorizontalStrut(5));
        row.add(new JLabel(value));
        return row;
    }

    static void install() {
        for (var key : new java.util.ArrayList<>(UIManager.getLookAndFeelDefaults().keySet())) {
            if (!(key instanceof String name)) continue;
            if (!(name.startsWith("ScrollBar.") || name.startsWith("ComboBox.") ||
                    name.startsWith("ProgressBar.") || name.startsWith("ToggleButton.") ||
                    name.startsWith("TextField.") || name.startsWith("Button."))) continue;
            Object current = UIManager.get(name);
            if (current instanceof Color color && color.getBlue() > color.getRed())
                UIManager.put(name, new ColorUIResource(Color.WHITE));
        }
        var font = new FontUIResource("Dialog",Font.PLAIN,13);
        for (String key : new String[]{"Panel","Viewport","Label","TextArea","TextField","ComboBox","CheckBox",
                "Button","ToggleButton","TabbedPane","List","Slider","ScrollPane","ScrollBar"}) {
            UIManager.put(key+".font",font);
            UIManager.put(key+".background",new ColorUIResource(CANVAS));
            UIManager.put(key+".foreground",new ColorUIResource(Color.WHITE));
        }
        for (String key : new String[]{"Button.gradient","ToggleButton.gradient","CheckBox.gradient",
                "Slider.gradient","Slider.focusGradient","ScrollBar.gradient","MenuBar.gradient"})
            UIManager.put(key,java.util.List.of(0f,0f,SURFACE,SURFACE,SURFACE));
        for (String key : new String[]{"TabbedPane.light","TabbedPane.highlight","TabbedPane.shadow",
                "TabbedPane.darkShadow","TabbedPane.borderHightlightColor","TabbedPane.selectedBorderColor",
                "TabbedPane.contentAreaColor","TabbedPane.focus","ScrollBar.thumbHighlight","ScrollBar.thumbShadow",
                "ScrollBar.thumbDarkShadow","controlHighlight","controlShadow","controlDkShadow",
                "TitledBorder.titleColor","CheckBox.focus"})
            UIManager.put(key,Color.WHITE);
        UIManager.put("ScrollPane.border",BorderFactory.createLineBorder(LINE));
        UIManager.put("CheckBox.icon",new CheckIcon());
        UIManager.put("TabbedPane.selected",SURFACE);
        UIManager.put("TitledBorder.titleColor",Color.WHITE);
        UIManager.put("TextField.caretForeground",Color.WHITE);
        UIManager.put("ComboBox.buttonBackground",SURFACE);
        UIManager.put("Slider.focus",EMBER);
        UIManager.put("Button.focus",EMBER);
        UIManager.put("ToggleButton.focus",EMBER);
        UIManager.put("ComboBox.selectionBackground",EMBER);
        UIManager.put("ComboBox.selectionForeground",CANVAS);
        UIManager.put("TabbedPane.tabInsets",new Insets(9,16,9,16));
        UIManager.put("ToggleButton.select",new Color(117,65,39));
        UIManager.put("ProgressBar.selectionBackground",Color.WHITE);
        UIManager.put("ProgressBar.selectionForeground",CANVAS);
    }

    static final class ScaleUI extends javax.swing.plaf.basic.BasicSliderUI {
        ScaleUI(JSlider slider) { super(slider); }
        @Override public void paintTrack(Graphics g) {
            g.setColor(LINE);
            g.fillRect(trackRect.x,trackRect.y+trackRect.height/2,trackRect.width,3);
        }
        @Override public void paintThumb(Graphics g) {
            int x=thumbRect.x, y=thumbRect.y+3, w=thumbRect.width-1, h=thumbRect.height-6;
            g.setColor(Color.WHITE);
            g.fillPolygon(new int[]{x,x+w,x+w,x+w/2,x},new int[]{y,y,y+h-5,y+h,y+h-5},5);
        }
        @Override public void paintFocus(Graphics g) {
            g.setColor(EMBER);
            g.drawRect(focusRect.x,focusRect.y,focusRect.width-1,focusRect.height-1);
        }
    }

    private static final class CheckIcon implements Icon {
        public int getIconWidth() { return 18; }
        public int getIconHeight() { return 18; }
        public void paintIcon(Component c,Graphics graphics,int x,int y) {
            var g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(SURFACE);
            g.fillRoundRect(x+1,y+1,15,15,4,4);
            g.setColor(Color.WHITE);
            g.drawRoundRect(x+1,y+1,15,15,4,4);
            if (((AbstractButton)c).isSelected()) {
                g.setStroke(new BasicStroke(2.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[]{x+4,x+7,x+13},new int[]{y+9,y+12,y+5},3);
            }
            g.dispose();
        }
    }

    static Border padding(int y,int x) { return BorderFactory.createEmptyBorder(y,x,y,x); }

    static JLabel title(String text) {
        var label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD,23f));
        return label;
    }

    static void card(JComponent component) {
        component.setOpaque(true);
        component.setBackground(SURFACE);
        component.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),padding(14,16)));
    }

    static void primary(JButton button) {
        button.setBackground(EMBER);
        button.setForeground(CANVAS);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.setBorder(padding(9,18));
    }

    static JLabel mascot(JLabel label,String pose) {
        label.setIcon(new ImageIcon(BurnStyle.class.getResource(pose+".png")));
        label.setIconTextGap(8);
        return label;
    }

    static JPanel masthead() {
        var bar = new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));
        bar.setBorder(padding(9,20));
        bar.setBackground(CANVAS);
        var brand = new JLabel("Burn");
        brand.setFont(new Font("Dialog",Font.BOLD,23));
        brand.setForeground(Color.WHITE);
        mascot(brand,"brand");
        bar.add(brand);
        return bar;
    }
}
