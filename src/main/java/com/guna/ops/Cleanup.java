package com.guna.ops;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 삭제 작업 (설계서 6). {@code sessions}, {@code feedback}, {@code opinions}, {@code llm_calls}, {@code
 * access_logs}에 직접 SQL을 쓴다 (개발 규칙 2).
 *
 * <ul>
 *   <li>{@code expires_at}이 지난 세션과 그 세션의 응답, 호출 기록 (R-40, R-41)
 *   <li>보관 기간이 지난 응답, 의견, 접속 기록, 호출 기록 (R-42, R-43, R-46, R-49)
 * </ul>
 *
 * <p>모두 조건 붙은 DELETE라 여러 번 돌아도 결과가 같다. 기한 직후 지우지 못해도 API는 {@code view_until}로 막는다 (R-44).
 */
@Component
public class Cleanup {

  private static final Logger log = LoggerFactory.getLogger(Cleanup.class);

  private final JdbcClient jdbc;
  private final RetentionLimits limits;
  private final Clock clock;

  public Cleanup(JdbcClient jdbc, RetentionLimits limits, Clock clock) {
    this.jdbc = jdbc;
    this.limits = limits;
    this.clock = clock;
  }

  /** 지운 줄 수. 로그에는 이 숫자만 남긴다 (R-22). */
  public record Deleted(int sessions, int feedback, int opinions, int llmCalls, int accessLogs) {
    boolean any() {
      return sessions + feedback + opinions + llmCalls + accessLogs > 0;
    }
  }

  /** 세션과 그 세션의 응답, 호출 기록은 한 트랜잭션에서 지워, 세션만 지워지고 딸린 것이 남지 않게 한다. */
  @Scheduled(
      initialDelayString = "${guna.retention.cleanup-every}",
      fixedDelayString = "${guna.retention.cleanup-every}")
  @Transactional
  public Deleted run() {
    Instant now = clock.instant();
    int feedback =
        delete(
            "DELETE FROM feedback WHERE session_id IN (SELECT id FROM sessions WHERE expires_at <= :at)",
            now);
    int llmCalls =
        delete(
            "DELETE FROM llm_calls WHERE session_id IN (SELECT id FROM sessions WHERE expires_at <= :at)",
            now);
    int sessions = delete("DELETE FROM sessions WHERE expires_at <= :at", now);
    feedback +=
        delete("DELETE FROM feedback WHERE created_at <= :at", now.minus(limits.feedback()));
    int opinions =
        delete("DELETE FROM opinions WHERE created_at <= :at", now.minus(limits.opinions()));
    llmCalls +=
        delete("DELETE FROM llm_calls WHERE created_at <= :at", now.minus(limits.llmCalls()));
    int accessLogs =
        delete("DELETE FROM access_logs WHERE created_at <= :at", now.minus(limits.accessLogs()));
    Deleted deleted = new Deleted(sessions, feedback, opinions, llmCalls, accessLogs);
    if (deleted.any()) {
      log.info(
          "기한이 지난 데이터를 지움: sessions={} feedback={} opinions={} llmCalls={} accessLogs={}",
          sessions,
          feedback,
          opinions,
          llmCalls,
          accessLogs);
    }
    return deleted;
  }

  private int delete(String sql, Instant at) {
    return jdbc.sql(sql).param("at", Timestamp.from(at)).update();
  }
}
