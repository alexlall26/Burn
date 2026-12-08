# Burn

Burn is a Java course project using a synthetic burnout dataset. The current implementation reads and validates the 40-column CSV, preserves original values and splits accepted records by observed risk. It reserves 20% per class (rounded) using seed 42.

## Compile and run

From the project root with JDK 17 or newer:

```
mkdir out
javac -d out src/burn/*.java test/burn/*.java
java -cp out burn.PartitionCheck
java -cp out burn.LoaderCheck
java -cp out burn.InspectDataset "path/to/dataset.csv"
```

The two checks exercise Assignment 3 UT-01. The last command reads your own CSV and prints accepted and rejected totals, the first ten errors, and training/test counts per label. Blank predictor values are retained for training-only imputation in the next stage. Each input record occupies one line. The original CSV stays on disk unchanged.
