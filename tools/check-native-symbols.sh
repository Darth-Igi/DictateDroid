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

# Anything that can open a connection: never, in any library.
network='^(socket|connect|bind|listen|accept|accept4|getaddrinfo|gethostbyname|gethostbyname2|getnameinfo|send|sendto|sendmsg|recv|recvfrom|recvmsg|curl_.*|SSL_.*)$'
# Anything that can start another program.
process='^(system|popen|execv|execve|execvp|execl|execlp|fork|vfork|posix_spawn|posix_spawnp)$'
# The one known exception: ggml prints a backtrace on a fatal error by starting gdb or lldb
# (ggml.c, ggml_print_backtrace). Neither exists on Android, and the app sets
# GGML_NO_BACKTRACE so the attempt is never made. Only these libraries, only these functions.
allowed_process_libraries='^(libggml-base\.so|libllm_jni\.so)$'
allowed_process='^(fork|execlp)$'

status=0
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
for apk in "$@"; do
    rm -rf "$work/lib"
    unzip -q -o "$apk" 'lib/*' -d "$work"
    while IFS= read -r library; do
        name="$(basename "$library")"
        imports=$("$nm" -D --undefined-only "$library" | awk '{print $NF}' | sed 's/@.*//')
        hits=$(echo "$imports" | grep -E "$network" || true)
        started=$(echo "$imports" | grep -E "$process" || true)
        if echo "$name" | grep -Eq "$allowed_process_libraries"; then
            started=$(echo "$started" | grep -Ev "$allowed_process" || true)
        fi
        if [ -n "$hits$started" ]; then
            echo "FORBIDDEN import in $(basename "$apk") $name: $(echo $hits $started)" >&2
            status=1
        else
            echo "ok  $(basename "$apk")  ${library#"$work"/}"
        fi
    done < <(find "$work/lib" -name '*.so' | sort)
done
exit $status
