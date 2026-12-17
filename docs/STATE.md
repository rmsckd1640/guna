# 지금 상태

마지막으로 고친 날: 2026-12-17

## 되는 것
- 기획 문서 5개 (`docs/01`~`05`)
- 스프링 프로젝트 뼈대 (부트 4.2.0, 자바 25). `./gradlew check` 통과. 기본 테스트는 Testcontainers로 실제 Postgres 18에 붙는다.
- `./gradlew bootRun`으로 앱이 뜨고, 로컬 Postgres 18(`guna` DB)이 자동으로 뜬다.
- 화면 파일 2개와 지시문이 `src/main/resources/`에 있다.
- AI 안전장치: `.claude/settings.json`, `.claude/hooks/block-env.sh`, `.githooks/pre-push` (훅 폴더 연결 완료).

## 진행 중
- 초기 설정을 PR 네 개로 나눠 차례로 올리는 중. 브랜치는 앞 것 위에 쌓여 있다.
  1. `chore/t05-ai-safety` (T-05, 이슈 #1): `.claude/` 설정과 훅, pre-push
  2. `build/t06-build-setup` (T-06, 이슈 #2): Postgres 18, `application.yml`, 포매터, Gradle 체크섬
  3. `ci/t12-ci` (T-12, 이슈 #3): CI, Dependabot
  4. `docs/t07-conventions` (T-07, 이슈 #4): `CLAUDE.md`, 작업 흐름 규칙과 이슈·PR 양식, 오류 응답 `ProblemDetail`, `LOG.md` 삭제

## 다음
1. 위 PR을 하나씩 합친다(사람). 앞 PR이 합쳐지면 다음 브랜치를 `main` 위로 다시 맞춰 올린다.
2. 본작업: `/api/health`부터. `local`/`prod` 프로필은 환경 변수가 처음 필요해질 때 나눈다.
3. CD는 서버를 정한 뒤(D-2) 배포 작업에서 붙인다.
4. 크로스체크에서 나온 설계 문서 수정(첫 PR 뒤 새 브랜치): SQL `now()`를 `Clock`으로, `generation` 칸, V1 스키마(identity, UNIQUE, 인덱스, CHECK), 보안 헤더 표, 결과 링크 막기(`robots.txt`, `noindex`, `SecureRandom`), structured outputs, SDK 재시도·시간 제한, 예외 로그 규칙, AI 호출은 트랜잭션 밖에서. structured outputs와 SDK 내용은 원문을 확인한 뒤 쓴다.

## 아직 확인 안 한 것
- CI가 GitHub에서 실제로 도는지 (Docker로 Testcontainers가 뜨는지, 걸리는 시간). 첫 PR에서 확인한다.
- Gradle 체크섬은 공식 `.sha256` 파일 값을 넣었다. 로컬에는 이미 받은 배포판이 있어 검증이 돌지 않았고, CI에서 처음 받을 때 확인된다.
- GitHub 설정(사람이 직접): squash만 허용, squash 메시지는 PR 제목과 본문, 합친 브랜치 자동 삭제, 취약점 알림 켜기.
- 이슈·PR 양식은 `main`에 합쳐진 뒤부터 GitHub에서 쓰인다.
- 64KB 초과 `413`과 `.editorconfig`는 아직 정하지 않았다.
- API 키 파일은 이 폴더에 없다. 실제 호출을 할 때 직접 넣는다.
- 로컬 DB 버전을 바꾸면 예전 데이터와 안 맞아 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 로컬 DB를 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
