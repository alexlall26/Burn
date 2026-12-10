package burn;

import java.util.*;

final class ForestTrainer {
    static int[] generateBootstrapSample(int population, int size, Random random) {
        int[] sample = new int[size];
        Arrays.setAll(sample, i -> random.nextInt(population));
        return sample;
    }

    RandomForestPredictor train(EncodedDataset data, int treeCount, long seed) {
        return train(data, treeCount, new Random(seed));
    }

    RandomForestPredictor train(EncodedDataset data, int treeCount, Random random) {
        if (data.labels().length == 0 || treeCount <= 0) throw new IllegalArgumentException("Training needs rows and trees");
        var trainer = new DecisionTreeTrainer(data);
        var trees = new ArrayList<DecisionTree>();
        for (int i = 0; i < treeCount; i++) {
            int n = data.labels().length;
            trees.add(trainer.buildTree(generateBootstrapSample(n, n, random), random));
        }
        return new RandomForestPredictor(trees);
    }
}
