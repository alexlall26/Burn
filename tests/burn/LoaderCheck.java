package burn;

import java.nio.file.*;
import java.util.*;

public class LoaderCheck {
    private static final String BASE = "1,58,Male,United States,Marketing Manager,Diploma,Employed,2786,67,Hybrid,3,7,4.6,Poor,High,74,75,26,18,8.9,Weekly,5,9.1,0.3,0.6,3,Yes,Yes,No,Yes,No,Yes,Average,6,19,2,82,Critical,Practice Mindfulness,High";

    public static void main(String[] args) throws Exception {
        var schema = new FeatureSchema();
        require(schema.getPredictionFeatures().size() == 32, "predictors");
        require(schema.getMatchingFeatures().size() == 14, "matching");
        require(schema.getEditableFeatures().size() == 8, "editable");
        require(!schema.getPredictionFeatures().contains("Burnout_Score"), "target leakage");
        require(schema.mapOccupation("Marketing Manager").equals("Marketing Manager"), "occupation");
        Path csv = Files.createTempFile("burn-ut01-", ".csv");
        try {
            var repo = new DatasetRepository();
            var lines = new ArrayList<String>();
            lines.add(String.join(",", schema.headers()));
            for (int id = 1; id <= 15; id++) {
                var row = BASE.split(",");
                row[0] = String.valueOf(id);
                row[36] = id <= 5 ? "20" : id <= 10 ? "50" : "80";
                row[39] = id <= 5 ? "Low" : id <= 10 ? "Moderate" : "High";
                lines.add(String.join(",", row));
            }
            Files.write(csv, lines);
            var fixture = repo.loadDataset(csv, schema);
            require(fixture.report().acceptedRows() == 15 && fixture.report().rejectedRows() == 0, "fixture P load");
            var split = new DataPartitioner().splitDataset(fixture.dataset().orElseThrow(), 0.20, 42);
            require(split.train().countRows() == 12 && split.test().countRows() == 3, "fixture P split");

            lines.subList(1, lines.size()).clear();
            for (int id = 101; id <= 107; id++) {
                var row = BASE.split(",");
                row[0] = String.valueOf(id);
                switch (id) {
                    case 101 -> { row[1] = "18"; row[12] = ""; }
                    case 102 -> { row[1] = "65"; row[9] = "\"No\""; }
                    case 103 -> row[1] = "17";
                    case 104 -> row[1] = "18.5";
                    case 105 -> row[12] = "abc";
                    case 106 -> row[9] = "Sometimes";
                    case 107 -> row[39] = "Unknown";
                }
                lines.add(String.join(",", row));
            }
            Files.write(csv, lines);
            var result = repo.loadDataset(csv, schema);
            var rows = result.dataset().orElseThrow().rows();
            require(result.report().totalRows() == 7 && result.report().acceptedRows() == 2
                    && result.report().rejectedRows() == 5, "boundary counts");
            require(rows.stream().map(DataRow::personId).toList().equals(List.of(101, 102)), "accepted IDs");
            require(rows.get(0).getRawValue("Age").orElseThrow().equals(18), "typed age");
            require(rows.get(0).getRawValue("Sleep_Hours").isEmpty(), "missing sleep");
            require(rows.get(1).getRawValue("Age").orElseThrow().equals(65), "upper bound");
            require(rows.get(1).getRawValue("Remote_Work").orElseThrow().equals("No"), "quoted category");
            lines.set(0, lines.get(0).replace("Sleep_Hours,", ""));
            Files.write(csv, lines);
            require(!repo.loadDataset(csv, schema).successful(), "missing header");
            System.out.println("PASS: fixture P, seven boundary rows, missing header, role counts and typed values.");
        } finally {
            Files.deleteIfExists(csv);
        }
    }

    private static void require(boolean condition, String test) {
        if (!condition) throw new AssertionError(test);
    }
}
