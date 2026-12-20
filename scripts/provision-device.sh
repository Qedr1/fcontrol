#!/usr/bin/env bash
set -euo pipefail

[[ $# -eq 0 ]] || { echo "Usage: $0" >&2; exit 2; }
exec "$(dirname "${BASH_SOURCE[0]}")/deploy-dev_T15.sh" --provision
