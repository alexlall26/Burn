package burn;

import java.util.EnumMap;
import java.util.Map;

final class ModelEvaluator {
    record Result(int correct, int total, int[][] confusion,
                  Map<BurnoutLabel,Double> precision, Map<BurnoutLabel,Double> recall) {
        double accuracy() { return (double) correct / total; }
    }

    static Result evaluateModel(RandomForestPredictor forest, EncodedDataset data) {
        if (data.labels().length == 0) throw new IllegalArgumentException("No evaluation rows");
        var labels = BurnoutLabel.values();
        int[][] counts = new int[labels.length][labels.length];
        int correct = 0;
        for (int i = 0; i < data.labels().length; i++) {
            var actual = data.labels()[i];
            var predicted = forest.predictBurnout(data.values()[i]).label();
            counts[actual.ordinal()][predicted.ordinal()]++;
            if (actual == predicted) correct++;
        }
        var precision = new EnumMap<BurnoutLabel,Double>(BurnoutLabel.class);
        var recall = new EnumMap<BurnoutLabel,Double>(BurnoutLabel.class);
        for (var label : labels) {
            int k = label.ordinal(), predicted = 0, observed = 0;
            for (int j = 0; j < labels.length; j++) {
                predicted += counts[j][k];
                observed += counts[k][j];
            }
            if (predicted > 0) precision.put(label, (double) counts[k][k] / predicted);
            if (observed > 0) recall.put(label, (double) counts[k][k] / observed);
        }
        return new Result(correct, data.labels().length, counts, Map.copyOf(precision), Map.copyOf(recall));
    }
}
