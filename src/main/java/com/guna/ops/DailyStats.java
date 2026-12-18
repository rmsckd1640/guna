package com.guna.ops;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 하루 집계 (R-71, 설계서 3.5, 6). {@code sessions}, {@code llm_calls}, {@code feedback}을 읽어 {@code
 * daily_stats}에 쓴다 (개발 규칙 2의 예외). 글 내용과 세션 번호는 넣지 않는다.
 *
 * <p>한국 시간으로 어제 하루를 센다. 앱이 뜬 때부터 주기를 세므로, 주기마다 어제를 다시 세므로, 다음 날 중 한 번이라도 돌면 빠지지 않는다. 다음 날 내내 앱이 꺼져
 * 있으면 그 날은 줄이 없다. 같은 날짜 줄을 덮어쓰므로 여러 번 돌아도 결과가 같다. 지난 날은 다시 세지 않는다. 기한이 지난 세션이 지워지면 수가 줄기 때문이다.
 */
@Component
public class DailyStats {

  private final JdbcClient jdbc;
  private final Clock clock;

  public DailyStats(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * 어제를 센다.
   *
   * @return 센 날짜
   */
  @Scheduled(initialDelayString = "${guna.stats.every}", fixedDelayString = "${guna.stats.every}")
  public LocalDate run() {
    LocalDate yesterday = LocalDate.now(clock.withZone(DailyCap.KOREA)).minusDays(1);
    count(yesterday);
    return yesterday;
  }

  /**
   * 하루를 세어 넣는다. 세션은 만든 때, B가 쓴 때, 답이 나온 때로 각각 그날에 넣는다. 오류는 실제로 부른 호출 가운데 답을 못 받았거나({@code error})
   * 모양이 깨진({@code format_error}) 것이다. 글 부족과 거절은 정상 동작이라 넣지 않는다. 모델은 그날 가장 많이 부른 것이다.
   */
  void count(LocalDate day) {
    jdbc.sql(
            """
            INSERT INTO daily_stats (
                day, sessions_created, b_submitted, done_ok, done_insufficient,
                generation_errors, generations, fb_yes, fb_no,
                input_tokens, output_tokens, cache_read_tokens, cache_write_tokens, model,
                rel_couple, rel_family, rel_friend, rel_coworker, rel_other, rel_none)
            SELECT :day, s.created, s.b_submitted, s.done_ok, s.done_insufficient,
                c.errors, c.calls, f.yes, f.no,
                c.input_tokens, c.output_tokens, c.cache_read_tokens, c.cache_write_tokens,
                (SELECT model FROM llm_calls
                 WHERE created_at >= :from AND created_at < :to
                 GROUP BY model ORDER BY count(*) DESC, model LIMIT 1),
                s.couple, s.family, s.friend, s.coworker, s.other, s.none
            FROM (
                SELECT
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to) AS created,
                    count(*) FILTER (WHERE b_submitted_at >= :from AND b_submitted_at < :to)
                        AS b_submitted,
                    count(*) FILTER (WHERE completed_at >= :from AND completed_at < :to
                        AND result_status = 'ok') AS done_ok,
                    count(*) FILTER (WHERE completed_at >= :from AND completed_at < :to
                        AND result_status = 'insufficient') AS done_insufficient,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation = 'couple') AS couple,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation = 'family') AS family,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation = 'friend') AS friend,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation = 'coworker') AS coworker,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation = 'other') AS other,
                    count(*) FILTER (WHERE created_at >= :from AND created_at < :to
                        AND relation IS NULL) AS none
                FROM sessions) s,
            (
                SELECT count(*) AS calls,
                    count(*) FILTER (WHERE outcome IN ('error', 'format_error')) AS errors,
                    coalesce(sum(input_tokens), 0) AS input_tokens,
                    coalesce(sum(output_tokens), 0) AS output_tokens,
                    coalesce(sum(cache_read_tokens), 0) AS cache_read_tokens,
                    coalesce(sum(cache_write_tokens), 0) AS cache_write_tokens
                FROM llm_calls
                WHERE created_at >= :from AND created_at < :to) c,
            (
                SELECT count(*) FILTER (WHERE answer = 'yes') AS yes,
                    count(*) FILTER (WHERE answer = 'no') AS no
                FROM feedback
                WHERE created_at >= :from AND created_at < :to) f
            ON CONFLICT (day) DO UPDATE SET
                sessions_created = EXCLUDED.sessions_created,
                b_submitted = EXCLUDED.b_submitted,
                done_ok = EXCLUDED.done_ok,
                done_insufficient = EXCLUDED.done_insufficient,
                generation_errors = EXCLUDED.generation_errors,
                generations = EXCLUDED.generations,
                fb_yes = EXCLUDED.fb_yes,
                fb_no = EXCLUDED.fb_no,
                input_tokens = EXCLUDED.input_tokens,
                output_tokens = EXCLUDED.output_tokens,
                cache_read_tokens = EXCLUDED.cache_read_tokens,
                cache_write_tokens = EXCLUDED.cache_write_tokens,
                model = EXCLUDED.model,
                rel_couple = EXCLUDED.rel_couple,
                rel_family = EXCLUDED.rel_family,
                rel_friend = EXCLUDED.rel_friend,
                rel_coworker = EXCLUDED.rel_coworker,
                rel_other = EXCLUDED.rel_other,
                rel_none = EXCLUDED.rel_none
            """)
        .param("day", day)
        .param("from", Timestamp.from(day.atStartOfDay(DailyCap.KOREA).toInstant()))
        .param("to", Timestamp.from(day.plusDays(1).atStartOfDay(DailyCap.KOREA).toInstant()))
        .update();
  }
}
