package burn;

import java.nio.file.Path;

public class InspectDataset {
    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java -cp out burn.InspectDataset <csv-path>");
            System.exit(2);
        }
        var result = new DatasetRepository().loadDataset(Path.of(args[0]), new FeatureSchema());
        var report = result.report();
        System.out.printf("Read %d rows: %d accepted, %d rejected.%n",
                report.totalRows(), report.acceptedRows(), report.rejectedRows());
        report.errors().stream().limit(10).forEach(System.err::println);
        if (!result.successful()) System.exit(1);
        var split = new DataPartitioner().splitDataset(result.dataset().orElseThrow(), 0.20, 42);
        for (var label : BurnoutLabel.values()) {
            long train = split.train().rows().stream().filter(row -> row.observedLabel() == label).count();
            long test = split.test().rows().stream().filter(row -> row.observedLabel() == label).count();
            System.out.printf("%s: %d train, %d test%n", label, train, test);
        }
    }
}
