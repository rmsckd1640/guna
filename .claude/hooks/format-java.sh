#!/bin/sh
# AI가 자바 파일을 고치거나 만든 직후, 그 파일 하나만 Spotless로 포맷을 맞춘다 (T-08).
# 전체 spotlessApply는 느려서 파일 하나만 맞추는 IDE 훅(-PspotlessIdeHook)을 쓴다.
# 문법이 깨져 포맷을 못 맞추면 막지 않고 AI에게 알리기만 한다. 최종 확인은 ./gradlew check가 한다.
if ! command -v jq >/dev/null 2>&1; then
  exit 0
fi
file=$(jq -r '.tool_input.file_path // empty' 2>/dev/null)
case "$file" in
  "$CLAUDE_PROJECT_DIR"/src/*.java) ;;
  *) exit 0 ;;
esac
if [ ! -f "$file" ]; then
  exit 0
fi
cd "$CLAUDE_PROJECT_DIR" || exit 0
if ! ./gradlew spotlessApply -PspotlessIdeHook="$file" -q >/dev/null 2>&1; then
  echo "포맷을 맞추지 못했습니다. 문법이 깨졌을 수 있습니다: ${file#"$CLAUDE_PROJECT_DIR"/}" >&2
  exit 2
fi
exit 0
