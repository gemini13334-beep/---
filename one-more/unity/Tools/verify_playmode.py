"""Require a successful ONE MORE run-loop smoke test in Unity's NUnit XML."""

import sys
from pathlib import Path
from xml.etree import ElementTree


SMOKE_TEST = "OneMore.PlayModeTests.RunLoopSmoke.DepotSprintRestoresBackupAfterSceneReload"


def verify(results):
    smoke_results = []
    for path in results.rglob("*.xml"):
        report = ElementTree.parse(path).getroot()
        if report.tag != "test-run":
            continue
        if report.get("result") != "Passed":
            raise ValueError(f"Unity Play Mode report did not pass: {path}")
        for case in report.iter("test-case"):
            if case.get("fullname") == SMOKE_TEST:
                smoke_results.append(case.get("result"))
    if not smoke_results or any(result != "Passed" for result in smoke_results):
        raise ValueError(f"No passing Play Mode result for {SMOKE_TEST}")
    print(f"Passed: {SMOKE_TEST}")


if __name__ == "__main__":
    try:
        verify(Path(sys.argv[1]))
    except (OSError, ValueError, ElementTree.ParseError) as error:
        sys.exit(f"ONE MORE Play Mode verification failed: {error}")
