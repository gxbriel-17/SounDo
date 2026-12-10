#!/usr/bin/env python3
"""Unified CLI, preserving V3 entry points."""
import sys
import quality, advanced, integration, diagnostics
OLD={'analyze','manifest','profiles','compare','verify','device-plan','performance','evidence'}
NEW={'frames','series','source','assets','save','screenshot','test-reports','aggregate','perfetto-export'}
INTEGRATION={'build','config-audit','manifest-policy','bundle','dependencies'}
DIAGNOSTICS={'gfxinfo','logcat','latency','report-compare','report-html'}
if __name__=='__main__':
    if len(sys.argv)<2 or sys.argv[1] in ('-h','--help'):
        print('GXBRIEL Android Quality Kit 4.0\nUsage: python quality4.py COMMAND --help\nCommands: '+', '.join(sorted(OLD|NEW|INTEGRATION|DIAGNOSTICS)));sys.exit(0)
    if sys.argv[1] not in OLD|NEW|INTEGRATION|DIAGNOSTICS:print('Unknown command',file=sys.stderr);sys.exit(3)
    sys.exit((quality if sys.argv[1] in OLD else advanced if sys.argv[1] in NEW else integration if sys.argv[1] in INTEGRATION else diagnostics).main(sys.argv[1:]))
