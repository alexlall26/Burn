package burn;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import static burn.BurnoutLabel.*;
import static burn.ComputationalCases.*;
import static burn.PlanningWorkflowCheck.*;
import burn.PlanSearchService.*;
import burn.RandomForestPredictor.Prediction;
import burn.ModelBundle.NumericSummary;

public final class PlanBoundariesCheck {
    final PlanningWorkflowCheck fixture;
    PlanBoundariesCheck() throws Exception { fixture=new PlanningWorkflowCheck(false); }
    Prediction votes(int l,int m,int h) {
        double n=l+m+h;
        return new Prediction(l>=m&&l>=h?LOW:m>=h?MODERATE:HIGH,Map.of(LOW,l/n,MODERATE,m/n,HIGH,h/n));
    }
    static List<Map<String,Object>> enumerate(Map<String,Object> base,List<String> fields,List<List<Number>> targets) {
        var profiles=new ArrayList<Map<String,Object>>();
        profiles.add(Map.copyOf(base));
        for(int i=0;i<fields.size();i++){
            var previous=List.copyOf(profiles);
            for(var p:previous)for(var value:targets.get(i)){
                var copy=new HashMap<>(p);copy.put(fields.get(i),value);
                if(copy.entrySet().stream().filter(e->!base.get(e.getKey()).equals(e.getValue())).count()<=3)profiles.add(Map.copyOf(copy));
            }
        }
        profiles.remove(0);return profiles;
    }
    void grid(Map<String,Object> base,Map<String,Limit> limits,Map<String,NumericSummary> stats,
              List<String> fields,List<List<Number>> targets,int... expectedCounts) {
        var before=Map.copyOf(base);var expected=enumerate(base,fields,targets);
        var seen=new ArrayList<Map<String,Object>>();
        var engine=new PlanSearchService(schema,stats,fixture.bundle.modelVersion(),p->{seen.add(Map.copyOf(p));return votes(0,0,1);});
        var session=new PredictionSession(base,fixture.bundle.modelVersion(),votes(0,0,1));
        var result=engine.search(session,limits,()->false);
        check(result.evaluated()==expected.size()&&seen.size()==expected.size()&&new HashSet<>(seen).equals(new HashSet<>(expected)),"candidate set");
        int[] counts=new int[3];int last=0;
        for(var p:seen){
            int changes=(int)base.entrySet().stream().filter(e->!e.getValue().equals(p.get(e.getKey()))).count();
            check(changes>=last,"change-count order");last=changes;counts[changes-1]++;
        }
        check(Arrays.equals(counts,expectedCounts)&&before.equals(base)&&before.equals(session.input()),"counts and baseline");
    }
    void grids() {
        var f=fixture;
        var fields=List.of(work,sleep,activity,screen);
        List<List<Number>> targets=List.of(List.of(45),List.of(7.,8.5),List.of(4.),List.of(8.));
        grid(f.base,f.limits,f.bundle.referenceStatistics(),fields,targets,5,9,7);
        var limits=new HashMap<>(f.limits);limits.replaceAll((k,l)->new Limit(!k.equals(sleep),l.min(),l.max()));
        var stats=new HashMap<>(f.bundle.referenceStatistics());
        stats.put(sleep,new NumericSummary(4,7,7,8.5,10));grid(f.base,limits,stats,List.of(sleep),List.of(List.of(7.,8.5)),2,0,0);
        var base=new HashMap<>(f.base);base.put(sleep,7.);
        stats.put(sleep,new NumericSummary(4,6,7,9,10));grid(base,limits,stats,List.of(sleep),List.of(List.of(6.,9.)),2,0,0);
        stats.put(sleep,new NumericSummary(4,6,7.36,9.1,10));grid(f.base,limits,stats,List.of(sleep),List.of(List.of(7.4)),1,0,0);
        limits.replaceAll((k,l)->new Limit(!k.equals(work),l.min(),l.max()));
        stats.put(work,new NumericSummary(20,30,44.6,60,60));grid(f.base,limits,stats,List.of(work),List.of(List.of(45)),1,0,0);
        limits.replaceAll((k,l)->new Limit(!k.equals(activity),l.min(),l.max()));
        stats.put(activity,new NumericSummary(2,2,2,2,2));grid(f.base,limits,stats,List.of(),List.of(),0,0,0);
        var all=schema.getEditableFeatures();
        Map<String,List<Number>> max=Map.of(work,List.of(30,40,60),sleep,List.of(5.,7.,8.),activity,List.of(1.,4.,6.),
            "Meditation_Minutes",List.of(5,20,40),screen,List.of(4.,6.,8.),"Social_Media_Hours",List.of(1.,2.,5.),
            "Gaming_Hours",List.of(1.,3.,4.),"Coffee_Cups_Per_Day",List.of(1,2,5));
        for(String field:all){var d=schema.getDefinition(field);var t=max.get(field);
            stats.put(field,new NumericSummary(d.min(),t.get(0).doubleValue(),t.get(1).doubleValue(),t.get(2).doubleValue(),d.max()));
            limits.put(field,new Limit(false,d.min(),d.max()));}
        grid(f.base,limits,stats,all,all.stream().map(max::get).toList(),24,252,1512);
    }
    void ties() {
        var f=fixture;var stats=new HashMap<>(f.bundle.referenceStatistics());var limits=new HashMap<>(f.limits);
        limits.replaceAll((k,l)->new Limit(!(k.equals(work)||k.equals(screen)),l.min(),l.max()));
        stats.put(work,new NumericSummary(40,45,50,50,60));stats.put(screen,new NumericSummary(6,8,10,10,14));
        for(boolean tied:List.of(false,true)){
            var engine=new PlanSearchService(schema,stats,f.bundle.modelVersion(),p->tied||p.get(work).equals(45)?votes(0,2,1):votes(2,0,1));
            var r=engine.search(f.session,limits,()->false);
            check(r.evaluated()==2&&r.changes().equals(tied?List.of(new Change(work,50,45)):List.of(new Change(screen,10.,8.))),"weighted/field tie");
            close(r.distance(),.25);check(r.prediction().equals(tied?votes(0,2,1):votes(2,0,1)),"tie votes");
        }
        limits.replaceAll((k,l)->new Limit(!k.equals(sleep),l.min(),l.max()));limits.put(sleep,new Limit(false,5,7));
        stats.put(sleep,new NumericSummary(4,5,6,7,10));
        var engine=new PlanSearchService(schema,stats,f.bundle.modelVersion(),p->votes(0,2,1));
        var r=engine.search(f.session,limits,()->false);
        check(r.changes().equals(List.of(new Change(sleep,6.,5.)))&&r.evaluated()==2&&r.prediction().equals(votes(0,2,1)),"target tie");close(r.distance(),1./6);
        var count=new AtomicInteger();
        var failure=new PlanSearchService(schema,f.bundle.referenceStatistics(),f.bundle.modelVersion(),p->{
            if(count.incrementAndGet()==8)throw new IllegalStateException("controlled candidate failure");
            return f.bundle.predict(p);
        }).search(f.session,f.limits,()->false);
        check(count.get()==8&&failure.evaluated()==7&&failure.prediction()==null&&failure.changes().isEmpty()&&failure.message().contains("failed"),"failure on 8");
        var one=new PlanSearchService(schema,f.bundle.referenceStatistics(),f.bundle.modelVersion(),p->p.get(work).equals(45)?votes(0,1,0):votes(0,0,1));
        var first=one.search(f.session,f.limits,()->false);close(first.distance(),5./40);
        check(first.evaluated()==5&&first.changes().equals(List.of(new Change(work,50,45))),"one change");
        for(var label:List.of(LOW,MODERATE)){
            var baseline=new PredictionSession(f.base,f.bundle.modelVersion(),label==LOW?votes(1,0,0):votes(0,1,0));
            var none=new PlanSearchService(schema,f.bundle.referenceStatistics(),f.bundle.modelVersion(),p->votes(0,0,1)).search(baseline,f.limits,()->false);
            check(none.prediction()==null&&none.evaluated()==(label==LOW?0:21),"risk boundaries");}
        var wrong=one.search(new PredictionSession(f.base,UUID.randomUUID(),votes(0,0,1)),f.limits,()->false);
        check(wrong.evaluated()==0&&wrong.prediction()==null&&wrong.message().contains("new prediction"),"version");
        for(var l:List.of(new Limit(false,8,6),new Limit(false,7,9))){var bad=new HashMap<>(f.limits);bad.put(sleep,l);
            var rejected=one.search(f.session,bad,()->false);check(rejected.evaluated()==0&&rejected.message().startsWith("Limits"),"bad limits");}
    }
    public static void main(String[] args)throws Exception {
        var test=new PlanBoundariesCheck();test.grids();test.ties();System.out.println("PASS UT-14 candidate set (including 1788), UT-15 ranking and failure variations");
    }
}
