"""Where the private drill library is: next to this repository, or where DRILL_LIBRARY says."""
import os
import pathlib

REPO = pathlib.Path(__file__).resolve().parent.parent
LIB = pathlib.Path(os.environ.get('DRILL_LIBRARY') or REPO.parent / 'Drill-Library').expanduser().resolve()
WORK = LIB / 'rifle'  # marks, data, weights and runs: never in this repository, which is public
