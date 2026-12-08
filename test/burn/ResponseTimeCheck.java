package burn;

import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.*;

import static burn.DesktopCheck.named;
import static burn.DesktopCheck.onScreen;

/** AT-02. Load the model and select inputs before starting any submission timer. */
public final class ResponseTimeCheck {
    private record Profile(int id, Map<String,Object> input, BurnoutLabel expected) {}
    private record Work(String operation, Profile profile, Map<String,PlanSearchService.Limit> limits) {}
    private record Measurement(double seconds, String status, boolean passed) {}
    private final ModelBundle model;
    private final FeatureSchema schema;
    private final JTabbedPane tabs;
    private final JFrame frame;
    private final PredictionPanel prediction;
    private final JTable comparison;
    private final JTextArea plan;
    private final JButton predict, find;

    private ResponseTimeCheck(ModelBundle model) {
        this.model = model;
        schema = model.trainingReferences().schema();
        tabs = BurnApp.createTabs(model);
        prediction = (PredictionPanel)tabs.getComponentAt(0);
        comparison = (JTable)named(tabs,"Comparison table");
        plan = (JTextArea)named(tabs,"Plan result");
        predict = (JButton)named(prediction,"Predict");
        find = (JButton)named(tabs,"Find plan");
        if (GraphicsEnvironment.isHeadless()) frame = null;
        else {
            frame = new JFrame("Burn response-time check");
            frame.setContentPane(tabs);
            frame.setSize(960,680);
            frame.setVisible(true);
        }
    }

    private Map<String,PlanSearchService.Limit> limits(Profile p, int group) {
        var result = new LinkedHashMap<String,PlanSearchService.Limit>();
        int i=0;
        for (String field : schema.getEditableFeatures()) {
            var def = schema.getDefinition(field);
            double min = def.min(), max = def.max();
            if (group == 2) {
                double margin = (max-min)/4, base = ((Number)p.input.get(field)).doubleValue();
                min = Math.max(min,base-margin);
                max = Math.min(max,base+margin);
                if (def.type()==FeatureSchema.Type.INTEGER) {
                    min = Math.ceil(min);
                    max = Math.floor(max);
                }
            }
            result.put(field,new PlanSearchService.Limit(group==1 && i%2==0,min,max));
            i++;
        }
        return result;
    }

    private List<Work> workload(Path csv) throws Exception {
        var predictRuns = new ArrayList<Work>();
        var compareRuns = new ArrayList<Work>();
        var planRuns = new ArrayList<Work>();
        var features = schema.getPredictionFeatures();
        if (csv == null) {
            var props = new Properties();
            try (var reader = Files.newBufferedReader(Path.of("examples/profile.properties"))) { props.load(reader); }
            var input = new TreeMap<String,Object>();
            for (String f : features) input.put(f,schema.getDefinition(f).parse(props.getProperty(f)));
            var p = new Profile(0,input,BurnoutLabel.HIGH);
            for (int i=0;i<30;i++) {
                predictRuns.add(new Work("Prediction",p,Map.of()));
                compareRuns.add(new Work("Comparison",p,Map.of()));
                planRuns.add(new Work("Planning",p,limits(p,0)));
            }
        } else {
            var load = new DatasetRepository().loadDataset(csv,schema);
            var data = load.dataset().orElseThrow(() -> new IllegalArgumentException(load.report().errors().toString()));
            var split = new DataPartitioner().splitDataset(data,.20,42);
            if (!split.train().rows().equals(model.trainingReferences().rows()) || split.test().countRows()!=model.evaluated)
                throw new IllegalArgumentException("CSV partition does not match the approved model.");
            var rows = new ArrayList<>(split.test().rows());
            rows.sort(Comparator.comparingInt(DataRow::personId));
            var unique = new HashSet<Map<String,Object>>();
            var search = new PlanSearchService(model);
            for (var row : rows) {
                if (!row.rawValues().keySet().containsAll(features)) continue;
                var input = new TreeMap<String,Object>();
                for (String f : features) input.put(f,row.rawValues().get(f));
                var result = model.predict(input);
                var p = new Profile(row.personId(),input,result.label());
                if (predictRuns.size()<30 && unique.add(input)) predictRuns.add(new Work("Prediction",p,Map.of()));
                if (result.label()!=BurnoutLabel.LOW) {
                    if (compareRuns.size()<30) compareRuns.add(new Work("Comparison",p,Map.of()));
                    if (planRuns.size()<30) {
                        var constraints = limits(p,planRuns.size()/10);
                        // Select only cases with a nonempty grid, using the production generator.
                        var session = new PredictionSession(input,model.modelVersion(),result);
                        var probe = search.search(session,constraints,() -> true);
                        if (probe.message().startsWith("Search cancelled")) planRuns.add(new Work("Planning",p,constraints));
                    }
                }
                if (predictRuns.size()==30 && compareRuns.size()==30 && planRuns.size()==30) break;
            }
        }
        if (predictRuns.size()!=30 || compareRuns.size()!=30 || planRuns.size()!=30)
            throw new IllegalArgumentException("Fewer than 30 eligible profiles for a workflow.");
        predictRuns.addAll(compareRuns);
        predictRuns.addAll(planRuns);
        return predictRuns;
    }

