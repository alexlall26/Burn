package burn;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Original CSV values. A missing field has no entry in rawValues. */
public record DataRow(int personId, BurnoutLabel observedLabel, Map<String, Object> rawValues) {
    public DataRow {
        Objects.requireNonNull(observedLabel);
        rawValues = Map.copyOf(rawValues);
        for (Object value : rawValues.values()) {
            if (!(value instanceof String || value instanceof Integer || value instanceof Double)) {
                throw new IllegalArgumentException("Unsupported CSV value: " + value);
            }
        }
    }

    public int getPersonId() { return personId; }
    public BurnoutLabel getObservedLabel() { return observedLabel; }
    public Optional<Object> getRawValue(String field) {
        return Optional.ofNullable(rawValues.get(field));
    }
}
