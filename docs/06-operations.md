# 운영 절차

서비스를 공개한 뒤 운영자가 하는 일입니다. 장애 대응, 삭제·열람 요청 처리, 지표 조회, 의견 읽기를 다룹니다. 왜 그렇게 동작하는지는 [기술 설계서](03-tech-design.md)에, 규칙(R)은 [기능 명세서](02-functional-spec.md)에 있습니다.

## 1. 들어가는 곳

| 무엇 | 어디서 | 용도 |
|---|---|---|
| 서버 | `fly status -a guna`, `fly logs -a guna` | 서버 상태, 최근 로그. 로그는 7일만 남습니다 (설계서 8) |
| DB | `fly mpg connect z23750v36j5r96d1` | 조회와 삭제. 아래 "DB 접속" |
| 오류 | Sentry 프로젝트 `guna` | 예상하지 못한 오류, AI 호출 막힘·하루 상한 알림 (설계서 8) |
| 가동 확인 | UptimeRobot | `https://guna.kr/api/health`가 응답하지 않으면 메일이 옵니다 (설계서 2) |
| 도메인 | 가비아 (`guna.kr`, 자동 연장) | DNS: `@`와 `www`의 A 레코드(Fly 주소), `_fly-ownership`과 `_fly-ownership.www` TXT(Fly 확인용), 메일용 MX 2개와 SPF TXT(ImprovMX). 인증서는 `fly certs list -a guna`로 보고, Fly가 스스로 갱신합니다 |
| 메일 | ImprovMX, 운영자 Gmail (설계서 2) | `contact@guna.kr`로 온 메일은 Gmail의 `guna` 라벨에 모입니다. Gmail 필터가 스팸으로 보내지 않게 막습니다 |
| AI 비용 | Anthropic Console의 Usage, Limits | 월 한도 (기획서 D-14) |

### DB 접속

- 처음 한 번 psql을 깝니다: `brew install libpq` 뒤 `brew link --force libpq`.
- `fly mpg connect z23750v36j5r96d1`로 들어갑니다. 사용자와 DB를 물으면 기본값을 고릅니다. 한 문장만 돌릴 때는 `--command "SQL"`을 붙입니다.
- 아래 쿼리는 글 칸(`a_text`, `b_text`, 이름, 답)을 고르지 않습니다. 글 칸은 기능 명세서 4장이 정한 경우에만 더합니다.

## 2. 장애 때 할 일