    private void fill(Profile profile) {
        tabs.setSelectedIndex(0);
        profile.input.forEach((field,value) -> {
            var editor = named(prediction,field);
            if (editor instanceof JTextField text) text.setText(value.toString());
            else ((JComboBox<?>)editor).setSelectedItem(value);
        });
    }

    // Each poll runs after preceding Swing completion callbacks on the event thread.
    private long measure(Runnable submit, BooleanSupplier ready) throws Exception {
        long start = onScreen(() -> { long t = System.nanoTime(); submit.run(); return t; });
        while (System.nanoTime()-start < TimeUnit.SECONDS.toNanos(60)) {
            long finish = onScreen(() -> {
                if (!ready.getAsBoolean()) return 0L;
                if (frame!=null) {
                    tabs.paintImmediately(0,0,tabs.getWidth(),tabs.getHeight());
                    Toolkit.getDefaultToolkit().sync();
                }
                return System.nanoTime();
            });
            if (finish!=0) return finish-start;
            Thread.sleep(2);
        }
        throw new IllegalStateException("No completed Swing result within 60 seconds");
    }

    private long predict(Profile p) throws Exception {
        return measure(() -> predict.doClick(0),() -> prediction.currentSession().isPresent()
                && prediction.currentSession().get().result().label()==p.expected
                && ((JLabel)named(prediction,"Result")).getText().equalsIgnoreCase(p.expected.name()));
    }

    private Measurement run(Work work,boolean rehearsal) throws Exception {
        onScreen(() -> { fill(work.profile); return null; });
        long elapsed = predict(work.profile);
        String status = work.profile.expected.name();
        boolean valid = true;
        if (work.operation.equals("Comparison")) {
            elapsed = measure(() -> tabs.setSelectedIndex(1),() -> comparison.getColumnCount()>=3 && comparison.getRowCount()>0);
            status = "matches=" + onScreen(() -> comparison.getColumnCount()-2);
        } else if (work.operation.equals("Planning")) {
            onScreen(() -> {
                tabs.setSelectedIndex(2);
                work.limits.forEach((f,limit) -> {
                    if (limit.locked()) ((JCheckBox)named(tabs,f+" lock")).doClick(0);
                    else {
                        ((JTextField)named(tabs,f+" minimum")).setText(Double.toString(limit.min()));
                        ((JTextField)named(tabs,f+" maximum")).setText(Double.toString(limit.max()));
                    }
                });
                return null;
            });
            elapsed = measure(() -> find.doClick(0),() -> !plan.getText().isBlank() && find.isEnabled());
            String result = onScreen(plan::getText);
            String count = result.lines().filter(line -> line.startsWith("Alternatives evaluated: ")).findFirst().orElse("");
            valid = (result.startsWith("Plan found") || result.startsWith("No lower category found")) &&
                    count.matches("Alternatives evaluated: [1-9][0-9]*");
            if (rehearsal) valid &= count.equals("Alternatives evaluated: 1788");
            status = result.lines().findFirst().orElse("Empty result")+" "+count;
        }
        long limit = TimeUnit.SECONDS.toNanos(work.operation.equals("Prediction") ? 3 : 10);
        return new Measurement(elapsed/1e9,status,valid && elapsed<=limit);
    }

