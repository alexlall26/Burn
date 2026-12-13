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
    private final JPanel cards = new JPanel();
    private final java.util.Map<Integer,String> aliases = new java.util.HashMap<>();
    private final JLabel status = new JLabel();
    private final JTextArea recommendations = new JTextArea();
    private final JPanel adviceCard = new JPanel(new BorderLayout(0,5));
    private PredictionSession session;
    private SwingWorker<ProfileMatcher.Result,Void> worker;
    private boolean displayed;

    ComparisonPanel(ProfileMatcher matcher, FeatureSchema schema) {
        super(new BorderLayout(10,12));
        this.matcher = matcher;
        this.schema = schema;
        setBorder(BorderFactory.createEmptyBorder(18,20,16,20));
        var header = new JPanel(new GridLayout(0,1,0,6));
        var title = BurnStyle.mascot(BurnStyle.title("Compare profiles"),"compare");
        header.add(title);
        header.add(status);
        add(header,BorderLayout.NORTH);
        cards.setLayout(new BoxLayout(cards,BoxLayout.Y_AXIS));
        cards.setName("Profile cards");
        var scroll = new JScrollPane(cards);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        add(scroll);
        recommendations.setEditable(false);
        recommendations.setLineWrap(true);
        recommendations.setWrapStyleWord(true);
        BurnStyle.card(adviceCard);
        recommendations.setOpaque(false);
        var heading = BurnStyle.accent("Recommendations recorded for these matches");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        adviceCard.add(heading,BorderLayout.NORTH);
        adviceCard.add(recommendations);
        add(adviceCard,BorderLayout.SOUTH);
        setSession(null);
    }

    void setSession(PredictionSession next) {
        if (worker != null) worker.cancel(true);
        worker = null;
        displayed = false;
        session = next;
        cards.removeAll();
        cards.revalidate();
        cards.repaint();
        adviceCard.setVisible(false);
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
        for (var match : result.matches()) {
            var row = match.row();
            String alias = aliases.computeIfAbsent(row.personId(),id -> {
                var names = List.of("Avery","Jordan","Morgan","Riley","Casey","Taylor","Quinn","Reese","Drew","Blair","Cameron","Rowan");
                var random = new java.util.Random(id);
                return names.get(random.nextInt(names.size())) + " " + (char)('A'+random.nextInt(26)) + ".";
            });
            var card = new JPanel(new BorderLayout(10,8));
            card.setName("Profile "+row.personId());
            BurnStyle.card(card);
            var header = new JPanel(new BorderLayout());
            header.setOpaque(false);
            header.add(BurnStyle.title(alias));
            header.add(new JLabel("Fictional name   ·   Profile "+row.personId()),BorderLayout.EAST);
            card.add(header,BorderLayout.NORTH);
            var detail = new JPanel(new GridLayout(0,1,0,5));
            detail.setOpaque(false);
            var risk = BurnStyle.labelValue("Your predicted risk:",session.result().label().toString());
            risk.add(Box.createHorizontalStrut(16));
            risk.add(BurnStyle.labelValue("Recorded risk:",row.observedLabel().toString()));
            detail.add(risk);
            detail.add(BurnStyle.labelValue("Match distance:",String.format(Locale.ROOT,"%.5f (closer to zero is more similar)",match.distance())));
            Object advice = row.rawValues().get("AI_Wellness_Recommendation");
            detail.add(BurnStyle.labelValue("Recorded recommendation:",advice==null ? "None recorded" : advice.toString()));
            card.add(detail);
            var expand = new JToggleButton("Compare profile details");
            var extra = new JPanel(new BorderLayout());
            extra.setOpaque(false);
            extra.add(expand,BorderLayout.NORTH);
            var values = new JPanel(new GridLayout(0,3,8,2));
            for (JLabel columnHeading : List.of(BurnStyle.accent("Factor"), new JLabel("Your profile"), new JLabel(alias))) {
                columnHeading.setFont(columnHeading.getFont().deriveFont(Font.BOLD));
                values.add(columnHeading);
            }
            var fields = new java.util.ArrayList<>(schema.getPredictionFeatures());
            fields.addAll(List.of("Burnout_Score","Absenteeism_Days","Mental_Health_Status"));
            for (String field : fields) {
                values.add(BurnStyle.accent(field.replace('_',' ')));
                values.add(new JLabel(session.input().containsKey(field) ? session.input().get(field).toString() : "—"));
                values.add(new JLabel(java.util.Objects.toString(row.rawValues().get(field),"Unrecorded")));
            }
            values.setVisible(false);
            expand.addActionListener(e -> { values.setVisible(expand.isSelected()); cards.revalidate(); });
            extra.add(values);
            card.add(extra,BorderLayout.SOUTH);
            cards.add(card);
        }
        var ordered = new java.util.ArrayList<>(result.recommendations().entrySet());
        ordered.sort(java.util.Map.Entry.<String,Integer>comparingByValue().reversed().thenComparing(java.util.Map.Entry.comparingByKey()));
        var lines = new StringBuilder();
        for (int i=0;i<ordered.size();i++) {
            var rec = ordered.get(i);
            if (i>0) lines.append("\n");
            lines.append(i+1).append(". ").append(rec.getKey()).append(" — ")
                    .append(rec.getValue()).append(" of ").append(result.matches().size()).append(" profiles");
        }
        if (ordered.isEmpty()) lines.append("None recorded.");
        recommendations.setText(lines.toString());
        adviceCard.setVisible(true);
        cards.revalidate();
        cards.repaint();
    }
}
