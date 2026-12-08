package burn;

import java.util.Map;
import java.util.UUID;

public record PredictionSession(Map<String,Object> input, UUID modelVersion, RandomForestPredictor.Prediction result) {
    public PredictionSession {
        input = Map.copyOf(input);
    }
}
