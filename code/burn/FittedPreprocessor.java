package burn;

import java.util.*;

public final class FittedPreprocessor {
    private final List<FeatureSchema.Definition> fields;
    private final Map<String,Object> defaults;
    private final List<String> columns;

    FittedPreprocessor(FeatureSchema schema, Map<String,Object> defaults) {
        this.defaults = Map.copyOf(defaults);
        fields = schema.getPredictionFeatures().stream().map(schema::getDefinition).toList();
        var names = new ArrayList<String>();
        for (var field : fields) {
            if (field.categories().isEmpty()) names.add(field.name());
            else for (String category : field.categories()) names.add(field.name() + "=" + category);
        }
        columns = List.copyOf(names);
    }

    Map<String,Object> replacements() { return defaults; }

    public List<String> columns() { return columns; }

    public EncodedDataset encodeDataset(Dataset data) {
        double[][] values = new double[data.countRows()][];
        BurnoutLabel[] labels = new BurnoutLabel[values.length];
        for (int i = 0; i < values.length; i++) {
            var row = data.rows().get(i);
            values[i] = encode(row.rawValues(), false);
            labels[i] = row.observedLabel();
        }
        return new EncodedDataset(values, labels);
    }

    public double[] encodeUserInput(Map<String,?> input) {
        if (!defaults.keySet().containsAll(input.keySet())) throw new IllegalArgumentException("Unexpected profile field");
        return encode(input, true);
    }

    private double[] encode(Map<String,?> values, boolean userInput) {
        double[] vector = new double[columns.size()];
        int offset = 0;
        for (var field : fields) {
            Object value = values.get(field.name());
            if (userInput) {
                if (value == null) throw new IllegalArgumentException("Missing " + field.name());
                try {
                    value = field.parse(value.toString().strip());
                } catch (IllegalArgumentException | ArithmeticException ex) {
                    throw new IllegalArgumentException("Invalid " + field.name(), ex);
                }
            } else if (value == null) value = defaults.get(field.name());
            if (field.categories().isEmpty()) vector[offset++] = ((Number)value).doubleValue();
            else {
                int index = field.categories().indexOf(value);
                if (index < 0) throw new IllegalArgumentException("Unknown category for " + field.name());
                vector[offset + index] = 1;
                offset += field.categories().size();
            }
        }
        return vector;
    }
}
