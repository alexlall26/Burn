package burn;

import java.awt.*;
import java.util.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

final class LifestylePanel extends JPanel {
    private record Controls(JCheckBox lock, JLabel current, JTextField min, JTextField max) {}
    private final Map<String,Controls> rows = new LinkedHashMap<>();
    private final FeatureSchema schema;
    private final PlanSearchService service;
    private final JButton find = new JButton("Find plan"), cancel = new JButton("Cancel search");
    private final JTextArea output = new JTextArea(9,40);
    private final JLabel baseline = new JLabel();
    private PredictionSession session;
    private SwingWorker<PlanSearchService.Result,Void> worker;

    LifestylePanel(ModelBundle model) {
        this(model.trainingReferences().schema(), new PlanSearchService(model));
    }

    LifestylePanel(FeatureSchema schema, PlanSearchService service) {
        super(new BorderLayout(8,8));
        this.service = service;
        this.schema = schema;
        setBorder(BorderFactory.createEmptyBorder(16,20,16,20));
        var header = new JPanel(new GridLayout(0,1,0,4));
        header.add(BurnStyle.mascot(BurnStyle.title("Lifestyle plan"),"plan"));
        baseline.setForeground(BurnStyle.EMBER);
        baseline.setFont(baseline.getFont().deriveFont(Font.BOLD));
        header.add(baseline);
        header.add(new JLabel("Lock any habit you want to keep. For the others, choose a range that includes your current value."));
        var grid = new JPanel(new GridLayout(0,5,8,4));
        for (String label : new String[]{"Factor","Current","Locked","Minimum","Maximum"}) {
            var heading = new JLabel(label);
            heading.setFont(heading.getFont().deriveFont(Font.BOLD));
            grid.add(heading);
        }
        for (String field : schema.getEditableFeatures()) {
            var row = new Controls(new JCheckBox(), new JLabel(), new JTextField(6), new JTextField(6));
            rows.put(field,row);
            row.lock.setName(field + " lock");
            row.min.setName(field + " minimum");
            row.max.setName(field + " maximum");
            grid.add(new JLabel(field.replace('_',' ')));
            grid.add(row.current); grid.add(row.lock); grid.add(row.min); grid.add(row.max);
            row.lock.addActionListener(e -> constraintsChanged());
            var listener = new javax.swing.event.DocumentListener() {
                public void insertUpdate(javax.swing.event.DocumentEvent e) { constraintsChanged(); }
                public void removeUpdate(javax.swing.event.DocumentEvent e) { constraintsChanged(); }
                public void changedUpdate(javax.swing.event.DocumentEvent e) { constraintsChanged(); }
            };
            row.min.getDocument().addDocumentListener(listener);
            row.max.getDocument().addDocumentListener(listener);
        }
        var body = new JPanel(new BorderLayout(8,8));
        body.add(header,BorderLayout.NORTH);
        body.add(grid);
        var actions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        BurnStyle.primary(find);
        actions.add(find); actions.add(cancel);
        body.add(actions,BorderLayout.SOUTH);
        add(body,BorderLayout.NORTH);
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setName("Plan result");
        output.setMargin(new Insets(8,0,6,0));
        output.setFont(new Font("Dialog",Font.PLAIN,15));
        var resultCard = new JPanel(new BorderLayout());
        BurnStyle.card(resultCard);
        resultCard.add(BurnStyle.title("Plan result"),BorderLayout.NORTH);
        var resultScroll = new JScrollPane(output);
        resultScroll.setBorder(null);
        resultCard.add(resultScroll);
        add(resultCard);
        find.setName("Find plan");
        find.addActionListener(e -> start());
        cancel.addActionListener(e -> { invalidateSearch(); output.setText("Search cancelled before completion."); });
        setSession(null);
    }

