package burn;
import javax.swing.*;
import java.util.*;
import java.nio.file.*;
import static burn.BurnoutLabel.*;
import static burn.DesktopCheck.*;
class EmptyComparisonCheck {
 public static void main(String[] args)throws Exception {
 var model=new ModelRepository().load(Path.of(args[0]));
 var schema=model.trainingReferences().schema();var base=new HashMap<String,Object>();var props=new Properties();
 try(var r=Files.newBufferedReader(Path.of("examples/profile.properties"))){props.load(r);}
 for(String name:schema.getPredictionFeatures())base.put(name,schema.getDefinition(name).parse(props.getProperty(name)));
 base.put("Age",30);var missing=new HashMap<>(base);missing.remove("Sleep_Hours");
 var refs=new Dataset(List.of(new DataRow(3,HIGH,base),new DataRow(5,LOW,missing)),schema);
 var session=new PredictionSession(base,model.modelVersion(),new RandomForestPredictor.Prediction(HIGH,Map.of(HIGH,1.,LOW,0.,MODERATE,0.)));
 var view=onScreen(()->{var v=new ComparisonPanel(new ProfileMatcher(model.modelVersion(),refs,model.referenceStatistics()),schema);v.setSession(session);v.showMatches();return v;});
 String expected="No eligible lower-risk profiles were found. Incomplete lower-risk profiles excluded: 1.";
 for(int i=0;i<200&&!onScreen(()->ScreenCases.labels(view).contains(expected));i++)Thread.sleep(25);
 if(!onScreen(()->ScreenCases.labels(view).contains(expected)&&((JPanel)named(view,"Profile cards")).getComponentCount()==0))throw new AssertionError();
 System.out.println(expected+" Zero displayed cards.");
 }}
