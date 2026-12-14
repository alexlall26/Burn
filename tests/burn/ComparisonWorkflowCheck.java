package burn;

import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.*;
import static burn.ComputationalCases.*;
import static burn.DesktopCheck.*;
import static burn.BurnoutLabel.*;
import static burn.ProfileMatcher.Status.*;
import burn.ModelBundle.NumericSummary;

public final class ComparisonWorkflowCheck {
    final PlanningWorkflowCheck fixture;
    final Map<String,Object> user;
    final Map<String,NumericSummary> stats;
    final ArrayList<DataRow> rows=new ArrayList<>();
    final PredictionSession session;
    final String advice="Practice Mindfulness";
    ComparisonWorkflowCheck() throws Exception {
        fixture=new PlanningWorkflowCheck(true);user=new HashMap<>(fixture.base);
        user.putAll(Map.of("Age",30,"Monthly_Income_USD",4000,"Work_Hours_Per_Week",40,"Job_Satisfaction",6,"Work_Life_Balance",5,
                "Sleep_Hours",6.,"Anxiety_Score",60,"Depression_Score",50,"Mood_Score",40));
        user.putAll(Map.of("Education_Level","Bachelor","Employment_Status","Employed","Remote_Work","Hybrid","Sleep_Quality","Poor","Stress_Level","High"));
        stats=new HashMap<>(fixture.bundle.referenceStatistics());
        Map<String,List<Integer>> ranges=Map.of("Age",List.of(20,40),"Monthly_Income_USD",List.of(2000,6000),"Work_Hours_Per_Week",List.of(20,60),
            "Job_Satisfaction",List.of(1,9),"Work_Life_Balance",List.of(5,5),"Sleep_Hours",List.of(4,8),
            "Anxiety_Score",List.of(0,80),"Depression_Score",List.of(0,80),"Mood_Score",List.of(0,80));
        ranges.forEach((f,v)->stats.put(f,new NumericSummary(v.get(0),v.get(0),v.get(0),v.get(0),v.get(1))));
        session=new PredictionSession(user,fixture.bundle.modelVersion(),fixture.bundle.predict(user));
        for(int id:new int[]{50,30,25,3,5,12,8}){
            var raw=new HashMap<>(user);
            raw.put("Age",id==50?38:List.of(30,25,12).contains(id)?34:30);
            if(id==5)raw.remove("Sleep_Hours");
            if(id!=25)raw.put("AI_Wellness_Recommendation",switch(id){case 3->"Reduce Workload";case 30->"Take Regular Breaks";case 50,5->"Improve Sleep";default->advice;});
            rows.add(new DataRow(id,id==3?HIGH:id==12||id==30?MODERATE:LOW,raw));
        }
    }
    ProfileMatcher matcher(List<DataRow> refs){
        return new ProfileMatcher(fixture.bundle.modelVersion(),new Dataset(refs,schema),stats);
    }
    void distances(){
        var other=new HashMap<>(user);
        other.putAll(Map.of("Age",40,"Monthly_Income_USD",5000,"Work_Hours_Per_Week",50,"Job_Satisfaction",8,"Sleep_Hours",8.,
            "Anxiety_Score",40,"Depression_Score",30,"Mood_Score",60,"Remote_Work","No","Sleep_Quality","Good"));other.put("Stress_Level","Moderate");
        var contributions=Map.ofEntries(Map.entry("Age",.5),Map.entry("Monthly_Income_USD",.25),Map.entry("Work_Hours_Per_Week",.25),
          Map.entry("Job_Satisfaction",.25),Map.entry("Sleep_Hours",.5),Map.entry("Anxiety_Score",.25),Map.entry("Depression_Score",.25),
          Map.entry("Mood_Score",.25),Map.entry("Remote_Work",1.),Map.entry("Sleep_Quality",1.),Map.entry("Stress_Level",1.),
          Map.entry("Education_Level",0.),Map.entry("Employment_Status",0.));
        check(contributions.size()==13&&schema.getMatchingFeatures().size()==14,"eligible fields");
        var measured=new LinkedHashMap<String,Double>();
        matcher(List.of()).distance(user,new DataRow(200,LOW,other),schema.getMatchingFeatures(),measured);
        check(measured.keySet().equals(contributions.keySet()),"per-field keys");
        contributions.forEach((field,expected)->close(measured.get(field),expected));
        for(String f:schema.getMatchingFeatures()){
            var isolated=new HashMap<>(user);isolated.put(f,f.equals("Work_Life_Balance")?10:other.get(f));
            close(distance(user,isolated),contributions.getOrDefault(f,0.)/13);
        }
        for(int age:new int[]{40,30,60,65}){var modified=new HashMap<>(user);modified.put("Age",age);
            close(distance(modified,other),(age==40?5:age==30?5.5:6)/13);}
        close(distance(user,user),0);
    }
    double distance(Map<String,Object> input,Map<String,Object> other){
        return matcher(List.of(new DataRow(200,LOW,other))).findBetterProfiles(new PredictionSession(input,session.modelVersion(),session.result()),1).matches().get(0).distance();
    }
    void ranking(){
        var refs=List.copyOf(rows);var m=matcher(rows);var result=m.findBetterProfiles(session,3);
        check(session.input().equals(user)&&session.result().voteFractions().get(HIGH)==1,"controlled baseline");
        var ids=List.of(8,12,25);check(result.status()==SUCCESS&&result.matches().size()==3,"top three");
        for(int i=0;i<3;i++){
            var match=result.matches().get(i);int id=ids.get(i);
            check(match.row().equals(refs.stream().filter(r->r.personId()==id).findFirst().orElseThrow()),"raw reference");
            close(match.distance(),i==0?0:.2/13);}
        check(result.excludedCount()==1&&result.recommendations().equals(Map.of(advice,2)),"recommendation counts");
        var two=matcher(rows.subList(5,7)).findBetterProfiles(session,3);
        check(two.status()==SUCCESS&&two.excludedCount()==0&&two.recommendations().equals(Map.of(advice,2))&&two.matches().stream().map(x->x.row().personId()).toList().equals(List.of(8,12)),"two rows");
        for(int idx:List.of(3,4)){
            var none=matcher(List.of(rows.get(idx))).findBetterProfiles(session,3);
            check(none.status()==NO_ELIGIBLE_MATCHES&&none.excludedCount()==(idx==4?1:0)&&none.matches().isEmpty(),"ineligible");}
        var empty=matcher(List.of()).findBetterProfiles(session,3);
        var low=m.findBetterProfiles(new PredictionSession(user,session.modelVersion(),new RandomForestPredictor.Prediction(LOW,Map.of())),3);
        var wrong=m.findBetterProfiles(new PredictionSession(user,UUID.randomUUID(),session.result()),3);
        check(empty.status()==EMPTY_REFERENCES&&low.status()==NO_LOWER_CATEGORY&&wrong.status()==INVALID_SESSION,"status");
        for(var e:List.of(empty,low,wrong))check(e.matches().isEmpty(),"no profiles");
        check(session.input().equals(user)&&rows.equals(refs),"preserved");
    }
    static void texts(Container c,List<String> out){
        for(Component comp:c.getComponents()){
            if(comp instanceof JLabel l)out.add(l.getText());
            if(comp instanceof JTextArea t)out.add(t.getText());
            if(comp instanceof JToggleButton t && t.getText().equals("Compare profile details")&&!t.isSelected())t.doClick(0);
            if(comp instanceof Container sub)texts(sub,out);
        }
    }
    void cards()throws Exception {
        var panel=onScreen(()->{var p=new ComparisonPanel(matcher(rows),schema);p.setSession(session);p.showMatches();return p;});
        var cards=(JPanel)onScreen(()->named(panel,"Profile cards"));
        for(int i=0;i<300&&onScreen(cards::getComponentCount)!=3;i++)Thread.sleep(15);
        onScreen(()->{check(cards.getComponentCount()==3,"cards");
            var all=new ArrayList<String>();texts(panel,all);
            check(all.stream().anyMatch(s->s.contains("excluded: 1."))&&all.stream().anyMatch(s->s.contains(advice+" — 2 of 3 profiles")),"summary");
            int i=0;for(int id:List.of(8,12,25)){
                var row=rows.stream().filter(r->r.personId()==id).findFirst().orElseThrow();
                var card=(Container)cards.getComponent(i++);check(card.getName().equals("Profile "+id),"order");
                var labels=new ArrayList<String>();texts(card,labels);
                int predicted = labels.indexOf("Your predicted risk:");
                int recorded = labels.indexOf("Recorded risk:");
                int distance = labels.indexOf("Match distance:");
                check(predicted >= 0 && "HIGH".equals(labels.get(predicted + 1)), "predicted risk");
                check(recorded >= 0 && row.observedLabel().toString().equals(labels.get(recorded + 1)), "recorded risk");
                String expected = id == 8 ? "0.00000" : "0.01538";
                check(distance >= 0 && labels.get(distance + 1).startsWith(expected + " "), "distance");
                for(String f:schema.getPredictionFeatures()){
                    int j=labels.indexOf(f.replace('_',' '));
                    check(j>=0&&labels.get(j+1).equals(user.get(f).toString())&&labels.get(j+2).equals(row.rawValues().get(f).toString()),f);}
            }return null;});
    }
    public static void main(String[] args)throws Exception {
        var t=new ComparisonWorkflowCheck();t.distances();t.ranking();t.cards();
        System.out.println("PASS UT-12 distance behavior, UT-13 CT-03 ST-05");
    }
}
