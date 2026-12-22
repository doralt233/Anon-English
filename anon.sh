#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd -P)
cd "$root"
mode=${1:-daily}
case "$mode" in
  quick) echo '快速修改模式，无构建、测试或发布操作。'; exit 0 ;;
  daily) tasks=(:app:assembleDebug); variant=debug ;;
  release) tasks=(--max-workers=1 --continue :app:assembleDevice :app:testDebugUnitTest :app:lintDebug); variant=device ;;
  *) echo "用法: bash anon.sh quick | daily [测试过滤表达式] | release" >&2; exit 2 ;;
esac
if (( $# > 2 )) || [[ $mode == release && $# -gt 1 ]]; then exit 2; fi
if [[ $mode == daily && $# == 2 ]]; then
  tasks+=(:app:testDebugUnitTest --tests "$2")
fi

if [[ -f .anon-build.env ]]; then source .anon-build.env; fi
project="$root"
if [[ -n ${ANON_MIRROR:-} ]]; then
  project=$(realpath -m "$ANON_MIRROR")
  [[ "$project" != / && "$root/" != "$project/"* && "$project/" != "$root/"* ]] || exit 2
  # In-process release compiles and the daily Kotlin daemon need independent incremental state.
  lock="$project.lock"
  if [[ $mode == release ]]; then project=$(realpath -m "${project}-release"); fi
  [[ "$root/" != "$project/"* && "$project/" != "$root/"* ]] || exit 2
  mkdir -p "$project"
  exec 9>"$lock"
  flock 9
  if [[ ! -f "$project/.anon-mirror" ]]; then
    [[ -z $(ls -A "$project") ]] || { echo '构建镜像必须使用专用空目录'; exit 2; }
    touch "$project/.anon-mirror"
  fi
  [[ ! -e "$project/.git" ]] || exit 2
  # Only the disposable mirror receives deletions. Preserve Gradle and compiler caches.
  rsync -rltc --delete --exclude=/.anon-mirror --exclude=/.anon-build.env \
    --exclude=/.git --exclude=/.idea --exclude=/.gradle --exclude=/.kotlin \
    --exclude=/build --exclude=/app/build --exclude=/local.properties \
    --exclude='*.keystore' --exclude='*.jks' --exclude='.env*' "$root/" "$project/"
fi

cd "$project"
[[ $(stat -c %s app/src/main/assets/voice.pack) -gt 1024 ]] || { echo '请先在源码目录运行 git lfs pull'; exit 1; }
args=(--console=plain)
if [[ $mode == release ]]; then
  args+=(--no-daemon -Pkotlin.compiler.execution.strategy=in-process)
else
  args+=(--daemon -PanonDaily=true -Pkotlin.compiler.execution.strategy=daemon)
fi
if [[ -n ${ANON_INIT:-} ]]; then args+=(-I "$ANON_INIT"); fi
if [[ ${ANON_OFFLINE:-0} == 1 && ${ANON_ONLINE:-0} != 1 ]]; then args+=(--offline); fi
if [[ $mode == daily && $# -lt 2 ]]; then args+=(--configuration-cache); fi
if [[ $mode == release ]]; then
  git -C "$root" lfs fsck
  [[ ! -f writing.properties ]] || { echo '请将本地 writing.properties 移出正式构建，避免嵌入个人密钥'; exit 1; }
fi
# Do not pass the mirror lock to a long-lived build daemon.
bash ./gradlew "${args[@]}" "${tasks[@]}" 9>&-
apk="app/build/outputs/apk/$variant/app-$variant.apk"
[[ -s "$apk" ]]
if [[ $mode == release || -n ${ANON_CERT:-} ]]; then
  tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?请设置 ANDROID_HOME}}/build-tools/34.0.0"
  "$tools/zipalign" -c 4 "$apk"
  cert=$("$tools/apksigner" verify --print-certs "$apk")
  printf '%s\n' "$cert"
  [[ -z ${ANON_CERT:-} || "$cert" == *"SHA-256 digest: $ANON_CERT"* ]] || { echo '签名不匹配'; exit 1; }
fi
if [[ $mode == release ]]; then
  "$tools/aapt" dump badging "$apk" > app/build/anon-badging.txt
  grep "^package: name='com.anonenglish.app'" app/build/anon-badging.txt
  if grep -q '^application-debuggable' app/build/anon-badging.txt; then exit 1; fi
  python3 - "$apk" <<'PY'
import sys, zipfile
from pathlib import Path
with zipfile.ZipFile(sys.argv[1]) as z:
    if z.testzip() or z.getinfo("assets/voice.pack").compress_type != zipfile.ZIP_STORED:
        sys.exit("APK 或语音包压缩格式异常")
    for file in Path("app/src/main/assets").rglob("*"):
        if file.is_file() and z.read(file.relative_to("app/src/main").as_posix()) != file.read_bytes():
            sys.exit(f"资源不一致 {file}")
PY
fi
out="$root/build/anon/$mode"
mkdir -p "$out"
dest="$out/Anon-English-$mode.apk"
if ! cmp -s "$apk" "$dest"; then
  cp "$apk" "$dest.tmp"
  mv -f "$dest.tmp" "$dest"
fi
echo "$dest"
if [[ $mode == release ]]; then sha256sum "$dest"; fi
