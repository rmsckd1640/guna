# 지금 상태

마지막으로 고친 날: 2026-12-16

## 되는 것
- 기획 문서 5개 (`docs/01`~`05`)
- 스프링 프로젝트 뼈대 (부트 4.2.0, 자바 25, 이니셜라이저로 생성). `./gradlew build` 통과. 기본 테스트는 Testcontainers로 실제 Postgres에 붙는다.
- 화면 파일 2개와 지시문이 `src/main/resources/`에 있다. 지시문은 저장소에 넣기로 했다.

## 진행 중
- 없음

## 다음
1. 첫날 설정 (T-10~T-12)
   - `compose.yaml`과 `TestcontainersConfiguration`의 `postgres:latest`를 같은 버전(18)으로 고정, DB 이름과 계정 정리. `latest`는 지금 19이고 Flyway는 18까지만 검증됨
   - `application.properties`를 `application.yml`로 (개발 규칙 10장)
   - Spotless와 `./gradlew check` (palantir가 자바 25에서 도는지 확인)
   - `.claude/settings.json`, pre-push 훅, CI
   - `/api/health`
2. 첫 이슈, 브랜치, PR

## 아직 확인 안 한 것
- 커밋이 하나도 없다. `.gitignore`에 `.env`, `.DS_Store`를 더해 두었다.
- API 키(`.env`)는 이 폴더에 없다. 실제 호출을 할 때 직접 넣는다.
