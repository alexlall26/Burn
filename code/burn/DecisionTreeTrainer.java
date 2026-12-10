package burn;

import java.util.*;

final class DecisionTreeTrainer {
    record Split(int feature, double threshold, double gain) {}
    private final EncodedDataset data;
    // Ranks let primitive integer sorting order feature values with their class labels.
    private final int[][] ranks;
    private final double[][] levels;

    DecisionTreeTrainer(EncodedDataset data) {
        this.data = data;
        int width = data.values()[0].length;
        ranks = new int[width][data.values().length];
        levels = new double[width][];
        for (int f = 0; f < width; f++) {
            final int feature = f;
            levels[f] = Arrays.stream(data.values()).mapToDouble(v -> v[feature]).sorted().distinct().toArray();
            for (int r = 0; r < data.values().length; r++) {
                ranks[f][r] = Arrays.binarySearch(levels[f], data.values()[r][f]);
            }
        }
    }

    DecisionTree buildTree(int[] indices, Random random) {
        return new DecisionTree(buildNode(indices, random));
    }

    private DecisionTree.TreeNode buildNode(int[] rows, Random random) {
        int[] counts = new int[3];
        for (int row : rows) counts[data.labels()[row].ordinal()]++;
        int majority = RandomForestPredictor.winner(counts);
        var leaf = new DecisionTree.LeafNode(BurnoutLabel.values()[majority]);
        if (rows.length < 2 || counts[majority] == rows.length) return leaf;

        int[] pool = new int[ranks.length];
        Arrays.setAll(pool, i -> i);
        int k = featuresPerSplit(pool.length);
        for (int i = 0; i < k; i++) {
            int j = i + random.nextInt(pool.length - i);
            int temp = pool[j];
            pool[j] = pool[i];
            pool[i] = temp;
        }
        int[] features = Arrays.copyOf(pool, k);
        Arrays.sort(features);
        Split split = findBestSplit(rows, counts, features);
        if (split == null) return leaf;
        int size = 0;
        for (int row : rows) if (data.values()[row][split.feature()] <= split.threshold()) size++;
        int[] left = new int[size], right = new int[rows.length - size];
        int l = 0, r = 0;
        for (int row : rows) {
            if (data.values()[row][split.feature()] <= split.threshold()) left[l++] = row;
            else right[r++] = row;
        }
        return new DecisionTree.SplitNode(split.feature(), split.threshold(), buildNode(left, random), buildNode(right, random));
    }

    static double calculateGiniImpurity(int[] counts) {
        int total = Arrays.stream(counts).sum();
        if (total == 0) throw new IllegalArgumentException("Empty node");
        return 1 - squares(counts) / ((double) total * total);
    }

    private static double squares(int[] counts) {
        return (double)counts[0]*counts[0] + (double)counts[1]*counts[1] + (double)counts[2]*counts[2];
    }

    static int featuresPerSplit(int width) { return Math.max(1, (int)Math.sqrt(width)); }

    Split findBestSplit(int[] rows, int[] counts, int[] features) {
        double impurity = calculateGiniImpurity(counts);
        int[] ordered = new int[rows.length];
        Split best = null;
        for (int feature : features) {
            for (int i = 0; i < rows.length; i++) {
                int row = rows[i];
                ordered[i] = ranks[feature][row] * 4 + data.labels()[row].ordinal();
            }
            Arrays.sort(ordered);
            int[] left = new int[3], right = counts.clone();
            for (int i = 1; i < ordered.length; i++) {
                int previous = ordered[i - 1];
                left[previous % 4]++;
                right[previous % 4]--;
                int lower = previous / 4, upper = ordered[i] / 4;
                if (upper == lower) continue;
                double gain = impurity - 1 + (squares(left)/i + squares(right)/(rows.length-i))/rows.length;
                // Numerical ties keep the first ascending feature and midpoint.
                if (gain > 1e-15 && (best == null || gain > best.gain() + 1e-15 ||
                        (Math.abs(gain - best.gain()) <= 1e-15 && feature < best.feature()))) {
                    double threshold = (levels[feature][lower] + levels[feature][upper]) / 2;
                    best = new Split(feature, threshold, gain);
                }
            }
        }
        return best;
    }
}
