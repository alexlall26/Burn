# Burn

## Open Burn on Windows (64-bit)

Choose **Code → Download ZIP** on GitHub, select **Extract All** in File Explorer, and open the extracted folder containing this README. Double-click **Burn.exe**. The first launch unpacks the included Java runtime, trained model, and application into your local app cache. Keep the accompanying `windows` folder beside the launcher.

Burn is a Java course project using a synthetic burnout dataset. The current implementation reads and validates the 40-column CSV, preserves original values and splits accepted records by observed risk. It reserves 20% per class (rounded) using seed 42.

The Java classifier is in `code/burn/`. Unit, component, and Swing system checks are in `tests/burn/`. The full suite uses the original CSV and an approved model. See the A3 test commands below.

## Compile and run

From the project root with JDK 17 or newer:

```
mkdir out
javac -d out code/burn/*.java tests/burn/*.java
# Copy the four mascot PNGs after compiling (Windows Command Prompt)
copy code\burn\*.png out\burn\
# On macOS or Linux, use: cp code/burn/*.png out/burn/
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

Edit a copy of the sample properties file to supply all 32 predictors. The command fits medians and categorical modes on training records, encodes 101 columns, and trains 100 bootstrapped Java decision trees with seed 42. Each split considers 10 randomly selected columns. The program evaluates the held-out rows and only predicts the supplied profile after reaching 80% accuracy. The dataset-based command trains in memory. The saved-model command below skips training.

On the original 50,000-row dataset, the forest classified 8,084 of 10,000 held-out rows correctly (80.84%). Always selecting Low would classify 5,074 correctly (50.74%). Rows below are observed labels and columns are predicted labels.

| Observed | Low | Moderate | High |
| --- | ---: | ---: | ---: |
| Low | 4,447 | 627 | 0 |
| Moderate | 491 | 2,190 | 275 |
| High | 0 | 523 | 1,447 |

Vote fractions describe agreement among trees. This educational model is evaluated on synthetic data.

## Train once and reuse a saved model

```
java -Xmx1g -cp out burn.PredictProfile --save "path/to/dataset.csv" Burn.burn
java -Xmx1g -cp out burn.PredictProfile --load Burn.burn examples/profile.properties
java -cp out burn.ModelPersistenceCheck
```

Saving requires held-out accuracy of at least 80%. A completed temporary file atomically replaces the destination. Loading checks the file format, schema and checksum. The bundle contains the fitted encoder, forest, model version, evaluation counts and original training references. Numeric ranges and quartiles are calculated once from those references when the bundle opens.

At Swing startup, execute one worker and pass the returned model to each controller:

```java
new SwingModelLoader(modelPath, model -> {
    // Construct the application's controllers with this same ModelBundle.
}, error -> JOptionPane.showMessageDialog(frame, error.getMessage())).execute();
```

The worker loads off the event thread. Its callbacks run on the event thread. Use `model.predict(profile)` for the baseline and candidate profiles, `model.trainingReferences()` for lower-risk profile selection, and `model.referenceStatistics()` for matching ranges and lifestyle quartiles. The same instance can serve concurrent read-only requests.

## Launch the Swing prediction screen

Compile as above, then launch from the project root:

```
java -cp out burn.BurnApp Burn.burn
```

Enter all 32 fields across the four expandable sections and select **Predict**. Editing any value clears the current prediction. To reproduce the desktop check with the approved model, run:

```
java -cp out burn.DesktopCheck Burn.burn
```

The check fills the Swing controls with the example profile, verifies displayed votes, submits two invalid fields, and checks the lower-risk matcher against Assignment 3 fixture J.

After a successful prediction, open **Compare Profiles**. It shows up to three training profiles with strictly lower recorded risk, ordered by similarity across the 14 matching fields. The user's risk is predicted and the reference risks and recommendations come from the original records. Editing the form clears the comparison until a new prediction is submitted.

After prediction, open **Lifestyle Plan**. Lock any of the eight editable factors or adjust their limits, then select **Find plan**. Burn tests rounded training quartiles, completing each change count before trying the next (up to three). Among plans with the fewest changes, it prefers the smallest total range-normalized adjustment, then the lowest weighted model vote, then field and target order. Editing the prediction or limits clears stale results.

## Measure desktop response time (AT-02)

On the designated Windows PC, place the approved model beside this README and run
`.\check-timing.cmd` in PowerShell. Select the original 40-column CSV when prompted,
or pass its quoted path. Leave the Swing window visible until the runner finishes.
It checks 30 predictions, 30 freshly computed comparisons and 30 complete plan searches.
The text report beside the launcher records the selected held-out IDs, inputs, constraints,
times, statuses and slowest runs. Each prediction must take at most 3 seconds and each
comparison or plan at most 10 seconds. Model loading and typing are outside the timers.
For a rehearsal using only the included High-risk profile, run `.\check-timing.cmd --example`.

## Run the Assignment 3 computational and Swing checks

From the repository root, use a Java 21 JDK:

```
java tests/RunA3Checks.java "path/to/mental_health_burnout_prediction_dataset.csv" "path/to/Burn/app/Burn.burn"
```

The runner compiles the sources in a temporary directory, loads the supplied model,
and exercises the Swing panels in headless mode. It also retrains from the original
CSV and tests publication to a temporary copy. The intentionally weak training fixture
should score 1/3 and its publication should be rejected. The runner stops at the first error.
