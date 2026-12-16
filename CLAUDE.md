# 그랬구나

갈등을 겪은 두 사람이 따로 쓴 글을 AI가 읽고, 각자의 마음과 제안을 돌려주는 웹 서비스. Node 프로토타입을 스프링 부트로 다시 짜는 중이다. 프로토타입 코드는 없고, 동작은 `docs/02-functional-spec.md`와 `docs/03-tech-design.md`가 기준이다.

# 세션 시작과 끝
- 시작: `docs/STATE.md`와 `git log --oneline -10`을 읽고, 할 일 하나를 제안한다.
- 끝: `docs/STATE.md`를 고쳐 쓰고 `docs/LOG.md`에 한 줄 더한다.
- 사용자에게는 한국어로, 짧고 쉬운 문장으로 답한다.

# 명령
- 전체 검사: `./gradlew check`. 끝났다고 말하기 전에 실행하고 출력을 보여 준다. (포맷 검사는 T-10에서 붙인다)

# 정해 둔 것
- 규칙은 `docs/05-conventions.md`, 작업은 `docs/04-tasks.md`의 T-번호 하나씩 한다.
- Spring Boot 4.2, Java 25, Gradle Kotlin DSL. 부트 3 방식으로 짜지 않는다: Jackson은 3이라 `tools.jackson` 패키지(애너테이션만 `com.fasterxml.jackson.annotation`), 웹은 `spring-boot-starter-webmvc`.
- DB는 `JdbcClient`로 SQL을 직접 쓴다. JPA를 쓰지 않는다.
- 새 의존성 추가와 `build.gradle.kts` 수정은 먼저 묻는다.
- 한 번 적용한 Flyway 파일은 고치지 않는다.
- 한 사람이 쓴 글과 고른 관계는 어떤 API 응답에도 넣지 않는다.
- 응답은 감싸지 않는다. 오류 응답은 `{ "error": "한국어 문장" }` 하나다.

# 사람이 정하는 것
- 지시문(`src/main/resources/prompts/interpret-prompt.md`)과 화면 문구는 바꿀 문장을 먼저 보여 주고 승인받은 뒤 고친다. 지시문 조건은 한 줄로 짧게 쓰고 한 번에 하나만 더한다.
- AI는 누가 옳은지 판단하지 않는다. 판단하는 기능을 제안하지 않는다.
- "글이 부족함"과 "페이지 없음" 화면은 이유와 상관없이 하나로 둔다. 이유별로 나누자고 제안하지 않는다.
- `main`에 직접 커밋하거나 푸시하지 않는다. 합치기, 배포, 운영 DB 작업은 사람이 한다.

# 틀렸던 것
