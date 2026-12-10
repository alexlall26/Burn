package burn;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;

/** The partition portion of UT-01 needs only IDs and observed labels. */
public class PartitionCheck {
    public static void main(String[] args) {
        var rows = new ArrayList<DataRow>();
        for (int id = 1; id <= 15; id++) {
            rows.add(new DataRow(id, BurnoutLabel.values()[(id - 1) / 5], Map.of()));
        }
        var dataset = new Dataset(rows);
        var partitioner = new DataPartitioner();
        var split = partitioner.splitDataset(dataset, 0.20, 42);
        for (var label : BurnoutLabel.values()) {
            check(count(split.train(), label) == 4 && count(split.test(), label) == 1);
        }
        var combined = new HashSet<>(split.train().rows());
        for (var row : split.test().rows()) {
            check(combined.add(row));
        }
        check(combined.equals(new HashSet<>(rows)));
        check(split.equals(partitioner.splitDataset(dataset, 0.20, 42)));
        try {
            partitioner.splitDataset(new Dataset(rows.subList(0, 1)), 0.20, 42);
            throw new AssertionError("A one-row split should fail.");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("partitions"));
        }
        System.out.println("PASS: 12 train, 3 test; label counts, coverage, disjointness, repeatability and one-row rejection.");
    }

    private static long count(Dataset data, BurnoutLabel label) {
        return data.rows().stream().filter(row -> row.observedLabel() == label).count();
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Partition check failed.");
    }
}
