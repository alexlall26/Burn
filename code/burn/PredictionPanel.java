package burn;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.event.*;

public final class PredictionPanel extends JPanel {
    private final java.util.function.Consumer<SwingWorker<PredictionSession,Void>> schedule;
    private final ModelBundle model;
    private final FeatureSchema schema;
    private final Map<String,JComponent> editors = new LinkedHashMap<>();
    private final Set<String> answeredScales = new HashSet<>();
    private final Map<String,JLabel> errors = new LinkedHashMap<>();
    private final Map<String,JToggleButton> groups = new HashMap<>();
    private final Map<String,JLabel> progress = new HashMap<>();
    private static final Color COMPLETE = new Color(153,223,178);
    private final JLabel result = new JLabel("Enter your profile");
    private final Map<BurnoutLabel,JProgressBar> bars = new EnumMap<>(BurnoutLabel.class);
    private final JLabel nextStep = new JLabel("<html><b>Your prediction is ready.</b><br>"
            + "At the top, choose <b>Compare Profiles</b><br>or <b>Lifestyle Plan</b> to continue.</html>");
    private final JLabel message = new JLabel("Complete all four sections.");
    private PredictionSession session;
    private final JCheckBox single = new JCheckBox("One section open at a time", true);
    private long revision;

    public PredictionPanel(ModelBundle model) {
        this(model, SwingWorker::execute);
    }

