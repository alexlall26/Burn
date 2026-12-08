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

The two checks exercise Assignment 3 UT-01. The last command reads your own CSV and prints accepted and rejected totals, the first ten errors, and training/test counts per label. Blank predictor values are retained until training-only imputation. Each input record occupies one line. The original CSV stays on disk unchanged.

## Run a prediction

After compilation, run the prediction checks and the offline prediction workflow.

```
java -cp out burn.PredictionCheck
java -Xmx1g -cp out burn.PredictProfile "path/to/dataset.csv" examples/profile.properties
```

Edit a copy of the sample properties file to supply all 32 predictors. The command fits medians and categorical modes on training records, encodes 101 columns, and trains 100 bootstrapped Java decision trees with seed 42. Each split considers 10 randomly selected columns. The program evaluates the held-out rows and only predicts the supplied profile after reaching 80% accuracy. Each invocation trains in memory.

On the original 50,000-row dataset, the forest classified 8,084 of 10,000 held-out rows correctly (80.84%). Always selecting Low would classify 5,074 correctly (50.74%). Rows below are observed labels and columns are predicted labels.

| Observed | Low | Moderate | High |
| --- | ---: | ---: | ---: |
| Low | 4,447 | 627 | 0 |
| Moderate | 491 | 2,190 | 275 |
| High | 0 | 523 | 1,447 |

Vote fractions describe agreement among trees. This educational model is evaluated on synthetic data.