    void setSession(PredictionSession next) {
        invalidateSearch();
        session = next;
        for (var entry : rows.entrySet()) {
            String field = entry.getKey();
            var row = entry.getValue();
            var def = schema.getDefinition(field);
            row.lock.setSelected(false);
            row.current.setText(next == null ? "" : next.input().get(field).toString());
            row.min.setText(String.valueOf(def.min()));
            row.max.setText(String.valueOf(def.max()));
        }
        baseline.setText(next == null ? "Submit a prediction first." : "Current predicted risk: " + next.result().label());
        constraintsChanged();
        if (next != null && next.result().label() == BurnoutLabel.LOW)
            output.setText("Low is already the lowest category.");
    }

    private void invalidateSearch() {
        if (worker != null) worker.cancel(true);
        worker = null;
        cancel.setEnabled(false);
        find.setEnabled(session != null && session.result().label() != BurnoutLabel.LOW);
    }

    private void constraintsChanged() {
        invalidateSearch();
        output.setText(session != null && session.result().label() == BurnoutLabel.LOW ?
                "Low is already the lowest category." : "");
        for (var row : rows.values()) {
            row.min.setEnabled(!row.lock.isSelected());
            row.max.setEnabled(!row.lock.isSelected());
        }
    }

    private void start() {
        var limits = new LinkedHashMap<String,PlanSearchService.Limit>();
        for (var entry : rows.entrySet()) {
            var def = schema.getDefinition(entry.getKey());
            var row = entry.getValue();
            try {
                boolean locked = row.lock.isSelected();
                double min = locked ? def.min() : ((Number)def.parse(row.min.getText().trim())).doubleValue();
                double max = locked ? def.max() : ((Number)def.parse(row.max.getText().trim())).doubleValue();
                limits.put(def.name(),new PlanSearchService.Limit(locked,min,max));
            } catch (IllegalArgumentException | ArithmeticException ex) {
                output.setText("Enter valid limits for " + def.name().replace('_',' ') + " within " + def.min() + " to " + def.max() + ".");
                return;
            }
        }
        var submitted = session;
        find.setEnabled(false);
        cancel.setEnabled(true);
        output.setText("Checking permitted changes…");
        worker = new SwingWorker<>() {
            protected PlanSearchService.Result doInBackground() { return service.search(submitted,limits,this::isCancelled); }
            protected void done() {
                if (worker != this) return;
                worker = null;
                cancel.setEnabled(false);
                find.setEnabled(true);
                try {
                    var result = get();
                    var text = new StringBuilder(result.message());
                    if (result.prediction() != null) {
                        text.append(" — predicted risk: ").append(submitted.result().label()).append(" → ").append(result.prediction().label());
                        int number = 1;
                        text.append("\n\nSuggested changes");
                        for (var change : result.changes()) text.append("\n").append(number++).append(". ").append(change.field().replace('_',' '))
                                .append(": ").append(change.from()).append(" → ").append(change.to());
                        var locked = new StringJoiner(", ");
                        limits.forEach((field,limit) -> {
                            if (limit.locked()) locked.add(field.replace('_',' ') + " at " + submitted.input().get(field));
                        });
                        if (locked.length()>0) text.append("\nKept as requested: ").append(locked);
                        text.append(String.format(Locale.ROOT,"\n\nSize of change (relative to training ranges): %.5f",result.distance()));
                        text.append("\nModel votes (Low / Moderate / High): ");
                        var votes = new StringJoiner(" / ");
                        for (var label : BurnoutLabel.values()) votes.add(String.format(Locale.ROOT,"%.0f%%",100*result.prediction().voteFractions().get(label)));
                        text.append(votes);
                    }
                    text.append("\nAlternatives evaluated: ").append(result.evaluated());
                    text.append("\nBurn tries up to three changes using values from its training data. A lower category describes the model’s prediction for this example.");
                    output.setText(text.toString());
                    output.setCaretPosition(0);
                } catch (ExecutionException ex) { output.setText("Search failed. Try again."); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); output.setText("Search interrupted."); }
            }
        };
        worker.execute();
    }
}
