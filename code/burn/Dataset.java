package burn;

import java.util.HashSet;
import java.util.List;

public record Dataset(List<DataRow> rows, FeatureSchema schema) {
    public Dataset(List<DataRow> rows) { this(rows, new FeatureSchema()); }

    public Dataset {
        java.util.Objects.requireNonNull(schema);
        rows = List.copyOf(rows);
        var ids = new HashSet<Integer>();
        for (DataRow row : rows) {
            if (!ids.add(row.personId())) {
                throw new IllegalArgumentException("Duplicate Person_ID: " + row.personId());
            }
        }
    }

    public List<DataRow> getRows() { return rows; }
    public int countRows() { return rows.size(); }
}
