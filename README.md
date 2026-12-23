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
│       ├── static/             화면 (index.html, session.html, privacy.html과 그 js·css, favicon.svg, share.png)과 글꼴(fonts/)
│       └── prompts/            AI 지시문
├── src/test/                   테스트
├── docs/                       기획 문서, 작업 목록, 개발 규칙, 운영 절차
├── .github/                    CI, PR 양식, Dependabot
├── .claude/                    AI 코딩 도구의 권한 설정, 훅
├── .githooks/                  git 훅 (pre-push)
├── scripts/                    PR 규칙 확인(check-pr.sh)
├── CLAUDE.md                   AI 코딩 도구용 규칙
└── compose.yaml                로컬 Postgres
```

## 문서

내용마다 주인 문서는 하나입니다. 다른 문서의 내용은 다시 적지 않고 장 번호로 가리킵니다.

| 문서 | 맡는 내용 |
|---|---|
| [기획서](docs/01-prd.md) | 왜, 누구에게, 무엇을. 원칙, 범위, 성공 지표, 아직 정하지 않은 것(D 목록) |
| [기능 명세서](docs/02-functional-spec.md) | 화면별 동작, 규칙(R), 화면 문구 |
| [기술 설계서](docs/03-tech-design.md) | 이 서비스만의 구조와 결정: 테이블, API, 답 만들기, 삭제, 제한, 배포 |
| [작업 목록](docs/04-tasks.md) | 할 일과 완료 조건 |
| [개발 규칙](docs/05-conventions.md) | 어디서나 늘 지키는 코드 규칙과 작업 흐름 |
| [운영 절차](docs/06-operations.md) | 공개 뒤 운영자가 하는 일: 장애 대응, 삭제·열람 요청 처리, 지표 조회 쿼리, 의견 읽기 |
| 설정 값 (`application.yml`) | 숫자 제한의 실제 값. 문서의 숫자는 뜻을 설명하는 초안 값이고, 다르면 이 파일이 맞습니다 |
| 코드 주석 | 구현 세부(요청 제한의 창 계산, 접속 기록의 주소 고르기 같은 것) |

## 작업 방식

- 작업 흐름(T-번호, 브랜치, PR, 리뷰)은 [개발 규칙](docs/05-conventions.md) 9장, AI와 함께 일하는 규칙은 11장에 있습니다.
- 사용자 글은 로그, 오류 추적 도구, 분석 도구에 남기지 않습니다.
