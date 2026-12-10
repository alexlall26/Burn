package burn;

import java.util.*;
import static burn.BurnoutLabel.*;
import burn.DecisionTree.*;

public final class ComputationalCases {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static void close(double a, double b) { check(Math.abs(a-b)<1e-9,a+" != "+b); }
    static final FeatureSchema schema = new FeatureSchema();
    static final LeafNode low = new LeafNode(LOW), mid = new LeafNode(MODERATE), high = new LeafNode(HIGH);
    static EncodedDataset column(double[] values, BurnoutLabel... labels) {
        return new EncodedDataset(Arrays.stream(values).mapToObj(v->new double[]{v}).toArray(double[][]::new),labels);
    }
    static Dataset rows(Double[] sleeps, String[] remote, BurnoutLabel[] labels) {
        var rows = new ArrayList<DataRow>();
        for (int i=0;i<sleeps.length;i++) {
            var raw = new HashMap<String,Object>();
            for (String field:schema.getPredictionFeatures()) {
                var d=schema.getDefinition(field);
                raw.put(field,d.categories().isEmpty()?d.min():d.categories().get(0));
            }
            if (sleeps[i]==null) raw.remove("Sleep_Hours"); else raw.put("Sleep_Hours",sleeps[i]);
            if (remote[i]==null) raw.remove("Remote_Work"); else raw.put("Remote_Work",remote[i]);
            rows.add(new DataRow(i+1,labels[i],raw));
        }
        return new Dataset(rows,schema);
    }
    static void encoding() {
        var train=rows(new Double[]{4.,6.,8.,10.,null},new String[]{"Yes","No","No","Hybrid",null},new BurnoutLabel[]{HIGH,MODERATE,LOW,LOW,HIGH});
        var fitted=new FeaturePreprocessor().fitPreprocessor(train,schema);
        var test=rows(new Double[]{10.,10.,null},new String[]{"Yes","Yes",null},new BurnoutLabel[]{LOW,MODERATE,HIGH});
        var encoded=fitted.encodeDataset(train);
        double[][] expected={{4,1,0,0},{6,0,1,0},{8,0,1,0},{10,0,0,1},{7,0,1,0},{7,0,1,0}};
        var columns=List.of("Sleep_Hours","Remote_Work=Yes","Remote_Work=No","Remote_Work=Hybrid");
        for(int i=0;i<6;i++) {
            var vector=i==5?fitted.encodeDataset(test).values()[2]:encoded.values()[i];
            check(vector.length==101,"width");
            for(int j=0;j<4;j++) close(vector[fitted.columns().indexOf(columns.get(j))],expected[i][j]);
        }
        check(Arrays.equals(encoded.labels(),new BurnoutLabel[]{HIGH,MODERATE,LOW,LOW,HIGH}),"labels");
        check(Arrays.equals(encoded.values()[1],fitted.encodeUserInput(train.rows().get(1).rawValues())),"user vector");
        check(!train.rows().get(4).rawValues().containsKey("Remote_Work") && !test.rows().get(2).rawValues().containsKey("Sleep_Hours"),"preserve raw");
    }
    static void bootstrap() {
        for(int repeat=0;repeat<2;repeat++)
            check(Arrays.equals(ForestTrainer.generateBootstrapSample(5,5,new Random(42)),new int[]{0,3,3,4,0}),"seed");
        for(int size:new int[]{1,5})
            check(Arrays.equals(ForestTrainer.generateBootstrapSample(1,size,new Random(42)),new int[size]),"one row");
        int[] widths={1,3,4,100,101},wanted={1,1,2,10,10};
        for(int i=0;i<widths.length;i++) check(DecisionTreeTrainer.featuresPerSplit(widths[i])==wanted[i],"feature count");
    }
    static void split(EncodedDataset data,int[] features,int feature,double threshold,double gain) {
        int[] counts=new int[3],rows=new int[data.labels().length];
        for(int i=0;i<rows.length;i++){rows[i]=i;counts[data.labels()[i].ordinal()]++;}
        var best=new DecisionTreeTrainer(data).findBestSplit(rows,counts,features);
        if(feature<0){check(best==null,"no split");return;}
        check(best.feature()==feature,"split feature");close(best.threshold(),threshold);close(best.gain(),gain);
    }
    static void splits() {
        int[] f={0};
        split(column(new double[]{4,5,7,8},HIGH,HIGH,LOW,LOW),f,0,6,.5);
        var smoking=new EncodedDataset(new double[][]{{1,0},{1,0},{0,1},{0,1}},new BurnoutLabel[]{LOW,LOW,HIGH,HIGH});
        split(smoking,new int[]{0,1},0,.5,.5);split(smoking,new int[]{1,0},0,.5,.5);
        split(new EncodedDataset(new double[][]{{1,0,0},{0,1,0},{0,0,1}},new BurnoutLabel[]{LOW,HIGH,LOW}),new int[]{0,1,2},1,.5,4./9);
        split(column(new double[]{5,5,5},LOW,MODERATE,HIGH),f,-1,0,0);
        split(column(new double[]{4,6,8},LOW,LOW,LOW),f,-1,0,0);
        split(column(new double[]{4,6,8},LOW,HIGH,LOW),f,0,5,1./9);
    }
    static void leaf(EncodedDataset d,int[] ids,LeafNode wanted) {
        var tree=new DecisionTreeTrainer(d).buildTree(ids,new Random(42));
        check(tree.root().equals(wanted)&&tree.predictClass(new double[]{5})==wanted.label(),"leaf");
    }
    static void recursion() {
        var d=column(new double[]{4,7,8,9,6},HIGH,MODERATE,LOW,LOW,HIGH);
        var tree=new DecisionTreeTrainer(d).buildTree(new int[]{0,0,0,1,2,3},new Random(42));
        check(tree.root().equals(new SplitNode(0,5.5,high,new SplitNode(0,7.5,mid,low))),"node-local structure");
        double[] xs={5.4,5.5,5.6,7.4,7.5,7.6};BurnoutLabel[] ys={HIGH,HIGH,MODERATE,MODERATE,MODERATE,LOW};
        for(int i=0;i<xs.length;i++)check(tree.predictClass(new double[]{xs[i]})==ys[i],"boundary");
        leaf(d,new int[]{2,3},low);leaf(d,new int[]{1},mid);
        leaf(column(new double[]{5,5,5},HIGH,HIGH,LOW),new int[]{0,1,2},high);
        leaf(column(new double[]{5,5},HIGH,LOW),new int[]{0,1},low);
    }
    static void metrics() {
        var model=new RandomForestPredictor(List.of(new DecisionTree(new SplitNode(0,6,high,new SplitNode(0,7.5,mid,low)))));
        var r=ModelEvaluator.evaluateModel(model,column(new double[]{4,5,5.5,6.5,7,8,9,10},HIGH,MODERATE,HIGH,LOW,MODERATE,LOW,MODERATE,LOW));
        check(r.correct()==5 && r.total()==8 && Arrays.deepEquals(r.confusion(),new int[][]{{2,1,0},{1,1,1},{0,0,2}}),"fixture H");
        close(r.accuracy(),.625);
        check(r.precision().equals(Map.of(LOW,2./3,MODERATE,.5,HIGH,2./3)),"precision");
        check(r.recall().equals(Map.of(LOW,2./3,MODERATE,1./3,HIGH,1.)),"recall");
        close(ModelEvaluator.evaluateModel(model,column(new double[]{8,7,4},LOW,MODERATE,HIGH)).accuracy(),1);
        close(ModelEvaluator.evaluateModel(model,column(new double[]{8,7,4},MODERATE,HIGH,LOW)).accuracy(),0);
        close(ModelEvaluator.evaluateModel(model,column(new double[]{4},HIGH)).accuracy(),1);
        var absent=ModelEvaluator.evaluateModel(model,column(new double[]{8,9},LOW,MODERATE));
        close(absent.accuracy(),.5); close(absent.recall().get(MODERATE),0);
        check(!absent.precision().containsKey(MODERATE)&&!absent.recall().containsKey(HIGH),"undefined metrics");
    }
    static void quartiles(Double[] values,double... expected) {
        var remote=new String[values.length];Arrays.fill(remote,"No");
        var labels=new BurnoutLabel[values.length];Arrays.fill(labels,HIGH);
        var raw=rows(values,remote,labels);
        var encoder=new FeaturePreprocessor().fitPreprocessor(rows(new Double[]{6.},new String[]{"No"},new BurnoutLabel[]{HIGH}),schema);
        try {
            var model=new ModelBundle(UUID.randomUUID(), encoder,new RandomForestPredictor(List.of(new DecisionTree(high))),raw,1,1);
            var q=model.referenceStatistics().get("Sleep_Hours");check(expected.length==4,"missing accepted");
            close(q.range(),expected[0]);close(q.q1(),expected[1]);close(q.median(),expected[2]);close(q.q3(),expected[3]);
        } catch(IllegalArgumentException ex){check(expected.length==0 && ex.getMessage().contains("Sleep_Hours"),"unexpected statistics failure");}
    }
    public static void main(String[] args) {
        encoding();bootstrap();splits();recursion();metrics();
        quartiles(new Double[]{4.,6.,8.,10.,null},6,5.5,7,8.5);quartiles(new Double[]{4.,6.,10.},6,5,6,8);
        quartiles(new Double[]{8.,4.,10.,6.},6,5.5,7,8.5);quartiles(new Double[]{6.,6.,6.},0,6,6,6);
        quartiles(new Double[]{8.},0,8,8,8);quartiles(new Double[]{null});
        System.out.println("PASS UT-03 UT-04 UT-06 UT-07 UT-10 UT-11");
    }
}
