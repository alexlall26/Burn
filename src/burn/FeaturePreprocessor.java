package burn;

import java.util.*;

public final class FeaturePreprocessor {
    public FittedPreprocessor fitPreprocessor(Dataset train, FeatureSchema schema) {
        var replacements = new LinkedHashMap<String,Object>();
        for (String field : schema.getPredictionFeatures()) {
            var definition = schema.getDefinition(field);
            var values = train.rows().stream().map(row -> row.rawValues().get(field))
                    .filter(Objects::nonNull).toList();
            if (values.isEmpty()) throw new IllegalArgumentException("No training values for " + field);
            if (definition.type() == FeatureSchema.Type.CATEGORICAL) {
                var counts = new HashMap<Object,Integer>();
                for (Object value : values) counts.merge(value, 1, Integer::sum);
                String mode = definition.categories().get(0);
                for (String category : definition.categories()) {
                    if (counts.getOrDefault(category, 0) > counts.getOrDefault(mode, 0)) mode = category;
                }
                replacements.put(field, mode);
            } else {
                double[] sorted = values.stream().mapToDouble(v -> ((Number)v).doubleValue()).sorted().toArray();
                int middle = sorted.length / 2;
                replacements.put(field, (sorted[middle] + sorted[(sorted.length - 1) / 2]) / 2);
            }
        }
        return new FittedPreprocessor(schema, replacements);
    }
}
