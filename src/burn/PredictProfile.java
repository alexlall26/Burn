package burn;

import java.nio.file.*;
import java.util.*;

/** Offline SR1 entry point. Optional second argument is a properties file containing the 32 predictors. */
public final class PredictProfile {
    public static void main(String[] args) throws Exception {
        var repository = new ModelRepository();
        if (args.length == 3 && args[0].equals("--load")) {
            predict(repository.load(Path.of(args[1])), Path.of(args[2]));
        } else if (args.length == 3 && args[0].equals("--save")) {
            Path csv = Path.of(args[1]), destination = Path.of(args[2]);
            if (Files.exists(destination) && Files.isSameFile(csv, destination))
                throw new IllegalArgumentException("Choose a model path separate from the CSV");
            repository.save(destination, train(csv));
        } else if (args.length >= 1 && args.length <= 2 && !args[0].startsWith("--")) {
            var model = train(Path.of(args[0]));
            if (args.length == 2) predict(model, Path.of(args[1]));
        } else throw new IllegalArgumentException("Expected dataset.csv [profile.properties], --save dataset.csv model.burn, or --load model.burn profile.properties");
    }

    static ModelBundle train(Path csv) throws Exception {
        var schema = new FeatureSchema();
        var load = new DatasetRepository().loadDataset(csv, schema);
        var data = load.dataset().orElseThrow(() -> new IllegalArgumentException(load.report().errors().toString()));
        var split = new DataPartitioner().splitDataset(data, 0.20, 42);
        var encoder = new FeaturePreprocessor().fitPreprocessor(split.train(), schema);
        var forest = new ForestTrainer().train(encoder.encodeDataset(split.train()), 100, 42);
        var test = encoder.encodeDataset(split.test());
        int[][] confusion = new int[3][3];
        int correct = 0;
        for (int i = 0; i < test.values().length; i++) {
            var actual = test.labels()[i];
            var predicted = forest.predictBurnout(test.values()[i]).label();
            confusion[actual.ordinal()][predicted.ordinal()]++;
            if (predicted == actual) correct++;
        }
        double accuracy = correct / (double)test.labels().length;
        System.out.printf("Held-out accuracy: %d/%d (%.2f%%)%n", correct, test.labels().length, accuracy * 100);
        for (var row : confusion) System.out.println(Arrays.toString(row));
        if (accuracy < 0.80) throw new IllegalStateException("ACCURACY_NOT_MET");
        return new ModelBundle(UUID.randomUUID(), encoder, forest, split.train(), correct, test.labels().length);
    }

    private static void predict(ModelBundle model, Path file) throws Exception {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(file)) { properties.load(reader); }
        var profile = new HashMap<String,String>();
        for (String field : properties.stringPropertyNames()) profile.put(field, properties.getProperty(field));
        System.out.println(model.predict(profile));
    }
}