    PredictionPanel(ModelBundle model, java.util.function.Consumer<SwingWorker<PredictionSession,Void>> schedule) {
        super(new BorderLayout(20,12));
        this.schedule = schedule;
        this.model = model;
        schema = model.trainingReferences().schema();
        setBorder(BorderFactory.createEmptyBorder(18,20,16,20));
        var form = new JPanel();
        form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));

        var sections = new LinkedHashMap<String,JPanel>();
        for (String name : List.of("Background","Work","Mental well-being","Daily habits")) {
            var toggle = new JToggleButton(name, sections.isEmpty());
            toggle.setBackground(BurnStyle.SURFACE);
            toggle.setFont(toggle.getFont().deriveFont(Font.BOLD,15f));
            toggle.setBorder(BurnStyle.padding(9,12));
            toggle.setHorizontalAlignment(SwingConstants.LEFT);
            var count = new JLabel();
            count.setName(name+" progress");
            count.setFont(count.getFont().deriveFont(Font.PLAIN,13f));
            toggle.setLayout(new BorderLayout());
            toggle.add(count,BorderLayout.EAST);
            progress.put(name,count);
            var body = new JPanel();
            body.setLayout(new BoxLayout(body,BoxLayout.Y_AXIS));
            body.setVisible(toggle.isSelected());
            toggle.addItemListener(e -> {
                if (single.isSelected() && toggle.isSelected())
                    groups.values().stream().filter(other -> other != toggle).forEach(other -> other.setSelected(false));
                body.setVisible(toggle.isSelected());
                form.revalidate();
                form.repaint();
            });
            var section = new JPanel(new BorderLayout(0,6)) {
                @Override public Dimension getMaximumSize() {
                    return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);
                }
            };
            body.setBorder(BurnStyle.padding(8,12));
            section.add(toggle,BorderLayout.NORTH);
            section.add(body,BorderLayout.CENTER);
            form.add(section);
            form.add(Box.createVerticalStrut(5));
            groups.put(name,toggle);
            sections.put(name,body);
        }
        for (var section : sections.entrySet()) {
            String sectionName = section.getKey();
            if (sectionName.equals("Mental well-being") || sectionName.equals("Work")) {
                var guide = new JPanel(new GridLayout(6, 2, 16, 3));
                guide.setAlignmentX(LEFT_ALIGNMENT);
                guide.setBorder(BorderFactory.createTitledBorder("Rating legend"));
                String[] descriptions = {"Not at all", "Barely at all", "Very little", "A little",
                        "A little less than moderately", "Moderately", "A little more than moderately",
                        "Quite a bit", "A lot", "A great deal", "As much as possible"};
                for (int row = 0; row < 6; row++) {
                    guide.add(BurnStyle.labelValue(String.valueOf(row),descriptions[row]));
                    int right = row + 6;
                    if (right < descriptions.length)
                        guide.add(BurnStyle.labelValue(String.valueOf(right),descriptions[right]));
                }
                section.getValue().add(guide);
            }
            for (String type : List.of("Choices","Yes or no","Measurements","Ratings")) {
                var fields = schema.getPredictionFeatures().stream().filter(f -> group(f).equals(section.getKey())
                        && responseType(f).equals(type)).toList();
                if (fields.isEmpty()) continue;
                boolean fullWidth = section.getKey().equals("Mental well-being");
                var grid = new JPanel(new GridLayout(0,fullWidth ? 1 : 2,12,4));
                grid.setAlignmentX(LEFT_ALIGNMENT);
                for (String field : fields) addField(field,grid);
                section.getValue().add(grid);
            }
        }
        sections.keySet().forEach(this::updateProgress);
        var top = new JPanel(new BorderLayout(0,10));
        var heading = new JPanel(new BorderLayout());
        heading.add(BurnStyle.title("Your profile"));
        heading.add(single, BorderLayout.EAST);
        single.addActionListener(e -> {
            if (single.isSelected()) {
                boolean kept = false;
                for (String name : sections.keySet()) {
                    var toggle = groups.get(name);
                    if (kept) toggle.setSelected(false);
                    else kept = toggle.isSelected();
                }
            }
        });
        top.add(heading,BorderLayout.NORTH);
        var scroll = new JScrollPane(form);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        top.add(scroll);
        var submit = new JButton("Predict");
        submit.setName("Predict");
        BurnStyle.primary(submit);
        submit.addActionListener(e -> submit());
        var footer = new JPanel(new BorderLayout(8,0));
        footer.add(message);
        footer.add(submit,BorderLayout.EAST);
        top.add(footer,BorderLayout.SOUTH);
        add(top);
        var summary = new JPanel();
        BurnStyle.card(summary);
        summary.setPreferredSize(new Dimension(280,1));
        summary.setLayout(new BoxLayout(summary,BoxLayout.Y_AXIS));
        summary.add(BurnStyle.mascot(BurnStyle.title("Prediction result"),"prediction"));
        summary.add(Box.createVerticalStrut(12));
        result.setFont(result.getFont().deriveFont(Font.BOLD,20f));
        result.setName("Result");
        result.setForeground(BurnStyle.EMBER);
        summary.add(result);
        summary.add(Box.createVerticalStrut(18));
        summary.add(new JLabel("How the 100 trees voted"));
        for (var label : BurnoutLabel.values()) {
            summary.add(Box.createVerticalStrut(8));
            summary.add(new JLabel(display(label)));
            var bar = new JProgressBar(0,100);
            bar.setName(label.name());
            bar.setAlignmentX(LEFT_ALIGNMENT);
            bar.setMaximumSize(new Dimension(220,20));
            bar.setForeground(BurnStyle.EMBER);
            bar.setBackground(BurnStyle.CANVAS);
            bar.setStringPainted(true);
            bar.setString("—");
            bars.put(label,bar);
            summary.add(bar);
        }
        nextStep.setAlignmentX(LEFT_ALIGNMENT);
        nextStep.setBorder(BorderFactory.createEmptyBorder(18,0,0,0));
        nextStep.setVisible(false);
        summary.add(nextStep);
        add(summary,BorderLayout.EAST);
    }

    private static String group(String name) {
        return switch(name) {
            case "Age","Gender","Country","Education_Level" -> "Background";
            case "Occupation","Employment_Status","Monthly_Income_USD","Work_Hours_Per_Week","Remote_Work",
                 "Job_Satisfaction","Work_Life_Balance","Productivity_Score" -> "Work";
            case "Stress_Level","Anxiety_Score","Depression_Score","Mood_Score","Emotional_Stability",
                 "Chronic_Stress","Support_System","Life_Satisfaction" -> "Mental well-being";
            default -> "Daily habits";
        };
    }

    private static String display(BurnoutLabel label) {
        return label.name().charAt(0) + label.name().substring(1).toLowerCase(Locale.ROOT);
    }

    static boolean scaledScore(FeatureSchema.Definition d) {
        return d.type()==FeatureSchema.Type.INTEGER && d.min()==0 && d.max()==100;
    }

    private String responseType(String field) {
        var d = schema.getDefinition(field);
        if (d.categories().size()==2 && d.categories().containsAll(List.of("Yes","No"))) return "Yes or no";
        if (!d.categories().isEmpty()) return "Choices";
        if (scaledScore(d) || (d.min()==1 && d.max()==10)) return "Ratings";
        return "Measurements";
    }

    private void addField(String field, JPanel section) {
        var def = schema.getDefinition(field);
        JComponent editor;
        var value = new JLabel();
        String type = responseType(field);
        if (field.equals("Monthly_Income_USD")) {
            var income = new JTextField();
            income.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { edited(field); }
                public void removeUpdate(DocumentEvent e) { edited(field); }
                public void changedUpdate(DocumentEvent e) { edited(field); }
            });
            editor = income;
        } else if (def.categories().isEmpty()) {
            int step = def.type()==FeatureSchema.Type.DECIMAL ? 10 : 1;
            int min = def.min()*step;
            int max = def.max()*step;
            var slider = new JSlider(min,max,min);
            slider.setUI(new BurnStyle.ScaleUI(slider));
            slider.setToolTipText("Click or use the arrow keys to choose a value. Home selects the minimum.");
            value.setName(field+" value");
            value.setText("Not selected");
            Runnable selectValue = () -> {
                answeredScales.add(field);
                value.setText((step==10 || scaledScore(def)) ? Double.toString(slider.getValue()/10.0) : Integer.toString(slider.getValue()));
                edited(field);
            };
            slider.addChangeListener(e -> selectValue.run());
            slider.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && !answeredScales.contains(field)) selectValue.run();
                }
            });
            // A slider at its minimum has no change event when Home or Left is pressed.
            for (String key : List.of("minScroll","negativeUnitIncrement","negativeBlockIncrement")) {
                Action original = slider.getActionMap().get(key);
                if (original == null) continue;
                slider.getActionMap().put(key,new AbstractAction() {
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        original.actionPerformed(e);
                        if (!answeredScales.contains(field)) selectValue.run();
                    }
                });
            }
            editor = slider;
        } else {
            var choices = switch (field) {
                case "Stress_Level" -> List.of("Low","Moderate","High");
                case "Sleep_Quality","Support_System" -> List.of("Poor","Average","Good","Excellent");
                case "Exercise_Frequency" -> List.of("Never","Rarely","Weekly","Daily");
                default -> def.categories();
            };
            var combo = new JComboBox<>(choices.toArray(String[]::new));
            combo.setUI(new javax.swing.plaf.basic.BasicComboBoxUI() {
                @Override protected JButton createArrowButton() {
                    return new javax.swing.plaf.basic.BasicArrowButton(SwingConstants.SOUTH,
                            BurnStyle.SURFACE, Color.WHITE, Color.WHITE, BurnStyle.LINE);
                }
            });
            combo.setBorder(BorderFactory.createLineBorder(new Color(179,175,169)));
            combo.setSelectedIndex(-1);
            combo.addActionListener(e -> edited(field));
            editor = combo;
        }
        editor.setName(field);
        editors.put(field,editor);
        var cell = new JPanel(new BorderLayout(0,3));
        var caption = new JLabel(field.replace('_',' ') + (scaledScore(def) ? " (0.0–10.0)" : type.equals("Ratings") ? " (1–10)" : type.equals("Measurements") ? " ("+def.min()+"–"+def.max()+")" : ""));
        caption.setFont(caption.getFont().deriveFont(Font.BOLD));
        caption.setLabelFor(editor);
        var line = new JPanel(new BorderLayout());
        line.add(caption,BorderLayout.WEST);
        String question = switch (field) {
            case "Anxiety_Score" -> "How anxious have you been feeling?";
            case "Depression_Score" -> "How low/down have you been feeling?";
            case "Mood_Score" -> "How positive has your mood been?";
            case "Emotional_Stability" -> "How steady do your emotions feel when things get stressful?";
            case "Life_Satisfaction" -> "How satisfied are you with your life overall?";
            case "Stress_Level" -> "How much stress do you feel?";
            case "Chronic_Stress" -> "Has stress been a continuing part of your life?";
            case "Support_System" -> "How would you rate the support you can count on?";
            default -> "";
        };
        if (!question.isEmpty()) {
            var prompt = new JLabel(question);
            prompt.setBorder(BurnStyle.padding(0,10));
            line.add(prompt,BorderLayout.CENTER);
            editor.getAccessibleContext().setAccessibleDescription(question);
        }
        value.setForeground(BurnStyle.EMBER);
        value.setFont(value.getFont().deriveFont(Font.BOLD));
        line.add(value,BorderLayout.EAST);
        cell.add(line,BorderLayout.NORTH);
        cell.add(editor);
        var error = new JLabel(" ");
        error.setName(field+" error");
        error.setForeground(BurnStyle.EMBER);
        errors.put(field,error);
        cell.add(error,BorderLayout.SOUTH);
        section.add(cell);
    }

    public Optional<PredictionSession> currentSession() { return Optional.ofNullable(session); }

    private void setSession(PredictionSession next) {
        var previous = session;
        session = next;
        nextStep.setVisible(next != null);
        firePropertyChange("predictionSession", previous, next);
    }

    private void edited(String field) {
        updateProgress(group(field));
        revision++;
        setSession(null);
        result.setText("Awaiting prediction");
        errors.get(field).setText(" ");
        bars.values().forEach(b -> { b.setValue(0); b.setString("—"); });
        message.setText("Select Predict when ready.");
    }

    private Object editorValue(String field, JComponent editor) {
        if (editor instanceof JSlider slider) {
            if (!answeredScales.contains(field)) return null;
            if (schema.getDefinition(field).type()==FeatureSchema.Type.DECIMAL) return slider.getValue()/10.0;
            return slider.getValue();
        }
        if (editor instanceof JTextField text) return text.getText().trim();
        return ((JComboBox<?>)editor).getSelectedItem();
    }

    private void updateProgress(String section) {
        int valid = 0;
        int total = 0;
        for (var entry : editors.entrySet()) {
            String field = entry.getKey();
            if (!group(field).equals(section)) continue;
            total++;
            Object value = editorValue(field,entry.getValue());
            if (value == null || value.toString().isBlank()) continue;
            try {
                schema.getDefinition(field).parse(value.toString());
                valid++;
            } catch (IllegalArgumentException | ArithmeticException ignored) {
                // The editable field may temporarily hold an incomplete value.
            }
        }
        boolean complete = valid == total && total > 0;
        var count = progress.get(section);
        count.setText(valid + "/" + total + (complete ? " complete" : ""));
        count.setForeground(complete ? COMPLETE : Color.WHITE);
        var header = groups.get(section);
        header.setIcon(complete ? Marker.COMPLETE : Marker.OPEN);
        header.getAccessibleContext().setAccessibleDescription(count.getText());
    }

    private enum Marker implements Icon {
        OPEN, COMPLETE;
        public int getIconWidth() { return 22; }
        public int getIconHeight() { return 18; }
        public void paintIcon(Component c, Graphics g, int x, int y) {
            var ink = (Graphics2D)g.create();
            ink.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            ink.setStroke(new BasicStroke(2));
            if (this == COMPLETE) {
                ink.setColor(PredictionPanel.COMPLETE);
                ink.fillOval(x,y,17,17);
                ink.setColor(new Color(31,51,38));
                ink.drawPolyline(new int[]{x+4,x+7,x+13},new int[]{y+8,y+11,y+5},3);
            } else {
                ink.setColor(Color.LIGHT_GRAY);
                ink.drawOval(x+1,y+1,15,15);
            }
            ink.dispose();
        }
    }

    private void submit() {
        var input = new LinkedHashMap<String,Object>();
        editors.forEach((field,editor) -> input.put(field,editorValue(field,editor)));
        submit(input);
    }

    void submit(Map<String,?> input) {
        long request = ++revision;
        setSession(null);
        Map<String,Object> snapshot;
        try {
            snapshot = PredictionInput.parse(schema,input);
        } catch (PredictionInput.Invalid ex) {
            result.setText("Awaiting prediction");
            bars.values().forEach(bar -> { bar.setValue(0); bar.setString("—"); });
            var invalid = new ArrayList<>(ex.errors.keySet());
            errors.forEach((field,label) -> label.setText(ex.errors.getOrDefault(field," ")));
            for (String name : (single.isSelected() ? List.of(invalid.get(0)) : invalid)) {
                var toggle = groups.get(group(name));
                if (!toggle.isSelected()) toggle.doClick(0);
            }
            var first = editors.get(invalid.get(0));
            SwingUtilities.invokeLater(() -> { first.scrollRectToVisible(first.getVisibleRect()); first.requestFocusInWindow(); });
            message.setText("Check "+invalid.size()+" highlighted field(s).");
            return;
        }
        errors.values().forEach(label -> label.setText(" "));
        message.setText("Predicting…");
        schedule.accept(new SwingWorker<PredictionSession,Void>() {
            protected PredictionSession doInBackground() {
                return model.predictSession(snapshot,model.modelVersion());
            }
            protected void done() {
                if (request != revision) return;
                try {
                    setSession(get());
                    result.setText(display(session.result().label()) + " burnout risk");
                    bars.forEach((label,bar) -> {
                        int percent = (int)Math.round(100 * session.result().voteFractions().get(label));
                        bar.setValue(percent);
                        bar.setString(percent+"%");
                    });
                    message.setText(" ");
                } catch (ExecutionException ex) { message.setText("Prediction failed: "+ex.getCause().getMessage()); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); message.setText("Prediction interrupted."); }
            }
        });
    }
}
