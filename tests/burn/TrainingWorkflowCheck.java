package burn;

import java.nio.file.*;
import java.util.*;
import javax.swing.*;
import static burn.BurnoutLabel.*;
import static burn.ComputationalCases.*;
import static burn.DesktopCheck.*;
import burn.DecisionTree.*;

public final class TrainingWorkflowCheck {
    static void forest(){
        var draws=new ArrayList<Integer>();
        var random=new Random(42){@Override public int nextInt(int bound){
            int n=super.nextInt(bound);
            if(bound==2)draws.add(n); // Two-row bootstrap. The sole feature draws with bound one.
            return n;
        }};
        var data=column(new double[]{4,8},HIGH,LOW);
        var trained=new ForestTrainer().train(data,3,random);
        check(draws.size()==6&&trained.trees().size()==3,"sample and tree count");
        int expectedHigh4=0,expectedLow8=0;
        for(int i=0;i<3;i++){
            int a=draws.get(i*2),b=draws.get(i*2+1);
            TreeNode oracle=a!=b?new SplitNode(0,6,high,low):a==0?high:low;
            check(trained.trees().get(i).root().equals(oracle),"sample/tree oracle");
            if(a==0||b==0)expectedHigh4++;
            if(a==1||b==1)expectedLow8++;
        }
        close(trained.predictBurnout(new double[]{4}).voteFractions().get(HIGH),expectedHigh4/3.);
        close(trained.predictBurnout(new double[]{8}).voteFractions().get(LOW),expectedLow8/3.);
        var replay=new ArrayList<Integer>();
        var repeat=new ForestTrainer().train(data,3,new Random(42){@Override public int nextInt(int bound){
            int n=super.nextInt(bound);if(bound==2)replay.add(n);return n;}});
        check(draws.equals(replay)&&trained.equals(repeat),"deterministic forest");
        var one=new ForestTrainer().train(column(new double[]{4},HIGH),3,42);
        check(one.trees().size()==3&&one.trees().stream().allMatch(t->t.root().equals(high)),"single row forest");
    }
    static void persistence()throws Exception {
        var input=new HashMap<>(new PlanningWorkflowCheck(false).base);
        var data=rows(new Double[]{4.,6.,8.,10.,null},new String[]{"Yes","No","No","Hybrid",null},new BurnoutLabel[]{HIGH,MODERATE,LOW,LOW,HIGH});
        var encoder=new FeaturePreprocessor().fitPreprocessor(data,schema);var c=encoder.columns();
        var rule=new SplitNode(c.indexOf("Sleep_Hours"),6,high,new SplitNode(c.indexOf("Remote_Work=No"),.5,low,mid));
        var trees=new ArrayList<DecisionTree>();for(int i=0;i<100;i++)trees.add(new DecisionTree(i<60?rule:high));
        // Persistence expects canonical CSV columns, including IDs and observed labels.
        var refs=new ArrayList<DataRow>();
        for(var r:data.rows()){
            var raw=new HashMap<>(r.rawValues());raw.put("Person_ID",r.personId());String risk=r.observedLabel().name();
            raw.put("Burnout_Risk",risk.substring(0,1)+risk.substring(1).toLowerCase(Locale.ROOT));
            for(String f:schema.getPredictionFeatures()){
                Object v=raw.get(f);if(v!=null)raw.put(f,schema.getDefinition(f).parse(v.toString()));
            }
            refs.add(new DataRow(r.personId(),r.observedLabel(),raw));
        }
        var version=UUID.nameUUIDFromBytes("test-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var bundle=new ModelBundle(version,encoder,new RandomForestPredictor(trees),new Dataset(refs,schema),8,10);
        var repo=new ModelRepository();var file=Files.createTempFile("a3-valid-",".burn");var corrupt=Files.createTempFile("a3-bad-",".burn");
        try{
            repo.save(file,bundle);var loaded=repo.load(file);
            check(loaded.forest.equals(bundle.forest)&&loaded.encoder.columns().equals(c)&&loaded.modelVersion().equals(version),"tree/column/version persistence");
            check(loaded.referenceStatistics().equals(bundle.referenceStatistics())&&loaded.trainingReferences().rows().equals(refs),"training data");
            for(String remote:List.of("Yes","No","Hybrid")){
                input.put("Sleep_Hours",remote.equals("Yes")?5.:8.);input.put("Remote_Work",remote);
                var before=bundle.predictSession(input,version);var after=loaded.predictSession(input,version);
                check(before.equals(after)&&after.input().equals(input),"round trip session");
                var label=switch(remote){case "Yes"->HIGH;case "No"->MODERATE;default->LOW;};
                check(after.result().label()==label,"predicted label");
                for(var k:BurnoutLabel.values())close(after.result().voteFractions().get(k),label==HIGH?(k==HIGH?1:0):(k==HIGH?.4:k==label?.6:0));
            }
            try{loaded.predictSession(input,UUID.randomUUID());throw new AssertionError("version accepted");}
            catch(IllegalArgumentException ex){check(ex.getMessage().equals("MODEL_INCOMPATIBLE"),"version reason");}
            var invalid=new HashMap<>(input);invalid.remove("Age");invalid.put("Remote_Work","Sometimes");invalid.put("Sleep_Hours",3.9);
            try{loaded.predictSession(invalid,version);throw new AssertionError("invalid profile");}
            catch(PredictionInput.Invalid ex){check(ex.errors.keySet().equals(Set.of("Age","Remote_Work","Sleep_Hours")),"all invalid keys");}
            var bytes=Files.readAllBytes(file);Files.write(corrupt,Arrays.copyOf(bytes,bytes.length-4));
            try{repo.load(corrupt);throw new AssertionError("corrupt accepted");}catch(java.io.IOException expected){}
            check(repo.load(file).predict(input).equals(bundle.predict(input)),"original valid");
            var tabs = onScreen(() -> BurnApp.createTabs(loaded));
            var panel = (PredictionPanel) tabs.getComponentAt(0);
            onScreen(() -> {
                for (var entry : input.entrySet())
                    DesktopCheck.enter(panel, schema, entry.getKey(), entry.getValue());
                var age = (JSlider) named(panel, "Age");
                var sleep = (JSlider) named(panel, "Sleep_Hours");
                // Sliders always have a numerical value. Try going below both lower bounds.
                age.setValue(17);
                sleep.setValue(39);
                check(age.getValue() == 18 && sleep.getValue() == 40, "slider limits");
                ((JButton) named(panel, "Predict")).doClick(0);
                return null;
            });
            for (int i = 0; i < 300 && onScreen(() -> panel.currentSession().isEmpty()); i++)
                Thread.sleep(15);
            onScreen(() -> {
                var accepted = panel.currentSession().orElseThrow();
                check(accepted.input().get("Age").equals(18), "submitted age");
                check(accepted.input().get("Sleep_Hours").equals(4.0), "submitted sleep");
                check(tabs.isEnabledAt(1) && tabs.isEnabledAt(2), "valid session enabled both tabs");
                var bad = new HashMap<>(accepted.input());
                bad.remove("Age");
                bad.put("Sleep_Hours", 3.9);
                panel.submit(bad);
                check(((JLabel) named(panel, "Age error")).getText().equals("Required"), "age error");
                check(((JLabel) named(panel, "Sleep_Hours error")).getText().contains("range"), "sleep error");
                check(panel.currentSession().isEmpty() && !tabs.isEnabledAt(1) && !tabs.isEnabledAt(2),
                        "invalid session cleared");
                check(((JLabel) named(panel, "Result")).getText().equals("Awaiting prediction"), "old result cleared");
                for (var label : BurnoutLabel.values())
                    check(((JProgressBar) named(panel, label.name())).getValue() == 0, "old votes cleared");
                System.out.println("ST-03 revised, UI: requests for 17 and 3.9 submitted as age 18 and sleep 4.0; both tabs enabled.");
                System.out.println("ST-03 revised, handler: missing age and sleep 3.9 displayed both errors, cleared result and votes, and disabled both tabs.");
                return null;
            });
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(corrupt);}
    }
    public static void main(String[] args)throws Exception{
        forest();persistence();
        System.out.println("PASS CT-01 CT-02 ST-03 (revised two-part criteria)");
    }
}
