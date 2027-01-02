#!/usr/bin/env python3
"""One line per module from the unit suite's result XML, then each failing test.

    scripts/suite-summary.py [ROOT]

Read by scripts/full-suite.sh and CI's unit_tests.yml after `testDebugUnitTest`. A module with no
results prints zeros: its tests did not run. A module with two editions runs its tests in the Termux one,
and in the Trmx one those of what only that has.
"""
import glob
import os
import sys
import xml.etree.ElementTree as ET

MODULES = ('app', 'inapp-keyboard', 'terminal-emulator', 'terminal-view', 'termux-shared', 'x11-server')
MAX_FAILURES_SHOWN = 40

root = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
failed = []
for module in MODULES:
    tests = skipped = bad = 0
    with open(f'{root}/{module}/build.gradle') as f:
        task = 'testT*DebugUnitTest' if 'editions.gradle' in f.read() else 'testDebugUnitTest'
    for path in glob.glob(f'{root}/{module}/build/test-results/{task}/*.xml'):
        suite = ET.parse(path).getroot()
        tests += int(suite.get('tests'))
        skipped += int(suite.get('skipped'))
        bad += int(suite.get('failures')) + int(suite.get('errors'))
        for case in suite.iter('testcase'):
            for problem in list(case.findall('failure')) + list(case.findall('error')):
                first = (problem.get('message') or problem.text or '').strip().splitlines()[:1]
                failed.append(f"{case.get('classname')}.{case.get('name')}: {first[0][:200] if first else ''}")
    print(f'{module} tests {tests} skipped {skipped} failures {bad}')
for line in failed[:MAX_FAILURES_SHOWN]:
    print(f'FAILED {line}')
if len(failed) > MAX_FAILURES_SHOWN:
    print(f'... and {len(failed) - MAX_FAILURES_SHOWN} more')
