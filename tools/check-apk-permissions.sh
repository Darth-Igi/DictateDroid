#!/usr/bin/env bash
# Fails if a built APK requests any permission outside the allow-list.
# Second, independent check of the hard requirement (the first is the Gradle task
# verify<Variant>ManifestPolicy): this one looks at the packaged artefact itself.
#
# usage: tools/check-apk-permissions.sh <aapt2> <apk>...
set -euo pipefail

aapt2="$1"; shift
[ "$#" -gt 0 ] || { echo "no APK given" >&2; exit 2; }

status=0
for apk in "$@"; do
    permissions=$("$aapt2" dump permissions "$apk" | sed -n "s/^uses-permission\(-sdk-23\)\{0,1\}: name='\([^']*\)'.*/\2/p" | sort -u)
    echo "$apk:"
    echo "$permissions" | sed 's/^/    /'
    while IFS= read -r permission; do
        [ -z "$permission" ] && continue
        case "$permission" in
            android.permission.RECORD_AUDIO) ;;
            *.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION) ;;
            *) echo "FORBIDDEN permission in $apk: $permission" >&2; status=1 ;;
        esac
    done <<< "$permissions"
done
exit $status
