#!/usr/bin/env bash
# Fails if a native library in an APK imports a function that could open a network
# connection or start another program. Third check of the hard requirement, next to the
# manifest policy task and check-apk-permissions.sh: without INTERNET permission a socket
# call would fail anyway, but no library of this app should even try.
#
# usage: tools/check-native-symbols.sh <llvm-nm> <apk>...
set -euo pipefail

nm="$1"; shift
[ "$#" -gt 0 ] || { echo "no APK given" >&2; exit 2; }

forbidden='^(socket|connect|bind|listen|accept|accept4|getaddrinfo|gethostbyname|gethostbyname2|getnameinfo|send|sendto|sendmsg|recv|recvfrom|recvmsg|curl_.*|SSL_.*|system|popen|execv|execve|execvp|execl|execlp|fork|vfork|posix_spawn|posix_spawnp)$'

status=0
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
for apk in "$@"; do
    rm -rf "$work/lib"
    unzip -q -o "$apk" 'lib/*' -d "$work"
    while IFS= read -r library; do
        hits=$("$nm" -D --undefined-only "$library" | awk '{print $NF}' | sed 's/@.*//' | grep -E "$forbidden" || true)
        if [ -n "$hits" ]; then
            echo "FORBIDDEN import in $(basename "$apk") $(basename "$library"): $(echo $hits)" >&2
            status=1
        else
            echo "ok  $(basename "$apk")  ${library#"$work"/}"
        fi
    done < <(find "$work/lib" -name '*.so' | sort)
done
exit $status
