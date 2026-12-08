package burn;

/** Internal training matrix. The encoder transfers ownership of its arrays. */
record EncodedDataset(double[][] values, BurnoutLabel[] labels) {
    EncodedDataset {
        if (values.length != labels.length) throw new IllegalArgumentException("Row/label count mismatch");
    }
}
