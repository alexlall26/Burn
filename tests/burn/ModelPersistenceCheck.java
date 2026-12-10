package burn;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.SwingUtilities;

public class ModelPersistenceCheck {
    public static void main(String[] args) throws Exception {
        var properties = new Properties();
        try (var in = Files.newBufferedReader(Path.of("examples/profile.properties"))) { properties.load(in); }
        var schema = new FeatureSchema();
        var profile = new HashMap<String,Object>();
        for (String name : properties.stringPropertyNames())
            profile.put(name, schema.getDefinition(name).parse(properties.getProperty(name)));
        var rows = new ArrayList<DataRow>();
        for (int i = 0; i < 3; i++) {
            var raw = new HashMap<>(profile);
            raw.put("Person_ID", i + 1);
            raw.put("Burnout_Risk", i == 0 ? "High" : "Low");
            raw.put("AI_Wellness_Recommendation", "Improve Sleep");
            raw.put("Age", 30 + i);
            if (i == 2) raw.remove("Age");
            rows.add(new DataRow(i+1,i==0 ? BurnoutLabel.HIGH : BurnoutLabel.LOW,raw));
        }
        var dataset = new Dataset(rows,schema);
        var encoder = new FeaturePreprocessor().fitPreprocessor(dataset,schema);
        var low = new DecisionTree.LeafNode(BurnoutLabel.LOW);
        var high = new DecisionTree.LeafNode(BurnoutLabel.HIGH);
        var tree = new DecisionTree(new DecisionTree.SplitNode(encoder.columns().indexOf("Age"),30.5,low,high));
        var forest = new RandomForestPredictor(Collections.nCopies(100,tree));
        var model = new ModelBundle(UUID.randomUUID(),encoder,forest,dataset,8,10);
        Path file = Files.createTempFile("burn-roundtrip-", ".burn");
        var repository = new ModelRepository();
        try {
            repository.save(file,model);
            var finished = new CompletableFuture<ModelBundle>();
            var worker = new SwingModelLoader(file, loaded -> {
                if (SwingUtilities.isEventDispatchThread()) finished.complete(loaded);
                else finished.completeExceptionally(new AssertionError("Wrong Swing thread"));
            }, finished::completeExceptionally);
            worker.execute();
            var loaded = finished.get(10,TimeUnit.SECONDS);
            require(worker.get() == loaded);
            require(model.modelVersion().equals(loaded.modelVersion()));
            require(loaded.trainingReferences().rows().equals(rows));
            require(loaded.referenceStatistics().equals(model.referenceStatistics()));
            require(loaded.referenceStatistics().get("Age").q1() == 30.25);
            require(loaded.encoder.columns().equals(encoder.columns()));
            require(Arrays.deepEquals(loaded.encoder.encodeDataset(dataset).values(),encoder.encodeDataset(dataset).values()));
            var bytes = Files.readAllBytes(file);
            Files.write(file,Arrays.copyOf(bytes,bytes.length-4));
            try {
                repository.load(file);
                throw new AssertionError("Truncated model accepted");
            } catch (IOException expected) { }
            Files.delete(file);
            for (int age : new int[]{30,31}) {
                profile.put("Age",age);
                require(model.predict(profile).equals(loaded.predict(profile)));
            }
        } finally { Files.deleteIfExists(file); }
        System.out.println("PASS: Swing callback, model version, references, quartiles, missing-value encoding, votes and corrupt file rejection.");
    }

    private static void require(boolean pass) {
        if (!pass) throw new AssertionError();
    }
}
