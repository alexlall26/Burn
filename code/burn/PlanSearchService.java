package burn;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import burn.RandomForestPredictor.Prediction;

final class PlanSearchService {
    record Limit(boolean locked, double min, double max) {}
    record Change(String field, Number from, Number to) {}
    record Candidate(List<Change> changes, Prediction prediction, double distance) {}
    record Result(String message, List<Change> changes, Prediction prediction, double distance, int evaluated, List<Candidate> alternatives) {}
    private record Option(Change change, double distance) {}
    private final FeatureSchema schema;
    private final Map<String,ModelBundle.NumericSummary> statistics;
    private final UUID version;
    private final Function<Map<String,Object>,Prediction> predict;

    PlanSearchService(ModelBundle model) {
        this(model.trainingReferences().schema(), model.referenceStatistics(), model.modelVersion(), model::predict);
    }

    PlanSearchService(FeatureSchema schema, Map<String,ModelBundle.NumericSummary> statistics,
                      UUID version, Function<Map<String,Object>,Prediction> predict) {
        this.schema = schema;
        this.statistics = statistics;
        this.version = version;
        this.predict = predict;
    }

    Result search(PredictionSession session, Map<String,Limit> limits, BooleanSupplier cancelled) {
        var state = new Search(session, cancelled);
        if (session == null || !version.equals(session.modelVersion())) return state.stop("Submit a new prediction.");
        if (session.result().label() == BurnoutLabel.LOW) return state.stop("Low is already the lowest category.");
        for (String field : schema.getEditableFeatures()) {
            var def = schema.getDefinition(field);
            var base = (Number)session.input().get(field);
            var limit = limits.get(field);
            if (limit == null || !(limit.min >= def.min() && limit.max <= def.max()
                    && limit.min <= base.doubleValue() && base.doubleValue() <= limit.max))
                return state.stop("Limits for " + field.replace('_',' ') + " must include the current value and fit the field range.");
            var stats = statistics.get(field);
            if (limit.locked || stats.range() == 0) continue;
            var options = new ArrayList<Option>();
            var seen = new HashSet<Number>();
            for (double q : new double[]{stats.q1(), stats.median(), stats.q3()}) {
                Number target;
                if (def.type() == FeatureSchema.Type.INTEGER) target = Math.toIntExact(Math.round(q));
                else target = Math.round(q * 10) / 10.0;
                double value = target.doubleValue();
                if (value == base.doubleValue() || value < limit.min || value > limit.max || !seen.add(target)) continue;
                options.add(new Option(new Change(field, base, target), Math.abs(value-base.doubleValue())/stats.range()));
            }
            if (!options.isEmpty()) state.grid.add(options);
        }
        if (state.grid.isEmpty()) return state.stop("No allowed changes within these limits.");
        try {
            for (int size = 1; size <= Math.min(3,state.grid.size()); size++) {
                state.choose(0,size,new ArrayList<>());
                if (cancelled.getAsBoolean()) return state.stop("Search cancelled before completion.");
                if (state.best != null)
                    return new Result("Plan found", state.best.changes, state.best.prediction, state.best.distance, state.evaluated, List.copyOf(state.successes));
            }
        } catch (RuntimeException ex) {
            return state.stop("Candidate evaluation failed. Run the search again.");
        }
        return state.stop("No lower category found within the allowed targets and up to three changes.");
    }

    private final class Search {
        final PredictionSession session;
        final BooleanSupplier cancelled;
        final List<List<Option>> grid = new ArrayList<>();
        final List<Candidate> successes = new ArrayList<>();
        Candidate best;
        double bestVotes;
        int evaluated;

        Search(PredictionSession session, BooleanSupplier cancelled) {
            this.session = session;
            this.cancelled = cancelled;
        }

        Result stop(String message) { return new Result(message,List.of(),null,0,evaluated,List.of()); }

        // Choose fields first, then ascending target values. Full ties retain the first candidate.
        void choose(int start, int remaining, List<List<Option>> fields) {
            if (cancelled.getAsBoolean()) return;
            if (remaining == 0) {
                evaluate(fields,0,new ArrayList<>(),0);
                return;
            }
            for (int i=start; i<=grid.size()-remaining; i++) {
                fields.add(grid.get(i));
                choose(i+1,remaining-1,fields);
                fields.remove(fields.size()-1);
            }
        }

        void evaluate(List<List<Option>> fields, int index, List<Change> changes, double distance) {
            if (cancelled.getAsBoolean()) return;
            if (index < fields.size()) {
                for (var option : fields.get(index)) {
                    changes.add(option.change);
                    evaluate(fields,index+1,changes,distance+option.distance);
                    changes.remove(changes.size()-1);
                }
                return;
            }
            var profile = new HashMap<>(session.input());
            for (var change : changes) profile.put(change.field,change.to);
            var candidate = predict.apply(profile);
            evaluated++;
            if (candidate.label().compareTo(session.result().label()) >= 0) return;
            var plan = new Candidate(List.copyOf(changes),candidate,distance);
            successes.add(plan);
            var votes = candidate.voteFractions();
            double weighted = votes.get(BurnoutLabel.MODERATE) + 2 * votes.get(BurnoutLabel.HIGH);
            if (best == null || distance < best.distance - 1e-12 ||
                    (Math.abs(distance-best.distance) <= 1e-12 && weighted < bestVotes - 1e-12)) {
                best = plan;
                bestVotes = weighted;
            }
        }
    }
}
