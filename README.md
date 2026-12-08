# Burn

First Java component for the Burn course project. DataPartitioner groups original records by burnout risk, shuffles each group with a seeded generator, and holds out the rounded test fraction per group. The project uses 20% and seed 42.

## Run the first check

From the project root with JDK 17 or newer, run these commands.

```
mkdir out
javac -d out src/burn/*.java test/burn/*.java
java -cp out burn.PartitionCheck
```

The check uses the IDs and labels from Assignment 3 fixture P. It covers the partition portion of UT-01. CSV parsing and the 40-column feature schema are the next implementation step.
