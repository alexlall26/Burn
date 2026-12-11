package burn;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.nio.file.*;
import javax.swing.*;
import static burn.ComputationalCases.*;
import static burn.DesktopCheck.*;
import static burn.BurnoutLabel.*;
import burn.DecisionTree.*;
import burn.PlanSearchService.*;
import burn.RandomForestPredictor.Prediction;

public final class PlanningWorkflowCheck {
    static final String work="Work_Hours_Per_Week",sleep="Sleep_Hours",activity="Physical_Activity_Hours",screen="Screen_Time_Hours";
    final Map<String,Object> base=new HashMap<>();
    final Map<String,Limit> limits=new LinkedHashMap<>();
    final ModelBundle bundle;
    final PredictionSession session;
    final PlanSearchService service;
    PlanningWorkflowCheck(boolean alwaysHigh) throws Exception {
        var values=new Properties();
        try(var reader=Files.newBufferedReader(Path.of("examples/profile.properties"))){values.load(reader);}
        for(String f:schema.getPredictionFeatures())base.put(f,schema.getDefinition(f).parse(values.getProperty(f)));
        base.putAll(Map.of(work,50,sleep,6.0,activity,2.0,screen,10.0,"Meditation_Minutes",10,"Social_Media_Hours",3.0,"Gaming_Hours",2.0,"Coffee_Cups_Per_Day",3));
        var samples=Map.of(work,new double[]{20,30,45,60,60},sleep,new double[]{4,5.5,7,8.5,10},
                activity,new double[]{0,2,4,6,10},screen,new double[]{2,4,8,10,14});
        var rows=new ArrayList<DataRow>();
        for(int i=0;i<5;i++){
            var raw=new HashMap<>(base);
            for(var e:samples.entrySet()){
                if(e.getKey().equals(work))raw.put(work,(int)e.getValue()[i]);
                else raw.put(e.getKey(),e.getValue()[i]);
            }
            rows.add(new DataRow(i+1,HIGH,raw));
        }
        var data=new Dataset(rows,schema);
        var fixtureA=rows(new Double[]{4.,6.,8.,10.,null},new String[]{"Yes","No","No","Hybrid",null},
                new BurnoutLabel[]{HIGH,MODERATE,LOW,LOW,HIGH});
        var encoder=new FeaturePreprocessor().fitPreprocessor(fixtureA,schema);
        var c=encoder.columns();
        TreeNode second=new SplitNode(c.indexOf(activity),3,high,new SplitNode(c.indexOf(screen),9,mid,high));
        TreeNode rule=new SplitNode(c.indexOf(work),47.5,new SplitNode(c.indexOf(sleep),7.75,second,mid),second);
        var trees=new ArrayList<DecisionTree>();
        for(int i=0;i<100;i++)trees.add(new DecisionTree(alwaysHigh?high:rule));
        bundle=new ModelBundle(UUID.randomUUID(),encoder,new RandomForestPredictor(trees),data,8,10);
        session=new PredictionSession(base,bundle.modelVersion(),bundle.predict(base));
        service=new PlanSearchService(bundle);
        for(String f:schema.getEditableFeatures()){var d=schema.getDefinition(f);limits.put(f,new Limit(true,d.min(),d.max()));}
        limits.put(work,new Limit(false,40,50));limits.put(sleep,new Limit(false,6,9));
        limits.put(activity,new Limit(false,2,5));limits.put(screen,new Limit(false,6,10));
    }
    LifestylePanel start(PlanSearchService engine,Map<String,Limit> constraints)throws Exception {
        return onScreen(()->{
            var panel=new LifestylePanel(schema,engine);panel.setSession(session);
            for(var e:constraints.entrySet()){
                String f=e.getKey();var l=e.getValue();
                ((JCheckBox)named(panel,f+" lock")).setSelected(l.locked());
                ((JTextField)named(panel,f+" minimum")).setText(Double.toString(l.min()));
                ((JTextField)named(panel,f+" maximum")).setText(Double.toString(l.max()));
            }
            ((JButton)named(panel,"Find plan")).doClick(0);return panel;
        });
    }
    static String output(LifestylePanel panel)throws Exception {
        for(int i=0;i<300;i++){String text=onScreen(()->((JTextArea)named(panel,"Plan result")).getText());
            if(!text.isEmpty()&&!text.startsWith("Checking"))return text;Thread.sleep(15);}
        throw new AssertionError("Plan did not finish");
    }
    void verifyPlan() throws Exception {
        var snapshot=Map.copyOf(base);
        var observed=new ArrayList<Map<String,Object>>();
        Function<Map<String,Object>,Prediction> tracing=profile->{observed.add(Map.copyOf(profile));return bundle.predict(profile);};
        var traced=new PlanSearchService(schema,bundle.referenceStatistics(),bundle.modelVersion(),tracing);
        var interrupted=traced.search(session,limits,()->observed.size()>=7);
        check(interrupted.evaluated()==7 && interrupted.prediction()==null && interrupted.changes().isEmpty(),"partial optimum discarded");
        observed.clear();
        var p=traced.search(session,limits,()->false);
        check(p.changes().equals(List.of(new Change(activity,2.,4.),new Change(screen,10.,8.))),"chosen changes");
        close(p.distance(),11./30);check(p.evaluated()==14 && observed.size()==14,"search size");
        check(session.result().voteFractions().get(HIGH)==1 && p.prediction().voteFractions().get(MODERATE)==1,"controlled votes");
        var winner=new HashMap<>(base);winner.put(activity,4.);winner.put(screen,8.);
        check(observed.contains(winner)&&base.size()==32&&base.equals(snapshot)&&session.input().equals(snapshot),"complete baseline");
        int singles=0,successes=0;
        for(var candidate:observed){
            long changes=base.keySet().stream().filter(f->!base.get(f).equals(candidate.get(f))).count();
            if(changes==1)singles++;
            if(bundle.predict(candidate).label()==MODERATE)successes++;
        }
        check(singles==5&&successes==2,"level results");
        var panel=start(service,limits);
        String out=output(panel);
        check(p.alternatives().size()==2 && interrupted.alternatives().isEmpty(),"only completed search alternatives");
        onScreen(()->{
            var compare=(JButton)named(panel,"Compare alternatives");
            compare.doClick(0);
            check(!compare.isEnabled(),"comparison page selected");
            ((JButton)named(panel,"Selected plan")).doClick(0);
            check(compare.isEnabled(),"return to selected plan");
            return null;
        });
        for(String text:List.of("HIGH → MODERATE","Physical Activity Hours: 2.0 → 4.0","Screen Time Hours: 10.0 → 8.0",
            "0.36667","0% / 100% / 0%","Alternatives evaluated: 14","model’s prediction","Meditation Minutes at 10")){
            check(out.contains(text),text);}
        for(var e:limits.entrySet())if(e.getValue().locked()) check(out.contains(e.getKey().replace('_',' ')+" at "+base.get(e.getKey())),"displayed lock");
        check(session.modelVersion().equals(bundle.modelVersion())&&base.equals(snapshot),"session retained");
        var locked=new HashMap<>(limits);locked.replaceAll((k,l)->new Limit(true,l.min(),l.max()));
        String no=output(start(service,locked));check(no.contains("No allowed changes")&&no.contains("evaluated: 0"),"all locked");
        var invalid=new HashMap<>(limits);invalid.put(sleep,new Limit(false,8,6));
        String bad=output(start(service,invalid));check(bad.contains("Limits for Sleep Hours")&&bad.contains("evaluated: 0"),"invalid bounds");
    }
    void cancel()throws Exception {
        var evaluated=new AtomicInteger();var seventh=new CountDownLatch(1);var release=new CountDownLatch(1);
        var stopped=new CountDownLatch(1);
        var engine=new PlanSearchService(schema,bundle.referenceStatistics(),bundle.modelVersion(),profile->{
            var prediction=bundle.predict(profile);
            if(evaluated.incrementAndGet()==7){
                seventh.countDown();
                try {if(!release.await(8,TimeUnit.SECONDS))throw new AssertionError("cancel timeout");}
                catch(InterruptedException ex){Thread.currentThread().interrupt();}
                finally {stopped.countDown();}
            }
            return prediction;
        });
        var panel=start(engine,limits);
        try{
            check(seventh.await(8,TimeUnit.SECONDS),"seventh completed");
            onScreen(()->{for(var c:((JButton)named(panel,"Find plan")).getParent().getComponents())
                if(c instanceof JButton b && b.getText().equals("Cancel search"))b.doClick(0);return null;});
        }finally{release.countDown();}
        check(stopped.await(8,TimeUnit.SECONDS),"cancelled worker");
        check(output(panel).equals("Search cancelled before completion.")&&evaluated.get()==7&&session.input().equals(base),"cancelled display");
    }
    public static void main(String[] args)throws Exception {
        var k=new PlanningWorkflowCheck(false);
        k.verifyPlan();k.cancel();
        var constant=new PlanningWorkflowCheck(true);
        String no=output(constant.start(constant.service,constant.limits));
        check(no.contains("No lower category")&&no.contains("evaluated: 21"),"exhaustive UI");
        System.out.println("PASS CT-04; ST-09 ST-10 ST-11 ST-12");
    }
}
