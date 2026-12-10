package burn;
import java.util.*;
import static burn.BurnoutLabel.*;
public class TreeOracleCheck {
 static void ok(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
 int[][] g={{5,0,0},{0,1,0},{2,0,2},{4,0,1},{2,1,2},{2,2,2}};
 double[] ex={0,0,.5,.32,.64,2./3};
 for(int i=0;i<g.length;i++)ok(Math.abs(DecisionTreeTrainer.calculateGiniImpurity(g[i])-ex[i])<1e-9);
 var tree=new DecisionTree(new DecisionTree.SplitNode(0,6,new DecisionTree.LeafNode(HIGH),new DecisionTree.SplitNode(2,.5,new DecisionTree.LeafNode(LOW),new DecisionTree.LeafNode(MODERATE))));
 double[][] xs={{5.9,1,0,0},{6,1,0,0},{6.1,1,0,0},{8,1,0,0},{8,0,1,0},{8,0,0,1},{5,0,1,0}};
 BurnoutLabel[] ys={HIGH,HIGH,LOW,LOW,MODERATE,LOW,HIGH};
 for(int i=0;i<xs.length;i++)ok(tree.predictClass(xs[i])==ys[i]);
 int[][] votes={{1,1,3},{1,3,1},{3,1,1},{5,0,0},{2,1,2},{1,2,2},{1,1,1},{0,0,1},{4,3,3}};
 BurnoutLabel[] winners={HIGH,MODERATE,LOW,LOW,LOW,MODERATE,LOW,HIGH,LOW};
 for(int i=0;i<votes.length;i++){var trees=new ArrayList<DecisionTree>(); for(var label:BurnoutLabel.values())for(int j=0;j<votes[i][label.ordinal()];j++)trees.add(new DecisionTree(new DecisionTree.LeafNode(label)));var pred=new RandomForestPredictor(trees).predictBurnout(new double[]{7});ok(pred.label()==winners[i]);double sum=0;for(var label:BurnoutLabel.values()){double v=pred.voteFractions().get(label);ok(Math.abs(v-(double)votes[i][label.ordinal()]/trees.size())<1e-9);sum+=v;}ok(Math.abs(sum-1)<1e-9);}
 System.out.println("UT-05 6/6, UT-08 7/7, UT-09 9/9");
 }}
