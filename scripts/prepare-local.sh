#!/bin/sh
# Prepare the verified Apple Silicon workstation from the repository root.
set -eu
test -f scripts/local-paper.py && test -f frontend/package-lock.json || { echo 'Run this from the QuantEdge repository root.' >&2; exit 1; }
test "$(uname -sm)" = "Darwin arm64" || { echo 'This preparation script supports Apple Silicon macOS.' >&2; exit 1; }

repo=$(pwd -P)
tools_dir="$repo/.tmp/tools"
mkdir -p "$tools_dir" "$repo/.tmp/tmp" "$repo/.tmp/home" "$repo/.tmp/maven" "$repo/.tmp/cache/npm"
if [ "${QE_PREPARE_ISOLATED:-}" != 1 ]; then
    exec env -i PATH=/usr/bin:/bin:/usr/sbin:/sbin HOME="$repo/.tmp/home" TMPDIR="$repo/.tmp/tmp" \
        LC_ALL=C QE_PREPARE_ISOLATED=1 QUANTEDGE_LOCAL_PAPER=true /bin/sh scripts/prepare-local.sh
fi

download() {
    archive="$tools_dir/$1"
    if [ ! -f "$archive" ]; then
        curl -q -fLsS --retry 2 "$2" -o "$archive.part"
        printf '%s  %s\n' "$3" "$archive.part" | shasum -a 256 -c -
        mv "$archive.part" "$archive"
    else
        printf '%s  %s\n' "$3" "$archive" | shasum -a 256 -c -
    fi
}
node_name=node-v22.15.0-darwin-arm64
pg_pkg=embedded-postgres-binaries-darwin-arm64v8
download jdk.tar.gz https://corretto.aws/downloads/resources/21.0.13.1.2/amazon-corretto-21.0.13.1.2-macosx-aarch64.tar.gz 3e566c5b2760dc4f2199ac68b09a1b7c5381f228a336f3514a1aad4c113d474a
download pg.jar "https://repo.maven.apache.org/maven2/io/zonky/test/postgres/$pg_pkg/15.13.0/$pg_pkg-15.13.0.jar" e375dd68ba4d199801c88534ed907a72a99d22e1ca2ca563842d8f965c660d1d
download "$node_name.tar.gz" "https://nodejs.org/dist/v22.15.0/$node_name.tar.gz" 92eb58f54d172ed9dee320b8450f1390db629d4262c936d5c074b25a110fed02
download redis.tar.gz https://download.redis.io/releases/redis-7.4.2.tar.gz 4ddebbf09061cbb589011786febdb34f29767dd7f89dbe712d2b68e808af6a1f

if [ ! -x "$tools_dir/jdk/Contents/Home/bin/java" ]; then
    mkdir -p "$tools_dir/jdk"
    tar -xzf "$tools_dir/jdk.tar.gz" -C "$tools_dir/jdk" --strip-components 1
fi
if [ ! -x "$tools_dir/pg/bin/postgres" ]; then
    mkdir -p "$tools_dir/pg"
    unzip -p "$tools_dir/pg.jar" postgres-darwin-arm_64.txz > "$repo/.tmp/tmp/postgres.txz"
    tar -xJf "$repo/.tmp/tmp/postgres.txz" -C "$tools_dir/pg"
fi
if [ ! -x "$tools_dir/$node_name/bin/node" ]; then tar -xzf "$tools_dir/$node_name.tar.gz" -C "$tools_dir"; fi
if [ ! -x "$tools_dir/redis-7.4.2/src/redis-server" ]; then
    tar -xzf "$tools_dir/redis.tar.gz" -C "$tools_dir"
    make -C "$tools_dir/redis-7.4.2" -j2 MALLOC=libc redis-server
fi
export JAVA_HOME="$tools_dir/jdk/Contents/Home" MAVEN_USER_HOME="$repo/.tmp/maven"
export MAVEN_OPTS="-XX:ActiveProcessorCount=4 -Duser.home=$repo/.tmp/home -Djava.io.tmpdir=$repo/.tmp/tmp"
export PATH="$tools_dir/$node_name/bin:$PATH" npm_config_cache="$repo/.tmp/cache/npm"
if ! python3 -IB -c 'import sys; sys.path.insert(0,".tmp/pylib"); import psycopg2; assert psycopg2.__version__.startswith("2.9.11 ")' 2>/dev/null; then
    python3 -IB -m pip --isolated install --disable-pip-version-check --no-cache-dir --only-binary=:all: --target "$repo/.tmp/pylib" psycopg2-binary==2.9.11
fi
(cd QuantPlatformApplication && ./mvnw -q -Dmaven.repo.local="$repo/.tmp/maven/repository" -DskipTests package)
(cd frontend && npm ci --no-audit --no-fund && npm run build)
