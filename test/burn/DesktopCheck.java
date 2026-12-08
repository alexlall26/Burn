package burn;

import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;

public final class DesktopCheck {
    private static Component named(Container parent,String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container container) {
                Component found = named(container,name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static <T> T onScreen(Callable<T> call) throws Exception {
        var task = new FutureTask<>(call);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    public static void main(String[] args) throws Exception {
        var model = new ModelRepository().load(Path.of(args[0]));
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("examples/profile.properties"))) { properties.load(reader); }
        var tabs = onScreen(() -> BurnApp.createTabs(model));
        var panel = onScreen(() -> {
            require(!tabs.isEnabledAt(1) && !tabs.isEnabledAt(2),"dependent tabs disabled at startup");
            var view = (PredictionPanel)tabs.getComponentAt(0);
            for (String field : properties.stringPropertyNames()) {
                Component input = named(view,field);
                if (input instanceof JTextField text) text.setText(properties.getProperty(field));
                else ((JComboBox<?>)input).setSelectedItem(properties.getProperty(field));
            }
            ((JButton)named(view,"Predict")).doClick(0);
            return view;
        });
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while (onScreen(() -> panel.currentSession().isEmpty()) && System.nanoTime()<deadline) Thread.sleep(15);
        onScreen(() -> { tabs.setSelectedIndex(1); return null; });
        var table = onScreen(() -> (JTable)named(tabs,"Comparison table"));
        waitForColumns(table,5);
        onScreen(() -> {
            tabs.setSelectedIndex(2);
            ((JButton)named(tabs,"Find plan")).doClick(0);
            return null;
        });
        var planResult = (JTextArea)onScreen(() -> named(tabs,"Plan result"));
        long planDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (onScreen(planResult::getText).startsWith("Checking")) {
            require(System.nanoTime() < planDeadline,"plan completion");
            Thread.sleep(15);
        }
        String planText = onScreen(planResult::getText);
        System.out.println(planText);
        require(planText.startsWith("No lower category found") && planText.contains("Alternatives evaluated: 1788"),"full search for example profile");
        var session = onScreen(() -> {
            require(table.getValueAt(0,1).equals("HIGH (predicted)"),"user risk");
            require(table.getValueAt(0,2).toString().endsWith("(recorded)"),"reference risk");
            tabs.setSelectedIndex(0);
            require(((JLabel)named(panel,"Result")).getText().equals("High"),"displayed risk");
            for (var entry : Map.of("LOW","0%","MODERATE","6%","HIGH","94%").entrySet())
                require(((JProgressBar)named(panel,entry.getKey())).getString().equals(entry.getValue()),"displayed votes");
            var saved = panel.currentSession().orElseThrow();
            ((JButton)named(panel,"Predict")).doClick(0);
            ((JTextField)named(panel,"Age")).setText("");
            ((JTextField)named(panel,"Sleep_Hours")).setText("3.9");
            ((JButton)named(panel,"Predict")).doClick(0);
            require(panel.currentSession().isEmpty(),"invalidated session");
            require(!tabs.isEnabledAt(2) && planResult.getText().isEmpty(),"old plan cleared");
            require(!tabs.isEnabledAt(1) && table.getColumnCount()==0,"old comparison cleared");
            require(((JLabel)named(panel,"Age error")).getText().equals("Required"),"age error");
            require(!((JLabel)named(panel,"Sleep_Hours error")).getText().isBlank(),"sleep error");
            return saved;
        });
        require(new ProfileMatcher(model).findBetterProfiles(session,3).matches().size()==3,"production comparison");
        require(onScreen(() -> panel.currentSession().isEmpty()),"superseded prediction");
        checkFixture(model,session);
        System.out.println("PASS: 32 Swing inputs, High (0/6/94), simultaneous errors, baseline invalidation, production matches and fixture J.");
    }

    private static void waitForColumns(JTable table,int count) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (onScreen(table::getColumnCount) != count) {
            require(System.nanoTime() < deadline,"comparison table column count");
            Thread.sleep(15);
        }
    }

    private static void checkFixture(ModelBundle model,PredictionSession source) throws Exception {
        var schema = model.trainingReferences().schema();
        var input = new HashMap<>(source.input());
        input.put("Age",30);
        var high = new PredictionSession(input,model.modelVersion(),source.result());
        var stats = new HashMap<>(model.referenceStatistics());
        stats.put("Age",new ModelBundle.NumericSummary(20,25,30,35,40));
        stats.put("Work_Life_Balance",new ModelBundle.NumericSummary(5,5,5,5,5));
        var rows = new ArrayList<DataRow>();
        for (int id : new int[]{50,30,25,3,5,12,8}) {
            var raw = new HashMap<>(input);
            raw.put("Age",id==50 ? 38 : List.of(12,25,30).contains(id) ? 34 : 30);
            if (id==5) raw.remove("Sleep_Hours");
            if (id!=25) raw.put("AI_Wellness_Recommendation",id==50 || id==5 ? "Improve Sleep" :
                    id==30 ? "Take Regular Breaks" : id==3 ? "Reduce Workload" : "Practice Mindfulness");
            var risk = id==3 ? BurnoutLabel.HIGH : id==12 || id==30 ? BurnoutLabel.MODERATE : BurnoutLabel.LOW;
            rows.add(new DataRow(id,risk,raw));
        }
        var matcher = new ProfileMatcher(model.modelVersion(),new Dataset(rows,schema),stats);
        var result = matcher.findBetterProfiles(high,3);
        require(result.matches().stream().map(m -> m.row().personId()).toList().equals(List.of(8,12,25)),"rank order");
        require(result.matches().get(0).distance()==0,"exact match");
        for (var match : result.matches().subList(1,3)) require(Math.abs(match.distance()-.2/13)<1e-9,"distance");
        require(result.excludedCount()==1 && result.recommendations().equals(Map.of("Practice Mindfulness",2)),"counts");
        for (int count : new int[]{3,2}) {
            var selected = count==3 ? rows : rows.stream().filter(r -> r.personId()==8 || r.personId()==12).toList();
            var view = onScreen(() -> {
                var panel = new ComparisonPanel(new ProfileMatcher(model.modelVersion(),new Dataset(selected,schema),stats),schema);
                panel.setSession(high);
                panel.showMatches();
                return (JTable)named(panel,"Comparison table");
            });
            waitForColumns(view,count+2);
            onScreen(() -> {
                require("Profile 8".equals(view.getColumnName(2)) && "Profile 12".equals(view.getColumnName(3)),"displayed order");
                if (count==3) require("Profile 25".equals(view.getColumnName(4)),"third match");
                return null;
            });
        }
        var low = new PredictionSession(input,model.modelVersion(),new RandomForestPredictor.Prediction(BurnoutLabel.LOW,Map.of()));
        require(matcher.findBetterProfiles(low,3).status()==ProfileMatcher.Status.NO_LOWER_CATEGORY,"low baseline");
    }
}
