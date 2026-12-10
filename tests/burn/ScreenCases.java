package burn;
import javax.swing.*;
import java.util.*;
import java.nio.file.*;
import java.awt.Container;
import java.awt.Component;
import static burn.DesktopCheck.*;
public class ScreenCases {
 static String labels(Container root) {
  StringBuilder out=new StringBuilder();
  for(Component c:root.getComponents()){
   if(c instanceof JLabel l) out.append(l.getText()).append("\n");
   if(c instanceof Container k) out.append(labels(k));
  }
  return out.toString();
 }
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  var props=new Properties();try(var r=Files.newBufferedReader(Path.of("examples/profile.properties"))){props.load(r);}
  var schema=new FeatureSchema();var base=new HashMap<String,Object>();
  for(String f:schema.getPredictionFeatures())base.put(f,schema.getDefinition(f).parse(props.getProperty(f)));
  var model=SupersededPredictionCheck.fixture(schema,base);
  var tabs=onScreen(()->BurnApp.createTabs(model));var panel=(PredictionPanel)tabs.getComponentAt(0);
  for(String remote:List.of("No","Hybrid")){
   onScreen(()->{tabs.setSelectedIndex(0);for(var e:base.entrySet())enter(panel,schema,e.getKey(),e.getValue());
    enter(panel,schema,"Sleep_Hours",8.0);enter(panel,schema,"Remote_Work",remote);
    ((JButton)named(panel,"Predict")).doClick(0);return null;});
   for(int i=0;i<200 && onScreen(()->panel.currentSession().isEmpty());i++)Thread.sleep(25);
   onScreen(()->{boolean low=remote.equals("Hybrid");
    String result=((JLabel)named(panel,"Result")).getText();
    var votes=new ArrayList<String>();for(String key:new String[]{"LOW","MODERATE","HIGH"})votes.add(((JProgressBar)named(panel,key)).getString());
    check(result.equals(low?"Low burnout risk":"Moderate burnout risk")&&votes.equals(low?java.util.List.of("60%","0%","40%"):java.util.List.of("0%","60%","40%"))&&tabs.isEnabledAt(1)&&tabs.isEnabledAt(2),"prediction");
    System.out.println("Sleep=8.0 Remote_Work="+remote+" -> "+result+"; Low/Moderate/High "+votes+"; comparison and planning enabled.");
    if(low)tabs.setSelectedIndex(1);return null;});
  }
  String message="Your prediction is Low. There is no lower risk category.";
  for(int i=0;i<200&&!onScreen(()->labels(tabs.getComponentAt(1) instanceof Container c?c:tabs).contains(message));i++)Thread.sleep(25);
  onScreen(()->{check(labels((Container)tabs.getComponentAt(1)).contains(message),"message");
   check(((JPanel)named(tabs,"Profile cards")).getComponentCount()==0,"empty cards");
   System.out.println("Low comparison -> "+message+" Profile cards: 0.");return null;});
 }

}
