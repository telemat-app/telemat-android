#!/usr/bin/env bash
# Copyright (c) 2027 Vsevolod Hulchuk.
#
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
# Please see LICENSE files in the repository root for full details.

# The unit tests of every module Telemat changes: tools/telemat/check.sh [module…], e.g. features/home/impl.
# All of them pass; a failure is news. Which feature is where: telemat/README.md in telemat-web.
set -uo pipefail
cd "$(dirname "$0")/../.."
MODULES=(
  libraries/matrix/api libraries/matrix/impl libraries/matrixui libraries/eventformatter/impl
  libraries/mediaupload/impl libraries/mediaviewer/impl libraries/push/impl
  features/home/impl features/messages/impl features/call/impl features/preferences/impl features/login/impl
  features/startchat/impl features/invitepeople/impl features/roomdetails/impl features/roomdetailsedit/impl
  features/share/impl features/forward/impl
)
[ $# -gt 0 ] && MODULES=("$@")
tasks=()
for module in "${MODULES[@]}"; do tasks+=(":${module//\//:}:testDebugUnitTest"); done
./gradlew "${tasks[@]}" --continue --console=plain | grep -E "^e: |FAILED|BUILD"
python3 - "${MODULES[@]}" <<'P'
import glob, sys
import xml.etree.ElementTree as E

bad = 0
for module in sys.argv[1:]:
    cases = [c for f in glob.glob(f"{module}/build/test-results/testDebugUnitTest/*.xml") for c in E.parse(f).getroot().iter("testcase")]
    failed = [c for c in cases if c.find("failure") is not None]
    bad += len(failed) or not cases
    print("✗" if failed or not cases else "✓", module, f"{len(cases) - len(failed)} passed")
    for c in failed:
        print("   ", c.get("classname").split(".")[-1], ">", c.get("name"))
sys.exit(1 if bad else 0)
P
