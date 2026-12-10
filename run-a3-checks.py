"""Run from any directory with Python 3 and a Java 21 JDK. Arguments: original CSV, approved Burn.burn."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

if len(sys.argv) != 3:
    raise SystemExit('Usage: python run-a3-checks.py "dataset.csv" "Burn.burn"')
csv, approved = (Path(value).resolve(strict=True) for value in sys.argv[1:])
src = Path(__file__).resolve().parent
java = shutil.which('java')
if not java:
    raise SystemExit('Install a Java 21 JDK to run the tests.')

with tempfile.TemporaryDirectory() as tmp:
    build = Path(tmp)
    classes = build / 'classes'
    classes.mkdir()
    sources = sorted((src / 'code/burn').glob('*.java')) + sorted((src / 'tests/burn').glob('*.java'))
    subprocess.run([java, '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-encoding', 'UTF-8',
                    '-d', str(classes), *map(str, sources)], check=True)
    for image in (src / 'code/burn').glob('*.png'):
        shutil.copy2(image, classes / 'burn' / image.name)

    def run(name, *args):
        print('\nRunning ' + name, flush=True)
        subprocess.run([java, '-ea', '-Xmx2g', '-Djava.awt.headless=true', '-cp', str(classes),
                        'burn.' + name, *map(str, args)], cwd=src, check=True)

    for name in ('LoaderCheck', 'PartitionCheck', 'PredictionCheck', 'ModelPersistenceCheck', 'TreeOracleCheck',
                 'ComputationalCases', 'ComparisonWorkflowCheck', 'PlanSearchCheck', 'PlanningWorkflowCheck',
                 'PlanBoundariesCheck', 'TrainingWorkflowCheck', 'SupersededPredictionCheck', 'ScreenCases'):
        run(name)
    run('DesktopCheck', approved)
    run('EmptyComparisonCheck', approved)
    target = build / 'publication.burn'
    shutil.copy2(approved, target)
    run('PredictProfile', '--save', csv, target)
    run('PublicationCheck', csv, target)
    print('\nAll automated check programs exited successfully.', flush=True)
