# 그랬구나

갈등을 겪은 두 사람이 각자 따로 글을 쓰면, AI가 각자의 마음을 헤아리고 두 사람 모두에게 제안을 하나 해 주는 웹 서비스입니다. 누가 옳은지는 말하지 않고, 한 사람이 쓴 글은 상대에게 보이지 않습니다.

## 기술

Java 25, Spring Boot 4.2, Gradle (Kotlin DSL), PostgreSQL, Flyway, Anthropic API

## 실행

준비물: JDK 25, Docker, jq (AI 코딩 도구의 훅이 씁니다. 없으면 훅이 모든 셸 명령을 막습니다)

처음 받은 뒤 한 번, git이 저장소의 훅 폴더를 쓰도록 연결합니다. `main`으로 직접 푸시하는 것을 막고, 푸시 전에 `./gradlew check`를 돌립니다.

```bash
git config core.hooksPath .githooks
```

```bash
./gradlew bootRun
```

로컬 Postgres는 `compose.yaml`로 자동으로 뜹니다. 브라우저에서 `http://localhost:8080`을 엽니다.

전체 검사 (포맷 검사와 테스트). 포맷이 어긋나면 `./gradlew spotlessApply`로 고칩니다:

```bash
./gradlew check
```

## 구조

```
guna/
├── src/main/
│   ├── java/com/guna/          서버 코드. 패키지 구조는 개발 규칙 2장
│   └── resources/
│       ├── static/             화면 (index.html, privacy.html)과 글꼴(fonts/)
│       └── prompts/            AI 지시문
├── src/test/                   테스트
├── docs/                       기획 문서, 개발 규칙, 진행 상태
├── .github/                    CI, 이슈·PR 양식
├── .claude/                    AI 코딩 도구의 권한 설정, 훅, 스킬
├── .githooks/                  git 훅 (pre-push)
├── CLAUDE.md                   AI 코딩 도구용 규칙
└── compose.yaml                로컬 Postgres
```

## 문서

| 문서 | 내용 |
|---|---|
| [기획서](docs/01-prd.md) | 문제, 대상, 원칙, 1차 범위, 향후 범위 후보, 성공 지표 |
| [기능 명세서](docs/02-functional-spec.md) | 화면별 동작과 규칙 |
| [기술 설계서](docs/03-tech-design.md) | 구조, 테이블, API, 답 만들기, 삭제, 배포 |
| [작업 목록](docs/04-tasks.md) | 단계별 작업과 완료 조건 |
| [개발 규칙](docs/05-conventions.md) | 버전, 구조, 코드 스타일, API·DB·테스트 규칙, 작업 흐름 (초안) |
| [현재 상태](docs/STATE.md) | 진행 중인 작업, 다음 작업, 미결 사항 |

## 작업 방식

- 작업 하나에 짧은 브랜치 하나를 쓰고, `main`에 합치기 전에 `./gradlew check`가 통과해야 합니다. 자세한 것은 [개발 규칙](docs/05-conventions.md) 9번입니다.
- 지시문을 바꿀 때는 바꿀 문장을 먼저 정하고, 시험 사례를 돌려 본 뒤 넣습니다.
- 사용자 글은 로그, 오류 추적 도구, 분석 도구에 남기지 않습니다.
