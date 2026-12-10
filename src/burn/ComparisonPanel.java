package burn;

import java.awt.*;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

final class ComparisonPanel extends JPanel {
    private final ProfileMatcher matcher;
    private final FeatureSchema schema;
    private final JTable table = new JTable();
    private final JLabel status = new JLabel();
    private final JLabel recommendations = new JLabel();
    private PredictionSession session;
    private SwingWorker<ProfileMatcher.Result,Void> worker;
    private boolean displayed;

    ComparisonPanel(ProfileMatcher matcher, FeatureSchema schema) {
        super(new BorderLayout(10,12));
        this.matcher = matcher;
        this.schema = schema;
        setBorder(BorderFactory.createEmptyBorder(18,20,16,20));
        var header = new JPanel(new GridLayout(0,1,0,6));
        var title = BurnStyle.title("Compare profiles");
        header.add(title);
        header.add(status);
        add(header,BorderLayout.NORTH);
        table.setName("Comparison table");
        table.setRowHeight(29);
        table.setShowVerticalLines(false);
        table.setGridColor(BurnStyle.LINE);
        table.setSelectionBackground(BurnStyle.TINT);
        table.setSelectionForeground(BurnStyle.INK);
        table.getTableHeader().setFont(table.getFont().deriveFont(Font.BOLD));
        table.setDefaultRenderer(Object.class,new javax.swing.table.DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t,Object value,boolean selected,
                    boolean focus,int row,int column) {
                super.getTableCellRendererComponent(t,value,selected,focus,row,column);
                setBorder(BurnStyle.padding(0,8));
                if (!selected) setBackground(column==1 ? BurnStyle.TINT : row%2==0 ? Color.WHITE : BurnStyle.CANVAS);
                setFont(t.getFont().deriveFont(row==0 ? Font.BOLD : Font.PLAIN));
                setToolTipText(getText());
                return this;
            }
        });
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        add(new JScrollPane(table));
        BurnStyle.card(recommendations);
        add(recommendations,BorderLayout.SOUTH);
        setSession(null);
    }

    void setSession(PredictionSession next) {
        if (worker != null) worker.cancel(true);
        worker = null;
        displayed = false;
        session = next;
        table.setModel(new DefaultTableModel());
        recommendations.setText("");
        status.setText(next == null ? "Submit a prediction to compare profiles." : "Ready to compare.");
    }

    void showMatches() {
        if (session == null || worker != null || displayed) return;
        var submitted = session;
        status.setText("Finding similar profiles with lower recorded risk…");
        worker = new SwingWorker<>() {
            protected ProfileMatcher.Result doInBackground() { return matcher.findBetterProfiles(submitted,3); }
            protected void done() {
                if (worker != this || submitted != session) return;
                worker = null;
                try {
                    render(get());
                    displayed = true;
                } catch (ExecutionException ex) {
                    status.setText("Comparison failed. Reopen the tab to retry.");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText("Comparison interrupted.");
                }
            }
        };
        worker.execute();
    }

    private void render(ProfileMatcher.Result result) {
        String message = switch (result.status()) {
            case SUCCESS -> "Showing " + result.matches().size() + " closest lower-risk profile(s).";
            case NO_LOWER_CATEGORY -> "Your prediction is Low. There is no lower risk category.";
            case NO_ELIGIBLE_MATCHES -> "No eligible lower-risk profiles were found.";
            case EMPTY_REFERENCES -> "The model has no training profiles to compare.";
            case INVALID_SESSION -> "Submit a new prediction to compare this profile.";
        };
        if (result.status() == ProfileMatcher.Status.SUCCESS || result.status() == ProfileMatcher.Status.NO_ELIGIBLE_MATCHES)
            message += " Incomplete lower-risk profiles excluded: " + result.excludedCount() + ".";
        status.setText(message);
        if (result.matches().isEmpty()) return;
        var data = new DefaultTableModel() {
            @Override public boolean isCellEditable(int row,int column) { return false; }
        };
        data.addColumn("Factor");
        data.addColumn("Your profile");
        var matches = result.matches();
        for (var match : matches) data.addColumn("Profile " + match.row().personId());
        addRow(data,matches,"Burnout risk",session.result().label() + " (predicted)",m -> m.row().observedLabel() + " (recorded)");
        addRow(data,matches,"Distance (closer to 0 = more similar)","—",m -> String.format(Locale.ROOT,"%.5f",m.distance()));
        addRow(data,matches,"Recorded recommendation","—",m -> m.row().rawValues().get("AI_Wellness_Recommendation"));
        for (String field : schema.getMatchingFeatures()) addField(data,matches,field);
        for (String field : schema.getPredictionFeatures())
            if (!schema.getDefinition(field).matching()) addField(data,matches,field);
        for (String field : List.of("Burnout_Score","Absenteeism_Days","Mental_Health_Status")) addField(data,matches,field);
        table.setModel(data);
        table.getColumnModel().getColumn(0).setPreferredWidth(230);
        String counts = new TreeMap<>(result.recommendations()).entrySet().stream()
                .map(entry -> entry.getKey() + " (" + entry.getValue() + ")").collect(Collectors.joining(", "));
        recommendations.setText("Recorded recommendations among matches: " + (counts.isEmpty() ? "None recorded" : counts));
    }

    private void addField(DefaultTableModel data,List<ProfileMatcher.Match> matches,String field) {
        addRow(data,matches,field.replace('_',' '),session.input().getOrDefault(field,"—"),m -> m.row().rawValues().get(field));
    }

    private static void addRow(DefaultTableModel data,List<ProfileMatcher.Match> matches,String label,
                               Object user,Function<ProfileMatcher.Match,Object> value) {
        Object[] row = new Object[matches.size()+2];
        row[0] = label;
        row[1] = user;
        for (int i=0;i<matches.size();i++) {
            Object recorded = value.apply(matches.get(i));
            row[i+2] = recorded == null ? "Unrecorded" : recorded;
        }
        data.addRow(row);
    }
}
