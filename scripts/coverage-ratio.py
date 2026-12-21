#!/usr/bin/env python3
"""Print a module's LINE coverage ratio from its JaCoCo XML report (archive step: coverage ratchet).

    python3 scripts/coverage-ratio.py archforge-infrastructure      -> 0.23
    python3 scripts/coverage-ratio.py --self-test
"""

import sys
import xml.etree.ElementTree as ET


def ratio(xml_text: str) -> float:
    root = ET.fromstring(xml_text)
    counter = next(c for c in root.findall("counter") if c.get("type") == "LINE")
    missed, covered = int(counter.get("missed")), int(counter.get("covered"))
    return covered / (missed + covered)


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    if sys.argv[1] == "--self-test":
        sample = '<report name="m"><package name="p"><counter type="LINE" missed="9" covered="1"/></package>' \
                 '<counter type="INSTRUCTION" missed="1" covered="1"/><counter type="LINE" missed="3" covered="1"/></report>'
        assert f"{ratio(sample):.2f}" == "0.25", "must read the report-level LINE counter, not a package's"
        print("self-test ok")
        return 0
    report = sys.argv[1].rstrip("/") + "/build/reports/jacoco/test/jacocoTestReport.xml"
    with open(report, encoding="utf-8") as handle:
        print(f"{ratio(handle.read()):.2f}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
