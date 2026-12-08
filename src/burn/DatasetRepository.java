package burn;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class DatasetRepository {
    public record LoadReport(int totalRows, int acceptedRows, int rejectedRows, List<String> errors) {
        public LoadReport { errors = List.copyOf(errors); }
    }
    public record DatasetLoadResult(Optional<Dataset> dataset, LoadReport report) {
        public boolean successful() { return dataset.isPresent(); }
    }

    public DatasetLoadResult loadDataset(Path csvPath, FeatureSchema schema) {
        var rows = new ArrayList<DataRow>();
        var errors = new ArrayList<String>();
        var ids = new HashSet<Integer>();
        int total = 0;
        try (var reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8)) {
            String first = reader.readLine();
            if (first == null) throw new IOException("Empty CSV");
            var headers = splitLine(first.replaceFirst("^\uFEFF", ""));
            if (!schema.validateHeaders(headers)) throw new IOException("Expected the 40 unique Burn dataset headers");
            for (String line; (line = reader.readLine()) != null;) {
                total++;
                try {
                    var row = parseRow(splitLine(line), headers, schema);
                    if (!ids.add(row.personId())) throw new IllegalArgumentException("Duplicate Person_ID " + row.personId());
                    rows.add(row);
                } catch (IllegalArgumentException ex) {
                    errors.add("Line " + (total + 1) + ": " + ex.getMessage());
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            errors.add(ex.getMessage());
            return new DatasetLoadResult(Optional.empty(), new LoadReport(total, rows.size(), total - rows.size(), errors));
        }
        if (rows.isEmpty()) errors.add("No usable records");
        var data = rows.isEmpty() ? Optional.<Dataset>empty() : Optional.of(new Dataset(rows, schema));
        return new DatasetLoadResult(data, new LoadReport(total, rows.size(), total - rows.size(), errors));
    }

    private static DataRow parseRow(List<String> cells, List<String> headers, FeatureSchema schema) {
        if (cells.size() != headers.size()) throw new IllegalArgumentException("Incorrect column count");
        var raw = new HashMap<String, Object>();
        for (int i = 0; i < headers.size(); i++) {
            String field = headers.get(i);
            String text = cells.get(i).strip();
            if (text.isEmpty()) continue;
            try {
                raw.put(field, schema.getDefinition(field).parse(text));
            } catch (IllegalArgumentException | ArithmeticException ex) {
                throw new IllegalArgumentException(field + ": invalid value '" + text + "'");
            }
        }
        if (!raw.containsKey("Person_ID") || !raw.containsKey("Burnout_Risk")) {
            throw new IllegalArgumentException("Person_ID and Burnout_Risk are required");
        }
        return new DataRow((Integer) raw.get("Person_ID"),
                BurnoutLabel.valueOf(((String) raw.get("Burnout_Risk")).toUpperCase(Locale.ROOT)), raw);
    }

    // All schema values are single-line numbers or categories.
    private static List<String> splitLine(String line) {
        var cells = new ArrayList<String>();
        var cell = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted && ch == '"') {
                if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = false;
                    closed = true;
                }
            } else if (!quoted && ch == ',') {
                cells.add(cell.toString());
                cell.setLength(0);
                closed = false;
            } else if (!quoted && ch == '"' && cell.length() == 0 && !closed) {
                quoted = true;
            } else if (closed || (!quoted && ch == '"')) {
                throw new IllegalArgumentException("Malformed quoted field");
            } else {
                cell.append(ch);
            }
        }
        if (quoted) throw new IllegalArgumentException("Unclosed quote");
        cells.add(cell.toString());
        return cells;
    }
}
