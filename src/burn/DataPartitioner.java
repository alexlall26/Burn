package burn;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

public final class DataPartitioner {
    public DatasetSplit splitDataset(Dataset dataset, double testFraction, long seed) {
        if (!(testFraction > 0 && testFraction < 1)) {
            throw new IllegalArgumentException("Test fraction must be between zero and one.");
        }

        var random = new Random(seed);
        var train = new ArrayList<DataRow>();
        var test = new ArrayList<DataRow>();
        for (BurnoutLabel label : BurnoutLabel.values()) {
            var group = new ArrayList<DataRow>();
            for (DataRow row : dataset.getRows()) {
                if (row.observedLabel() == label) {
                    group.add(row);
                }
            }
            Collections.shuffle(group, random);
            int testCount = (int) Math.round(group.size() * testFraction);
            test.addAll(group.subList(0, testCount));
            train.addAll(group.subList(testCount, group.size()));
        }
        if (train.isEmpty() || test.isEmpty()) {
            throw new IllegalArgumentException("Training and test partitions must both contain rows.");
        }
        return new DatasetSplit(new Dataset(train, dataset.schema()), new Dataset(test, dataset.schema()));
    }
}
