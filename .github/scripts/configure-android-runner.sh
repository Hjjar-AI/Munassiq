#!/usr/bin/env bash
set -euo pipefail

cpus=$(nproc)
memory_kib=$(awk '/^MemTotal:/ {print $2}' /proc/meminfo)
workers=2
heap_mib=3072
if (( memory_kib >= 10 * 1024 * 1024 )); then
  workers=4
  heap_mib=4096
fi
if (( cpus < workers )); then
  workers=$cpus
fi

gradle_home=${GRADLE_USER_HOME:-"$HOME/.gradle"}
mkdir -p "$gradle_home"
cat >> "$gradle_home/gradle.properties" <<EOF

org.gradle.workers.max=$workers
org.gradle.jvmargs=-Xmx${heap_mib}m -XX:ActiveProcessorCount=$workers -Dfile.encoding=UTF-8
org.gradle.vfs.watch=false
kotlin.compiler.execution.strategy=in-process
EOF
printf 'Runner has %s CPUs and %s MiB RAM. Gradle can use %s workers and a %s MiB heap.\n' \
  "$cpus" "$((memory_kib / 1024))" "$workers" "$heap_mib"
