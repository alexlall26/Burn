package burn;

record DecisionTree(TreeNode root) {
    BurnoutLabel predictClass(double[] vector) { return root.predictClass(vector); }

    sealed interface TreeNode permits LeafNode, SplitNode {
        BurnoutLabel predictClass(double[] vector);
    }
    record LeafNode(BurnoutLabel label) implements TreeNode {
        public BurnoutLabel predictClass(double[] vector) { return label; }
    }
    record SplitNode(int feature, double threshold, TreeNode left, TreeNode right) implements TreeNode {
        public BurnoutLabel predictClass(double[] vector) {
            return (vector[feature] <= threshold ? left : right).predictClass(vector);
        }
    }
}
