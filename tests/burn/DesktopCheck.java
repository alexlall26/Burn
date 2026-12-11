package burn;

import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;

public final class DesktopCheck {
    static Component named(Container parent,String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container container) {
                Component found = named(container,name);
                if (found != null) return found;
            }
        }
        return null;
    }

    static void enter(Container panel, FeatureSchema schema, String field, Object raw) {
        var editor = named(panel,field);
        if (editor instanceof JSlider slider) {
            double value = Double.parseDouble(raw.toString());
            int step = schema.getDefinition(field).type()==FeatureSchema.Type.DECIMAL ? 10 : 1;
            int target = (int)Math.round(value*step);
            if (target == slider.getMinimum()) {
                slider.getActionMap().get("minScroll").actionPerformed(new java.awt.event.ActionEvent(slider,0,"Home"));
            } else slider.setValue(target);
        } else if (editor instanceof JToggleButton toggle) {
            if (toggle.isSelected()!=raw.toString().equals("Yes")) toggle.doClick(0);
        } else if (editor instanceof JTextField text) text.setText(raw.toString());
        else ((JComboBox<?>)editor).setSelectedItem(raw);
    }

    private static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }

    static <T> T onScreen(Callable<T> call) throws Exception {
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
            for (var group : Map.of("Background","0/4","Work","0/8","Mental well-being","0/8","Daily habits","0/12").entrySet())
                require(((JLabel)named(view,group.getKey()+" progress")).getText().equals(group.getValue()),group.getKey()+" starts at zero");
            for (String field : model.trainingReferences().schema().getPredictionFeatures()) {
                if (named(view,field) instanceof JSlider slider) {
                    require(slider.getValue()==slider.getMinimum(),"initial position: "+field);
                    require(((JLabel)named(view,field+" value")).getText().equals("Not selected"),"unanswered: "+field);
                }
            }
            ((JButton)named(view,"Predict")).doClick(0);
            require(((JLabel)named(view,"Age error")).getText().equals("Required"),"untouched age is required");
            enter(view,model.trainingReferences().schema(),"Age",18);
            require(((JLabel)named(view,"Age value")).getText().equals("18"),"deliberate minimum");
            for (String field : properties.stringPropertyNames()) {
                enter(view,model.trainingReferences().schema(),field,properties.getProperty(field));
            }
            for (String section : java.util.List.of("Background","Work","Mental well-being","Daily habits"))
                require(((JLabel)named(view,section+" progress")).getText().endsWith(" complete"),section+" completion");
            var income = (JTextField)named(view,"Monthly_Income_USD");
            income.setText("invalid");
            require(((JLabel)named(view,"Work progress")).getText().equals("7/8"),"invalid income clears completion");
            income.setText(properties.getProperty("Monthly_Income_USD"));
            ((JButton)named(view,"Predict")).doClick(0);
            return view;
        });
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while (onScreen(() -> panel.currentSession().isEmpty()) && System.nanoTime()<deadline) Thread.sleep(15);
        onScreen(() -> { tabs.setSelectedIndex(1); return null; });
        var cards = onScreen(() -> (JPanel)named(tabs,"Profile cards"));
        waitForCards(cards,3);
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
            tabs.setSelectedIndex(0);
            require(((JLabel)named(panel,"Result")).getText().equals("High burnout risk"),"displayed risk");
            for (var entry : Map.of("LOW","0%","MODERATE","6%","HIGH","94%").entrySet())
                require(((JProgressBar)named(panel,entry.getKey())).getString().equals(entry.getValue()),"displayed votes");
            var saved = panel.currentSession().orElseThrow();
            ((JButton)named(panel,"Predict")).doClick(0);
            ((JComboBox<?>)named(panel,"Gender")).setSelectedIndex(-1);
            ((JComboBox<?>)named(panel,"Remote_Work")).setSelectedIndex(-1);
            ((JButton)named(panel,"Predict")).doClick(0);
            require(panel.currentSession().isEmpty(),"invalidated session");
            require(!tabs.isEnabledAt(2) && planResult.getText().isEmpty(),"old plan cleared");
            require(!tabs.isEnabledAt(1) && cards.getComponentCount()==0,"old comparison cleared");
            require(((JLabel)named(panel,"Gender error")).getText().equals("Required"),"age error");
            require(!((JLabel)named(panel,"Remote_Work error")).getText().isBlank(),"sleep error");
            return saved;
        });
        require(new ProfileMatcher(model).findBetterProfiles(session,3).matches().size()==3,"production comparison");
        require(onScreen(() -> panel.currentSession().isEmpty()),"superseded prediction");
        checkFixture(model,session);
        System.out.println("PASS: 32 Swing inputs, High (0/6/94), simultaneous errors, baseline invalidation, production matches and fixture J.");
    }

    private static void waitForCards(JPanel cards,int count) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (onScreen(cards::getComponentCount) != count) {
            require(System.nanoTime() < deadline,"profile card count");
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
                return (JPanel)named(panel,"Profile cards");
            });
            waitForCards(view,count);
            onScreen(() -> {
                require("Profile 8".equals(view.getComponent(0).getName()) && "Profile 12".equals(view.getComponent(1).getName()),"displayed order");
                if (count==3) require("Profile 25".equals(view.getComponent(2).getName()),"third match");
                return null;
            });
        }
        var low = new PredictionSession(input,model.modelVersion(),new RandomForestPredictor.Prediction(BurnoutLabel.LOW,Map.of()));
        require(matcher.findBetterProfiles(low,3).status()==ProfileMatcher.Status.NO_LOWER_CATEGORY,"low baseline");
    }
}
