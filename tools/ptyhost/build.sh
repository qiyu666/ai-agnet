#!/bin/sh
# 构建 ptyhost（静态 aarch64）并放入 jniLibs。
# 需在 aarch64 Linux 环境（如 DSH Ubuntu）执行：
set -e
cd "$(dirname "$0")"
gcc -static -O2 -s -o ptyhost ptyhost.c
cp ptyhost ../../app/src/main/jniLibs/arm64-v8a/libptyhost.so
echo OK
