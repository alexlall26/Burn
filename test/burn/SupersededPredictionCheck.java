package burn;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;
import static burn.DesktopCheck.named;
import static burn.DesktopCheck.onScreen;

/** Assignment 3 ST-04: hold A pending until B has rendered; then complete A. */
public final class SupersededPredictionCheck {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static ModelBundle fixture(FeatureSchema schema, Map<String,Object> base) throws Exception {
        var rows = new ArrayList<DataRow>();
        String[] remote = {"Yes","No","No","Hybrid"};
        var labels = List.of(BurnoutLabel.HIGH,BurnoutLabel.MODERATE,BurnoutLabel.LOW,BurnoutLabel.LOW,BurnoutLabel.HIGH);
        for (int i=0; i<5; i++) {
            var raw = new HashMap<>(base);
            if (i<4) {
                raw.put("Sleep_Hours",4.0 + 2*i);
                raw.put("Remote_Work",remote[i]);
            } else {
                raw.remove("Sleep_Hours");
                raw.remove("Remote_Work");
            }
            raw.put("Person_ID",i+1);
            raw.put("Burnout_Risk",List.of("High","Moderate","Low","Low","High").get(i));
            rows.add(new DataRow(i+1,labels.get(i),raw));
        }
        var training = new Dataset(rows,schema);
        var encoder = new FeaturePreprocessor().fitPreprocessor(training,schema);
        var trees = new ArrayList<DecisionTree>();
        for (int i=0; i<100; i++) {
            DecisionTree.TreeNode node = new DecisionTree.LeafNode(BurnoutLabel.HIGH);
            if (i<60) {
                var work = new DecisionTree.SplitNode(encoder.columns().indexOf("Remote_Work=No"),0.5,
                        new DecisionTree.LeafNode(BurnoutLabel.LOW), new DecisionTree.LeafNode(BurnoutLabel.MODERATE));
                node = new DecisionTree.SplitNode(encoder.columns().indexOf("Sleep_Hours"),6,node,work);
            }
            trees.add(new DecisionTree(node));
        }
        var model = new ModelBundle(UUID.nameUUIDFromBytes("test-v1".getBytes(StandardCharsets.UTF_8)),
                encoder,new RandomForestPredictor(trees),training,8,10);
        var file = Files.createTempFile("st04-", ".burn");
        try {
            var repository = new ModelRepository();
            repository.save(file,model);
            return repository.load(file);
        } finally { Files.deleteIfExists(file); }
    }

    private static void submit(PredictionPanel panel, double sleep, String work) {
        ((JTextField)named(panel,"Sleep_Hours")).setText(Double.toString(sleep));
        ((JComboBox<?>)named(panel,"Remote_Work")).setSelectedItem(work);
        ((JButton)named(panel,"Predict")).doClick(0);
    }

    private static void waitFor(CountDownLatch signal, String phase) throws InterruptedException {
        require(signal.await(10,TimeUnit.SECONDS),"Timed out waiting for "+phase);
    }

    public static void main(String[] args) throws Exception {
        var schema = new FeatureSchema();
        var props = new Properties();
        try (var in = Files.newBufferedReader(Path.of("examples/profile.properties"))) { props.load(in); }
        var base = new HashMap<String,Object>();
        for (String f : schema.getPredictionFeatures()) base.put(f,schema.getDefinition(f).parse(props.getProperty(f)));
        var model = fixture(schema,base);
        var workers = new ArrayList<SwingWorker<PredictionSession,Void>>();
        var doneA = new CountDownLatch(1);
        var doneB = new CountDownLatch(1);
        var published = new ArrayList<PredictionSession>();
        var panel = onScreen(() -> {
            var view = new PredictionPanel(model, worker -> {
                boolean first = workers.isEmpty();
                workers.add(worker);
                worker.addPropertyChangeListener(e -> {
                    if ("state".equals(e.getPropertyName()) && e.getNewValue()==SwingWorker.StateValue.DONE)
                        (first ? doneA : doneB).countDown();
                });
                if (!first) worker.execute();
            });
            view.addPropertyChangeListener("predictionSession",e -> {
                require(SwingUtilities.isEventDispatchThread(),"session published outside EDT");
                if (e.getNewValue()!=null) published.add((PredictionSession)e.getNewValue());
            });
            for (String f : schema.getPredictionFeatures()) {
                var editor = named(view,f);
                if (editor instanceof JTextField text) text.setText(base.get(f).toString());
                else ((JComboBox<?>)editor).setSelectedItem(base.get(f));
            }
            submit(view,5.0,"Yes");
            submit(view,8.0,"Hybrid");
            return view;
        });
        waitFor(doneB,"B to render");
        var b = onScreen(() -> {
            require(workers.size()==2 && !workers.get(0).isDone(),"A must still be pending");
            var displayed = panel.currentSession().orElseThrow();
            require(displayed==workers.get(1).get(),"B session identity");
            checkDisplay(panel,displayed,base,model);
            workers.get(0).execute();
            return displayed;
        });
        waitFor(doneA,"A's completion callback");
        onScreen(() -> {
            var a = workers.get(0).get();
            require(a.input().get("Sleep_Hours").equals(5.0) && a.input().get("Remote_Work").equals("Yes")
                    && a.result().label()==BurnoutLabel.HIGH && a.result().voteFractions().get(BurnoutLabel.HIGH)==1.0,"A oracle");
            require(panel.currentSession().orElseThrow()==b && published.equals(List.of(b)),"stale session published");
            checkDisplay(panel,b,base,model);
            return null;
        });
        System.out.println("PASS ST-04: B rendered Low (60/0/40); A finished High (0/0/100) afterward. Only B was published on the EDT; its complete input, votes and visible label were preserved.");
    }

    private static void checkDisplay(PredictionPanel panel, PredictionSession session, Map<String,Object> base, ModelBundle model) {
        var expected = new HashMap<>(base);
        expected.put("Sleep_Hours",8.0);
        expected.put("Remote_Work","Hybrid");
        require(session.input().equals(expected) && session.modelVersion().equals(model.modelVersion()),"full B snapshot");
        require(session.result().label()==BurnoutLabel.LOW && ((JLabel)named(panel,"Result")).getText().equals("Low"),"displayed B label");
        for (var vote : Map.of("LOW","60%","MODERATE","0%","HIGH","40%").entrySet())
            require(((JProgressBar)named(panel,vote.getKey())).getString().equals(vote.getValue()),"displayed B votes");
    }
}
