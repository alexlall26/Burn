package burn;

import java.util.*;

public final class ProfileMatcher {
    public enum Status { SUCCESS, INVALID_SESSION, NO_LOWER_CATEGORY, EMPTY_REFERENCES, NO_ELIGIBLE_MATCHES }
    public record Match(DataRow row, double distance) {}
    public record Result(Status status, List<Match> matches, int excludedCount, Map<String,Integer> recommendations) {}
    private static final Comparator<Match> ORDER = Comparator.comparingDouble(Match::distance)
            .thenComparingInt(match -> match.row().personId());
    private final UUID version;
    private final Dataset references;
    private final Map<String,ModelBundle.NumericSummary> stats;

    public ProfileMatcher(ModelBundle model) {
        this(model.modelVersion(), model.trainingReferences(), model.referenceStatistics());
    }

    ProfileMatcher(UUID version, Dataset references, Map<String,ModelBundle.NumericSummary> stats) {
        this.version = version;
        this.references = references;
        this.stats = Map.copyOf(stats);
    }

    public Result findBetterProfiles(PredictionSession session, int limit) {
        if (limit < 1 || limit > 3) throw new IllegalArgumentException("Choose a limit from 1 to 3");
        if (session == null || !version.equals(session.modelVersion())) return empty(Status.INVALID_SESSION);
        var baseline = session.result().label();
        if (baseline == BurnoutLabel.LOW) return empty(Status.NO_LOWER_CATEGORY);
        if (references.countRows() == 0) return empty(Status.EMPTY_REFERENCES);
        var fields = references.schema().getMatchingFeatures();
        var best = new PriorityQueue<Match>(limit, ORDER.reversed());
        int excluded = 0;
        for (var row : references.rows()) {
            if (row.observedLabel().ordinal() >= baseline.ordinal()) continue;
            double distance = distance(session.input(), row, fields, null);
            if (Double.isNaN(distance)) { excluded++; continue; }
            best.add(new Match(row,distance));
            if (best.size() > limit) best.remove();
        }
        var ordered = best.stream().sorted(ORDER).toList();
        var counts = new TreeMap<String,Integer>();
        for (var match : ordered) match.row().getRawValue("AI_Wellness_Recommendation")
                .ifPresent(value -> counts.merge(value.toString(),1,Integer::sum));
        return new Result(ordered.isEmpty() ? Status.NO_ELIGIBLE_MATCHES : Status.SUCCESS,
                ordered, excluded, Map.copyOf(counts));
    }

    double distance(Map<String,Object> input, DataRow row, List<String> fields, Map<String,Double> contributions) {
        double sum = 0;
        int count = 0;
        for (String field : fields) {
            Object value = row.rawValues().get(field);
            if (value == null) return Double.NaN;
            Object user = input.get(field);
            double contribution;
            if (value instanceof Number number) {
                double range = stats.get(field).range();
                if (range == 0) continue;
                contribution = Math.min(1, Math.abs(((Number)user).doubleValue()-number.doubleValue()) / range);
            } else contribution = value.equals(user) ? 0 : 1;
            sum += contribution;
            if (contributions != null) contributions.put(field,contribution);
            count++;
        }
        return sum / count;
    }

    private static Result empty(Status status) { return new Result(status,List.of(),0,Map.of()); }
}
