package burn;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import burn.ModelBundle.NumericSummary;
import burn.PlanSearchService.Limit;
import burn.RandomForestPredictor.Prediction;

public final class PlanSearchCheck {
    private static Prediction prediction(BurnoutLabel label) {
        var votes = new EnumMap<BurnoutLabel,Double>(BurnoutLabel.class);
        for (var key : BurnoutLabel.values()) votes.put(key,key == label ? 1.0 : 0.0);
        return new Prediction(label,Map.copyOf(votes));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var schema = new FeatureSchema();
        var version = UUID.randomUUID();
        var stats = new HashMap<String,NumericSummary>();
        var limits = new HashMap<String,Limit>();
        var base = new HashMap<String,Object>();
        for (var field : schema.getEditableFeatures()) {
            var def = schema.getDefinition(field);
            base.put(field,def.min());
            limits.put(field,new Limit(true,def.min(),def.max()));
            stats.put(field,new NumericSummary(def.min(),def.min(),def.min(),def.min(),def.max()));
        }
        String work = "Work_Hours_Per_Week", sleep = "Sleep_Hours", activity = "Physical_Activity_Hours", screen = "Screen_Time_Hours";
        base.putAll(Map.of(work,50,sleep,6.0,activity,2.0,screen,10.0));
        stats.putAll(Map.of(work,new NumericSummary(20,30,44.6,60,60),sleep,new NumericSummary(4,5.5,7,8.5,10),
                activity,new NumericSummary(0,2,4,6,10),screen,new NumericSummary(2,4,8,12,14)));
        limits.putAll(Map.of(work,new Limit(false,40,50),sleep,new Limit(false,6,9),
                activity,new Limit(false,2,5),screen,new Limit(false,8,10)));
        var high = prediction(BurnoutLabel.HIGH);
        var session = new PredictionSession(base,version,high);
        var count = new AtomicInteger();
        var service = new PlanSearchService(schema,stats,version,profile -> {
            count.incrementAndGet();
            boolean lower = (int)profile.get(work) <= 47 && (double)profile.get(sleep) > 7.75 ||
                    (double)profile.get(activity) > 3 && (double)profile.get(screen) <= 9;
            return lower ? prediction(BurnoutLabel.MODERATE) : high;
        });
        var plan = service.search(session,limits,() -> false);
        require(plan.changes().equals(List.of(new PlanSearchService.Change(activity,2.0,4.0),
                new PlanSearchService.Change(screen,10.0,8.0))),"fixture L best changes");
        require(plan.evaluated()==14 && Math.abs(plan.distance()-11.0/30)<1e-9,"fixture L ranking and search scope");
        require(session.input().equals(base),"baseline retained");
        count.set(0);
        var cancelled = service.search(session,limits,() -> count.get()>=7);
        require(cancelled.prediction()==null && cancelled.evaluated()==7,"cancel discards partial results");
        var none = new PlanSearchService(schema,stats,version,p -> high).search(session,limits,() -> false);
        require(none.prediction()==null && none.evaluated()==21,"exhausted search");
        limits.put(sleep,new Limit(false,7,9));
        require(service.search(session,limits,() -> false).evaluated()==0,"bounds exclude baseline");
        System.out.println("PASS: lifestyle fixtures K/L, ranking, exhaustive search, cancellation and invalid bounds.");
    }
}