    private static void log(PrintWriter report,String line) {
        System.out.println(line);
        report.println(line);
        report.flush();
        if (report.checkError()) throw new IllegalStateException("Could not write timing report");
    }

    public static void main(String[] args) throws Exception {
        boolean rehearsal = args.length>1 && args[1].equals("--example");
        Path csv = null;
        if (!rehearsal) {
            if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("The formal run needs a visible Swing desktop.");
            if (args.length>1) csv = Path.of(args[1]);
            else csv = onScreen(() -> {
                var picker = new JFileChooser(".");
                picker.setDialogTitle("Select the original 40-column Burn dataset CSV");
                if (picker.showOpenDialog(null)!=JFileChooser.APPROVE_OPTION) throw new IllegalStateException("No dataset selected");
                return picker.getSelectedFile().toPath();
            });
        }
        var model = new ModelRepository().load(Path.of(args.length==0 ? "Burn.burn" : args[0]));
        var check = onScreen(() -> new ResponseTimeCheck(model));
        Path reportPath = Files.createTempFile(Path.of("."),"burn-timing-",".txt");
        try (var report = new PrintWriter(Files.newBufferedWriter(reportPath))) {
            log(report,(rehearsal ? "Example rehearsal" : "AT-02 held-out workload")+" | "+reportPath.toAbsolutePath());
            log(report,System.getProperty("os.name")+" "+System.getProperty("os.arch")+" | Java "+System.getProperty("java.version")
                    +" | CPU "+System.getenv().getOrDefault("PROCESSOR_IDENTIFIER","unspecified")+" | logical CPUs "+Runtime.getRuntime().availableProcessors()
                    +" | model "+model.modelVersion()+" | trees "+model.forest.trees().size()+" | train "+model.trainingReferences().countRows()
                    +" | held-out "+model.evaluated+" | visible window "+(check.frame!=null));
            try {
                var cases = check.workload(csv);
                for (var w : cases) report.println(w.operation+" ID="+w.profile.id+" inputs="+w.profile.input+" limits="+w.limits);
                report.flush();
                int failures=0;
                for (String operation : List.of("Prediction","Comparison","Planning")) {
                    int run=0, passed=0;
                    double slowest=0;
                    for (var w : cases) {
                        if (!w.operation.equals(operation)) continue;
                        run++;
                        Measurement measurement;
                        try {
                            measurement = check.run(w,rehearsal);
                        } catch (Exception ex) {
                            failures++;
                            log(report,operation+" "+run+" ID="+w.profile.id+" FAIL: "+ex);
                            continue;
                        }
                        slowest = Math.max(slowest,measurement.seconds);
                        if (measurement.passed) passed++; else failures++;
                        log(report,String.format(Locale.ROOT,"%s %02d ID=%d %.6f s %s %s",operation,run,w.profile.id,
                                measurement.seconds,measurement.passed?"PASS":"FAIL",measurement.status));
                    }
                    log(report,String.format(Locale.ROOT,"%s: %d/30 passed; slowest %.6f s",operation,passed,slowest));
                }
                if (failures!=0) throw new IllegalStateException(failures+" timing or result failures");
                log(report,"PASS: 90/90 ("+(rehearsal?"example rehearsal":"AT-02")+")");
            } catch (Exception ex) {
                log(report,"CHECK FAILED OR INCOMPLETE: "+ex);
                throw ex;
            }
        } finally {
            onScreen(() -> { if (check.frame!=null) check.frame.dispose(); return null; });
        }
    }
}
