package burn;

import java.util.*;

/** One read-only model shared by all controllers for an application session. */
public final class ModelBundle {
    private final UUID modelVersion;
    final FittedPreprocessor encoder;
    final RandomForestPredictor forest;
    private final Dataset references;
    private final Map<String, NumericSummary> statistics;
    final int correct, evaluated;

    public record NumericSummary(double minimum, double q1, double median, double q3, double maximum) {
        public double range() { return maximum - minimum; }
    }

    ModelBundle(UUID version, FittedPreprocessor encoder, RandomForestPredictor forest,
                Dataset references, int correct, int evaluated) {
        if (evaluated <= 0 || correct > evaluated || 5L * correct < 4L * evaluated)
            throw new IllegalArgumentException("ACCURACY_NOT_MET");
        modelVersion = Objects.requireNonNull(version);
        this.encoder = encoder;
        this.forest = forest;
        this.references = references;
        this.correct = correct;
        this.evaluated = evaluated;
        var stats = new LinkedHashMap<String, NumericSummary>();
        for (String name : references.schema().getPredictionFeatures()) {
            var field = references.schema().getDefinition(name);
            if (field.type() == FeatureSchema.Type.CATEGORICAL || !(field.matching() || field.editable())) continue;
            double[] sorted = references.rows().stream().map(r -> r.rawValues().get(name))
                    .filter(Objects::nonNull).mapToDouble(v -> ((Number)v).doubleValue()).sorted().toArray();
            if (sorted.length == 0) throw new IllegalArgumentException("Missing training statistics for " + name);
            stats.put(name, new NumericSummary(sorted[0], quantile(sorted,.25), quantile(sorted,.5),
                    quantile(sorted,.75), sorted[sorted.length-1]));
        }
        statistics = Map.copyOf(stats);
    }

    private static double quantile(double[] sorted, double p) {
        double position = (sorted.length - 1) * p;
        int left = (int)position;
        return sorted[left] + (position-left) * (sorted[(int)Math.ceil(position)] - sorted[left]);
    }

    public UUID modelVersion() { return modelVersion; }
    public Dataset trainingReferences() { return references; }
    public Map<String, NumericSummary> referenceStatistics() { return statistics; }
    PredictionSession predictSession(Map<String,?> input, UUID expectedVersion) {
        if (!modelVersion.equals(expectedVersion)) throw new IllegalArgumentException("MODEL_INCOMPATIBLE");
        var snapshot = PredictionInput.parse(references.schema(), input);
        return new PredictionSession(snapshot, modelVersion, predict(snapshot));
    }

    public RandomForestPredictor.Prediction predict(Map<String,?> profile) {
        return forest.predictBurnout(encoder.encodeUserInput(profile));
    }
}
