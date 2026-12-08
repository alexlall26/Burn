package burn;

import java.util.*;

public class PredictionCheck {
    private static final BurnoutLabel L = BurnoutLabel.LOW, M = BurnoutLabel.MODERATE, H = BurnoutLabel.HIGH;

    public static void main(String[] args) {
        preprocessing();
        trees();
        votes();
        System.out.println("PASS: preprocessing, one-hot encoding, profile validation, bootstrap, Gini, recursive splits and voting.");
    }

    private static Dataset fixture(FeatureSchema schema, Double[] sleep, String[] remote) {
        var rows = new ArrayList<DataRow>();
        for (int i = 0; i < sleep.length; i++) {
            var raw = new HashMap<String,Object>();
            for (var field : schema.getPredictionFeatures()) {
                var def = schema.getDefinition(field);
                raw.put(field, def.categories().isEmpty() ? def.min() : def.categories().get(0));
            }
            if (sleep[i] == null) raw.remove("Sleep_Hours"); else raw.put("Sleep_Hours", sleep[i]);
            if (remote[i] == null) raw.remove("Remote_Work"); else raw.put("Remote_Work", remote[i]);
            rows.add(new DataRow(i + 1, L, raw));
        }
        return new Dataset(rows, schema);
    }

    private static void preprocessing() {
        var schema = new FeatureSchema();
        var train = fixture(schema, new Double[]{4.,6.,8.,10.,null}, new String[]{"Yes","No","No","Hybrid",null});
        var test = fixture(schema, new Double[]{10.,10.,null}, new String[]{"Yes","Yes",null});
        var preprocess = new FeaturePreprocessor();
        var fitted = preprocess.fitPreprocessor(train, schema);
        var matrix = fitted.encodeDataset(train);
        var columns = fitted.columns();
        int sleep = columns.indexOf("Sleep_Hours");
        int no = columns.indexOf("Remote_Work=No");
        require(columns.size() == 101 && !columns.contains("Burnout_Score"), "feature layout");
        var missing = fitted.encodeDataset(test).values()[2];
        close(missing[sleep], 7);
        close(missing[no], 1);
        close(missing[columns.indexOf("Remote_Work=Yes")], 0);
        close(missing[columns.indexOf("Remote_Work=Hybrid")], 0);
        require(test.rows().get(2).getRawValue("Sleep_Hours").isEmpty(), "raw missing value");
        require(Arrays.equals(matrix.values()[1], fitted.encodeUserInput(train.rows().get(1).rawValues())), "profile parity");
        expectFailure(() -> fitted.encodeUserInput(train.rows().get(4).rawValues()));
        var invalid = new HashMap<>(train.rows().get(0).rawValues());
        invalid.put("Remote_Work", "Sometimes");
        expectFailure(() -> fitted.encodeUserInput(invalid));
        var odd = fixture(schema, new Double[]{4.,6.,10.}, new String[]{"Yes","No",null});
        var tied = preprocess.fitPreprocessor(odd, schema).encodeDataset(test).values()[2];
        close(tied[sleep], 6);
        close(tied[no], 1);
        expectFailure(() -> preprocess.fitPreprocessor(fixture(schema, new Double[]{null}, new String[]{"No"}),schema));
    }

    private static void trees() {
        require(Arrays.equals(ForestTrainer.generateBootstrapSample(5,5,new Random(42)), new int[]{0,3,3,4,0}), "bootstrap indices");
        close(DecisionTreeTrainer.calculateGiniImpurity(new int[]{2,1,2}),0.64);
        close(DecisionTreeTrainer.calculateGiniImpurity(new int[]{2,2,2}),2./3);
        var data = new EncodedDataset(new double[][]{{4},{7},{8},{9},{6}}, new BurnoutLabel[]{H,M,L,L,H});
        var tree = new DecisionTreeTrainer(data).buildTree(new int[]{0,0,0,1,2,3},new Random(42));
        var root = (DecisionTree.SplitNode)tree.root();
        close(root.threshold(),5.5);
        close(((DecisionTree.SplitNode)root.right()).threshold(),7.5);
        double[] inputs = {5.4,5.5,5.6,7.4,7.5,7.6};
        BurnoutLabel[] expected = {H,H,M,M,M,L};
        for (int i = 0; i < inputs.length; i++) require(tree.predictClass(new double[]{inputs[i]}) == expected[i], "boundary " + inputs[i]);
        var tied = new EncodedDataset(new double[][]{{5},{5}}, new BurnoutLabel[]{H,L});
        var tieTree = new DecisionTreeTrainer(tied).buildTree(new int[]{0,1},new Random(42));
        require(tieTree.root().equals(new DecisionTree.LeafNode(L)), "no gain, tied majority");
        var numeric = new EncodedDataset(new double[][]{{4},{5},{7},{8}},new BurnoutLabel[]{H,H,L,L});
        var trained = new ForestTrainer().train(numeric,100,42);
        require(trained.predictBurnout(new double[]{4}).label()==H && trained.predictBurnout(new double[]{8}).label()==L, "trained forest");
    }

    private static void votes() {
        for (var counts : new int[][]{{2,1,2},{1,2,2},{1,1,1},{4,3,3},{0,0,1}}) {
            var trees = new ArrayList<DecisionTree>();
            var labels = BurnoutLabel.values();
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < counts[i]; j++) trees.add(new DecisionTree(new DecisionTree.LeafNode(labels[i])));
            }
            var result = new RandomForestPredictor(trees).predictBurnout(new double[]{7});
            BurnoutLabel expected = counts[0]>=counts[1] && counts[0]>=counts[2] ? L : counts[1]>=counts[2] ? M : H;
            require(result.label()==expected, "vote winner");
            for (int i=0; i<3; i++) close(result.voteFractions().get(labels[i]), counts[i]/(double)trees.size());
        }
    }

    private static void close(double actual, double expected) {
        require(Math.abs(actual-expected)<1e-9, "expected " + expected + ", got " + actual);
    }
    private static void require(boolean pass, String message) { if (!pass) throw new AssertionError(message); }
    private static void expectFailure(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected invalid input to be rejected");
    }
}
