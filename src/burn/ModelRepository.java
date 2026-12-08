package burn;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Burn's versioned binary format. GZIP verifies the checksum at end of stream. */
public final class ModelRepository {
    private static final String MAGIC = "Burn model";
    private static final int FORMAT = 1;

    public void save(Path target, ModelBundle model) throws IOException {
        Path destination = target.toAbsolutePath();
        Path temporary = Files.createTempFile(destination.getParent(), ".burn-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                out.writeUTF(MAGIC);
                out.writeInt(FORMAT);
                out.writeUTF(model.modelVersion().toString());
                out.writeInt(model.correct);
                out.writeInt(model.evaluated);
                Dataset references = model.trainingReferences();
                FeatureSchema schema = references.schema();
                var headers = schema.headers();
                out.writeInt(headers.size());
                for (String name : headers) out.writeUTF(signature(schema.getDefinition(name)));
                for (String field : schema.getPredictionFeatures()) out.writeUTF(model.encoder.replacements().get(field).toString());
                out.writeInt(model.forest.trees().size());
                for (var tree : model.forest.trees()) writeNode(out, tree.root());
                out.writeInt(references.countRows());
                for (DataRow row : references.rows()) {
                    for (String name : headers) {
                        Object value = row.rawValues().get(name);
                        out.writeUTF(value == null ? "" : value.toString());
                    }
                }
            }
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public ModelBundle load(Path source) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(source))))) {
            if (!MAGIC.equals(in.readUTF()) || in.readInt() != FORMAT) throw new IOException("Unsupported Burn model format");
            UUID version = UUID.fromString(in.readUTF());
            int correct = in.readInt(), evaluated = in.readInt();
            var schema = new FeatureSchema();
            var headers = schema.headers();
            if (in.readInt() != headers.size()) throw new IOException("Incompatible field count");
            for (String name : headers) {
                if (!signature(schema.getDefinition(name)).equals(in.readUTF())) throw new IOException("Incompatible field: " + name);
            }
            var defaults = new LinkedHashMap<String,Object>();
            for (String name : schema.getPredictionFeatures()) {
                var field = schema.getDefinition(name);
                String value = in.readUTF();
                if (field.type() == FeatureSchema.Type.CATEGORICAL) defaults.put(name, field.parse(value));
                else {
                    // The median of two integer observations may be fractional.
                    double median = Double.parseDouble(value);
                    if (!Double.isFinite(median) || median < field.min() || median > field.max()) throw new IOException("Invalid median: " + name);
                    defaults.put(name, median);
                }
            }
            var encoder = new FittedPreprocessor(schema, defaults);
            int trees = in.readInt();
            if (trees != 100) throw new IOException("Expected a 100-tree Burn forest");
            var forest = new ArrayList<DecisionTree>(trees);
            for (int i = 0; i < trees; i++) forest.add(new DecisionTree(readNode(in, encoder.columns().size(), 0)));
            int count = in.readInt();
            if (count <= 0 || count > 50000) throw new IOException("Invalid reference count");
            var rows = new ArrayList<DataRow>(count);
            for (int i = 0; i < count; i++) {
                var raw = new HashMap<String,Object>();
                for (String name : headers) {
                    String value = in.readUTF();
                    if (!value.isEmpty()) raw.put(name, schema.getDefinition(name).parse(value));
                }
                if (!(raw.get("Person_ID") instanceof Integer id) || !(raw.get("Burnout_Risk") instanceof String label))
                    throw new IOException("Incomplete training reference");
                rows.add(new DataRow(id, BurnoutLabel.valueOf(label.toUpperCase(Locale.ROOT)), raw));
            }
            if (in.read() != -1) throw new IOException("Unexpected model contents");
            return new ModelBundle(version, encoder, new RandomForestPredictor(forest), new Dataset(rows,schema), correct,evaluated);
        } catch (IllegalArgumentException | ArithmeticException ex) {
            throw new IOException("Invalid Burn model data", ex);
        }
    }

    private static String signature(FeatureSchema.Definition field) {
        return String.join("|", field.name(), field.type().name(), Integer.toString(field.min()),
                Integer.toString(field.max()), Boolean.toString(field.predictor()), Boolean.toString(field.matching()),
                Boolean.toString(field.editable()), String.join(",", field.categories()));
    }

    private static void writeNode(DataOutputStream out, DecisionTree.TreeNode node) throws IOException {
        if (node instanceof DecisionTree.LeafNode leaf) {
            out.writeByte(0);
            out.writeUTF(leaf.label().name());
        } else {
            var split = (DecisionTree.SplitNode)node;
            out.writeByte(1);
            out.writeInt(split.feature());
            out.writeDouble(split.threshold());
            writeNode(out, split.left());
            writeNode(out, split.right());
        }
    }

    private static DecisionTree.TreeNode readNode(DataInputStream in, int width, int depth) throws IOException {
        if (depth > 512) throw new IOException("Invalid saved tree depth");
        int kind = in.readUnsignedByte();
        if (kind == 0) return new DecisionTree.LeafNode(BurnoutLabel.valueOf(in.readUTF()));
        if (kind != 1) throw new IOException("Invalid tree node");
        int feature = in.readInt();
        double threshold = in.readDouble();
        if (feature < 0 || feature >= width || !Double.isFinite(threshold)) throw new IOException("Invalid tree split");
        return new DecisionTree.SplitNode(feature, threshold, readNode(in,width,depth+1), readNode(in,width,depth+1));
    }
}
