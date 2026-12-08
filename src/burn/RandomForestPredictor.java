package burn;

import java.util.*;

public record RandomForestPredictor(List<DecisionTree> trees) {
    public RandomForestPredictor {
        trees = List.copyOf(trees);
        if (trees.isEmpty()) throw new IllegalArgumentException("No trees");
    }

    public record Prediction(BurnoutLabel label, Map<BurnoutLabel,Double> voteFractions) {}

    static int winner(int[] counts) {
        int best = 0;
        for (int i = 1; i < counts.length; i++) if (counts[i] > counts[best]) best = i;
        return best;
    }

    Prediction predictBurnout(double[] vector) {
        int[] counts = new int[3];
        for (var tree : trees) counts[tree.predictClass(vector).ordinal()]++;
        var fractions = new EnumMap<BurnoutLabel,Double>(BurnoutLabel.class);
        for (var label : BurnoutLabel.values()) fractions.put(label, counts[label.ordinal()] / (double)trees.size());
        return new Prediction(BurnoutLabel.values()[winner(counts)], Map.copyOf(fractions));
    }
}
