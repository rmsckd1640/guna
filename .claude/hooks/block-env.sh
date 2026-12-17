#!/bin/sh
# 셸 명령이 .env 파일을 건드리지 못하게 막는다. 설정의 Read/Edit 거부 규칙은 셸 명령(cat 등)을 막지 못해서 둔다.
# .env.example은 허용한다.
# jq가 없거나 입력을 읽지 못하면 통과시키지 않고 막는다.
if ! command -v jq >/dev/null 2>&1; then
  echo "jq가 없어 .env 검사를 할 수 없습니다. jq를 설치하세요." >&2
  exit 2
fi
if ! cmd=$(jq -r '.tool_input.command // empty'); then
  echo "명령을 읽지 못해 .env 검사를 할 수 없습니다." >&2
  exit 2
fi
if printf '%s' "$cmd" | sed 's/\.env\.example//g' | grep -Eq '(^|[^A-Za-z0-9_])\.env([^A-Za-z0-9_]|$)'; then
  echo "이 저장소에서는 AI가 .env 파일에 접근하지 않습니다. 필요하면 사람에게 요청하세요." >&2
  exit 2
fi
exit 0
