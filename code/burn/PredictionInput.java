package burn;

import java.util.*;

final class PredictionInput {
    static final class Invalid extends IllegalArgumentException {
        final Map<String,String> errors;
        Invalid(Map<String,String> errors) {
            super("INVALID_INPUT: " + errors.keySet());
            this.errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
        }
    }

    static Map<String,Object> parse(FeatureSchema schema, Map<String,?> input) {
        var parsed = new LinkedHashMap<String,Object>();
        var errors = new LinkedHashMap<String,String>();
        for (String name : schema.getPredictionFeatures()) {
            Object raw = input.get(name);
            var def = schema.getDefinition(name);
            if (raw == null || raw.toString().isBlank()) {
                errors.put(name,"Required");
            } else {
                try { parsed.put(name,def.parse(raw.toString().strip())); }
                catch (IllegalArgumentException | ArithmeticException e) {
                    errors.put(name,def.type()==FeatureSchema.Type.INTEGER ?
                            "Enter a whole number in range." : "Enter a value in range.");
                }
            }
        }
        if (!errors.isEmpty()) throw new Invalid(errors);
        if (!parsed.keySet().containsAll(input.keySet())) throw new IllegalArgumentException("Unexpected profile field");
        return Map.copyOf(parsed);
    }
}