| 신호 | 먼저 볼 것 | 할 일 |
|---|---|---|
| UptimeRobot "Down" 메일 | `fly status -a guna`, `fly logs -a guna` | Machine이 멈췄으면 `fly machine restart -a guna`. 방금 배포한 뒤라면 이전 배포로 되돌립니다 (설계서 11의 3번). DB 문제면 `fly mpg status z23750v36j5r96d1`과 [Fly.io 상태 페이지](https://status.flyio.net)를 봅니다 |
| Sentry 새 오류 메일 | 오류의 스택 추적과 횟수 | 방금 배포한 뒤 생긴 오류면 되돌립니다. 아니면 고칠 일을 작업 목록에 적습니다. 메시지가 비어 있는 것은 일부러 지운 것입니다 (설계서 8) |
| Sentry "AI 호출이 막힘" | Anthropic Console의 Limits와 API Keys | 알림의 `status`로 갈래를 가립니다. `401`·`403`이면 키 문제라 새 키를 만들어 `fly secrets set ANTHROPIC_API_KEY=... -a guna`로 넣습니다. `404`면 모델 이름(`MODEL`)을 봅니다. 그 밖이면 월 한도(D-14)에 닿았는지 보고, 한도를 올리면 D-14도 고칩니다. 최근 배포 뒤 생겼으면 되돌리기도 봅니다. 그동안 사용자는 S-07의 "지금은 답을 만들 수 없어요" 안내를 봅니다 (설계서 5.3) |
| Sentry "하루 상한의 N%에 닿음"(N은 `guna.generation.warn-at`), "하루 상한에 닿음" | 아래 "오늘 호출 수" 쿼리 | 상한에 닿으면 자정까지 새 세션과 답 만들기가 막힙니다 (설계서 7). 진짜 사용이 많은 것이면 `DAILY_GENERATION_CAP`을 `fly secrets set`으로 올리고, 봇이면 그대로 둡니다. 한국 시간 자정에 풀립니다 |

오늘(한국 시간) 호출 수:

```sql
SELECT count(*) FROM llm_calls
WHERE created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Seoul') AT TIME ZONE 'Asia/Seoul';
```

멈춘 생성은 복구 작업이 5분 뒤 오류로 바꾸므로 손댈 것이 없습니다 (설계서 5.4).

고친 뒤에는 그 일로 생긴 Sentry 이슈를 Resolve로 닫습니다. Sentry는 같은 일을 한 이슈에 모으고 처음 한 번만 메일을 보내므로, 닫지 않으면 다음에 같은 일이 생겨도 메일이 오지 않을 수 있습니다. 하루 상한 알림은 날마다 새 이슈가 되므로 닫지 않아도 됩니다.

## 3. 삭제 요청 (R-45)

이메일로 요청이 오면 10일 안에 지우고 답합니다. 주소를 아는 사람의 요청이면 누가 썼는지 확인하지 않고 세션 전체를 지웁니다. 상대의 결과도 함께 사라집니다.

1. 요청에 온 주소에서 번호를 꺼냅니다. 주소는 `https://guna.kr/s/번호` 모양이고(`guna.fly.dev`, `www.guna.kr`로 온 주소도 번호는 같습니다), A가 보낸 링크와 결과 화면이 같은 주소입니다. 번호 뒤의 `/`, `?`, `#` 부분은 버립니다.
2. 남아 있는지 봅니다. 링크가 닫힌 세션(R-48)도 삭제 기한(R-40, R-41)까지는 DB에 남아 있으므로 이 쿼리로 찾습니다.

   ```sql
   SELECT s.id, s.state, s.created_at, s.view_until, s.expires_at,
       (SELECT count(*) FROM feedback WHERE session_id = '번호') AS feedback,
       (SELECT count(*) FROM llm_calls WHERE session_id = '번호') AS llm_calls
   FROM (SELECT 1) AS one LEFT JOIN sessions s ON s.id = '번호';
   ```

   늘 한 줄이 나옵니다. `id`가 비어 있으면 세션은 이미 기한이 지나 지워진 것입니다. `feedback`이나 `llm_calls`가 0이 아니면 그래도 3번을 돌립니다.
3. 한 번에 지웁니다.

   ```sql
   BEGIN;
   DELETE FROM feedback WHERE session_id = '번호';
   DELETE FROM llm_calls WHERE session_id = '번호';
   DELETE FROM sessions WHERE id = '번호';
   COMMIT;
   ```

4. 2번 쿼리를 다시 돌려 `id`가 비어 있고 두 수가 0인지 봅니다. 주소를 열면 "페이지 없음"이 나옵니다.
5. 지웠다고 `contact@guna.kr`에서 답합니다. 답한 뒤 요청 메일과 답장을 Gmail에서 지우고 휴지통도 비웁니다(처리방침 1번). 넘겨받은 메일에 Gmail로 그냥 답장하면 운영자 개인 주소로 나가므로, 보내기(설계서 2)를 아직 만들지 않았으면 먼저 만듭니다.

- `access_logs`와 `daily_stats`에는 세션 번호가 없어 지울 것이 없습니다 (R-47, 설계서 3.5).
- 하루 집계는 다음 날 동안 어제 수치를 1시간마다 다시 셉니다. 그래서 만든 날이나 다음 날 지운 세션(과 그 응답, 호출)은 그날 수에서 빠질 수 있습니다. 지표에 주는 영향은 작아 그대로 둡니다.

## 4. 열람·정정·처리정지 요청 (R-72)

미리 정한 절차 없이 요청이 오면 그때 `contact@guna.kr`에서 답합니다(보내기는 3장 5번). 10일 안에 답합니다. 세션은 3장 2번 쿼리로 찾습니다. 처리정지를 원하면 삭제(3장)로 처리할 수 있는지 함께 묻습니다. 답한 뒤 3장 5번처럼 메일을 지웁니다.

## 5. 지표 조회 (기획서 9)

`daily_stats`는 한국 시간 하루 단위이고, 어제까지 들어 있습니다 (설계서 3.5, 6). 기간은 두 날짜를 바꿔 고릅니다.

```sql
SELECT
    sum(sessions_created) AS sessions,
    round(sum(b_submitted)::numeric / nullif(sum(sessions_created), 0), 3) AS 완료율,
    round(sum(fb_yes)::numeric / nullif(sum(fb_yes + fb_no), 0), 3) AS 맞아요_비율,
    round(sum(fb_yes + fb_no)::numeric / nullif(sum(done_ok) * 2, 0), 3) AS 응답_참여율,
    round(sum(done_insufficient)::numeric / nullif(sum(done_ok + done_insufficient), 0), 3) AS 글_부족_비율,
    round(sum(generation_errors)::numeric / nullif(sum(generations), 0), 3) AS 오류율,
    sum(generations) AS 호출,
    sum(input_tokens) AS input, sum(output_tokens) AS output,
    sum(cache_read_tokens) AS cache_read, sum(cache_write_tokens) AS cache_write
FROM daily_stats
WHERE day BETWEEN '2027-01-01' AND '2027-01-14';
```

- 응답 참여율의 "결과가 나온 세션"은 정상 결과(`done_ok`)입니다. 응답 버튼은 정상 결과 화면에만 있습니다.
- 글 부족 비율의 "생성이 끝난 세션"은 정상 결과와 글 부족을 더한 것입니다. 오류로 끝난 세션은 넣지 않습니다. 오류율은 세션이 아니라 호출 단위입니다.

건당 비용(기획서 9)은 위 네 가지 토큰 합계로 셉니다. `input_tokens`에는 캐시에서 읽거나 캐시에 쓴 토큰이 들어 있지 않아 따로 더합니다. 캐시는 기본 5분짜리라 쓰기 단가는 5분 값입니다. 단가는 [Anthropic 가격표](https://platform.claude.com/docs/en/about-claude/pricing)에서 그 기간 `daily_stats.model`의 값을 찾아 넣습니다. 아래 숫자는 `claude-sonnet-5-5`의 100만 토큰당 달러입니다(2026-12 확인).

```sql
SELECT round((sum(input_tokens) * 2.00 + sum(output_tokens) * 10.00
        + sum(cache_write_tokens) * 2.50 + sum(cache_read_tokens) * 0.10) / 1e6, 2) AS 비용_달러,
    round((sum(input_tokens) * 2.00 + sum(output_tokens) * 10.00
        + sum(cache_write_tokens) * 2.50 + sum(cache_read_tokens) * 0.10) / 1e6
        / nullif(sum(generations), 0), 4) AS 건당_달러
FROM daily_stats
WHERE day BETWEEN '2027-01-01' AND '2027-01-14';
```

- 실제 청구액은 Anthropic Console의 Usage가 맞습니다. 이 계산과 크게 다르면 단가나 모델이 바뀐 것입니다.
- 모델을 바꾼 날이 끼어 있으면 그 기간은 `llm_calls`에서 `model`별로 토큰을 더해 따로 셉니다 (설계서 3.5).

관계별 세션 수(D-11):

```sql
SELECT sum(rel_couple) AS 연인, sum(rel_family) AS 가족, sum(rel_friend) AS 친구,
    sum(rel_coworker) AS 동료, sum(rel_other) AS 기타, sum(rel_none) AS 안_고름
FROM daily_stats WHERE day BETWEEN '2027-01-01' AND '2027-01-14';
```

## 6. 의견 읽기 (F-16)

새 의견이 와도 알림은 없습니다. 일주일에 한 번 읽습니다. 3개월이 지나면 지워지므로(R-49), 고칠 일은 작업 목록에 적습니다.

```sql
SELECT id, created_at AT TIME ZONE 'Asia/Seoul' AS 보낸_때, text
FROM opinions
ORDER BY created_at DESC
LIMIT 50;
```

의견에는 세션 번호가 없어 3장의 삭제로 지워지지 않습니다. 보낸 사람이 지워 달라고 하면 보낸 때와 내용을 물어 위 쿼리로 찾고, `DELETE FROM opinions WHERE id = 번호;`로 지웁니다.
