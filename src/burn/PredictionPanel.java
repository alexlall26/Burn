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
    private final Map<String,JLabel> errors = new LinkedHashMap<>();
    private final Map<String,JToggleButton> groups = new HashMap<>();
    private final JLabel result = new JLabel("Enter your profile");
    private final Map<BurnoutLabel,JProgressBar> bars = new EnumMap<>(BurnoutLabel.class);
    private final JLabel message = new JLabel("Complete all four sections.");
    private PredictionSession session;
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
            toggle.setBackground(Color.WHITE);
            toggle.setFont(toggle.getFont().deriveFont(Font.BOLD,15f));
            toggle.setBorder(BurnStyle.padding(9,12));
            toggle.setHorizontalAlignment(SwingConstants.LEFT);
            var body = new JPanel(new GridLayout(0,2,12,6));
            body.setVisible(toggle.isSelected());
            toggle.addActionListener(e -> { body.setVisible(toggle.isSelected()); form.revalidate(); });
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
        for (String field : schema.getPredictionFeatures()) addField(field,sections.get(group(field)));
        var top = new JPanel(new BorderLayout(0,10));
        top.add(BurnStyle.title("Your profile"),BorderLayout.NORTH);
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
        summary.setPreferredSize(new Dimension(250,1));
        summary.setLayout(new BoxLayout(summary,BoxLayout.Y_AXIS));
        summary.add(BurnStyle.title("Prediction result"));
        summary.add(Box.createVerticalStrut(12));
        result.setFont(result.getFont().deriveFont(Font.BOLD,20f));
        result.setName("Result");
        result.setForeground(BurnStyle.EMBER);
        summary.add(result);
        summary.add(Box.createVerticalStrut(18));
        summary.add(new JLabel("Tree votes"));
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

    private void addField(String field, JPanel section) {
        var def = schema.getDefinition(field);
        JComponent editor;
        if (def.categories().isEmpty()) {
            var text = new JTextField(12);
            text.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { edited(field); }
                public void removeUpdate(DocumentEvent e) { edited(field); }
                public void changedUpdate(DocumentEvent e) { edited(field); }
            });
            editor = text;
        } else {
            var combo = new JComboBox<>(def.categories().toArray(String[]::new));
            combo.setSelectedIndex(-1);
            combo.addActionListener(e -> edited(field));
            editor = combo;
        }
        editor.setName(field);
        editors.put(field,editor);
        var cell = new JPanel(new BorderLayout(0,3));
        var caption = new JLabel(field.replace('_',' ') + (def.categories().isEmpty() ? " ("+def.min()+"–"+def.max()+")" : ""));
        caption.setLabelFor(editor);
        cell.add(caption,BorderLayout.NORTH);
        cell.add(editor);
        var error = new JLabel(" ");
        error.setName(field+" error");
        error.setForeground(new Color(148,40,29));
        errors.put(field,error);
        cell.add(error,BorderLayout.SOUTH);
        section.add(cell);
    }

    public Optional<PredictionSession> currentSession() { return Optional.ofNullable(session); }

    private void setSession(PredictionSession next) {
        var previous = session;
        session = next;
        firePropertyChange("predictionSession", previous, next);
    }

    private void edited(String field) {
        revision++;
        setSession(null);
        result.setText("Awaiting prediction");
        errors.get(field).setText(" ");
        bars.values().forEach(b -> { b.setValue(0); b.setString("—"); });
        message.setText("Select Predict when ready.");
    }

    private void submit() {
        long request = ++revision;
        setSession(null);
        var input = new LinkedHashMap<String,Object>();
        var invalid = new ArrayList<String>();
        editors.forEach((name,editor) -> {
            Object raw = editor instanceof JTextField text ? text.getText().strip() : ((JComboBox<?>)editor).getSelectedItem();
            var def = schema.getDefinition(name);
            String problem = " ";
            if (raw == null || raw.toString().isBlank()) problem = "Required";
            else if (!schema.isValidValue(name,raw)) problem = def.type()==FeatureSchema.Type.INTEGER
                    ? "Enter a whole number in range." : "Enter a value in range.";
            else input.put(name,def.parse(raw.toString()));
            errors.get(name).setText(problem);
            if (!problem.isBlank()) invalid.add(name);
        });
        if (!invalid.isEmpty()) {
            for (String name : invalid) {
                var toggle = groups.get(group(name));
                if (!toggle.isSelected()) toggle.doClick(0);
            }
            var first = editors.get(invalid.get(0));
            SwingUtilities.invokeLater(() -> { first.scrollRectToVisible(first.getVisibleRect()); first.requestFocusInWindow(); });
            message.setText("Check "+invalid.size()+" highlighted field(s).");
            return;
        }
        var snapshot = Map.copyOf(input);
        message.setText("Predicting…");
        schedule.accept(new SwingWorker<PredictionSession,Void>() {
            protected PredictionSession doInBackground() {
                return new PredictionSession(snapshot,model.modelVersion(),model.predict(snapshot));
            }
            protected void done() {
                if (request != revision) return;
                try {
                    setSession(get());
                    result.setText(display(session.result().label()));
                    bars.forEach((label,bar) -> {
                        int percent = (int)Math.round(100 * session.result().voteFractions().get(label));
                        bar.setValue(percent);
                        bar.setString(percent+"%");
                    });
                    message.setText("Prediction complete.");
                } catch (ExecutionException ex) { message.setText("Prediction failed: "+ex.getCause().getMessage()); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); message.setText("Prediction interrupted."); }
            }
        });
    }
}
