package com.guna.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 하루 집계 (R-71, 설계서 3.5). 지금은 2026-12-17 12:00(한국 시간)이라 어제는 2026-12-16이고, UTC로 2026-12-15T15:00Z부터
 * 2026-12-16T15:00Z 전까지다.
 */
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@SpringBootTest
class DailyStatsTest {

  private static final LocalDate YESTERDAY = LocalDate.parse("2026-12-16");
  private static final Instant START = Instant.parse("2026-12-15T15:00:00Z");
  private static final Instant END = Instant.parse("2026-12-16T15:00:00Z");
  private static final Instant INSIDE = START.plusSeconds(3600);

  @Autowired DailyStats stats;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void reset() {
    for (String table : new String[] {"daily_stats", "sessions", "llm_calls", "feedback"}) {
      jdbc.sql("DELETE FROM " + table).update();
    }
  }

  @Test
  @DisplayName("한국 시간으로 어제를 세고, 경계 밖은 넣지 않는다")
  void countsKoreanYesterday() {
    session(START, null, null, null, "couple");
    session(END.minusMillis(1), null, null, null, null);
    session(INSIDE, null, null, null, "acquaintance");
    session(START.minusMillis(1), null, null, null, "couple");
    session(END, null, null, null, "couple");

    assertThat(stats.run()).isEqualTo(YESTERDAY);

    Map<String, Object> row = row();
    assertThat(row.get("sessions_created")).isEqualTo(3);
    assertThat(row.get("rel_couple")).isEqualTo(1);
    assertThat(row.get("rel_acquaintance")).isEqualTo(1);
    assertThat(row.get("rel_none")).isEqualTo(1);
    assertThat(row.get("rel_family")).isEqualTo(0);
  }

  @Test
  @DisplayName("세션은 만든 때, B가 쓴 때, 답이 나온 때로 각각 그날에 센다")
  void countsSessionsByEachTime() {
    Instant before = START.minusSeconds(3600);
    session(before, INSIDE, null, null, "friend");
    session(before, before, INSIDE, "ok", "friend");
    session(before, before, INSIDE, "insufficient", "friend");
    session(INSIDE, INSIDE, INSIDE, "ok", "friend");
    session(INSIDE, INSIDE, END, "ok", "friend");

    stats.run();

    Map<String, Object> row = row();
    assertThat(row.get("sessions_created")).isEqualTo(2);
    assertThat(row.get("b_submitted")).isEqualTo(3);
    assertThat(row.get("done_ok")).isEqualTo(2);
    assertThat(row.get("done_insufficient")).isEqualTo(1);
    assertThat(row.get("rel_friend")).isEqualTo(2);
  }

  @Test
  @DisplayName("호출 수와 토큰을 더하고, 오류에는 답을 못 받은 것과 모양이 깨진 것만 넣는다")
  void countsCalls() {
    call("ok", "claude-a", 100, 10, 1000, 5);
    call("ok", "claude-a", 100, 10, 1000, 5);
    call("insufficient", "claude-a", 100, 10, 1000, 5);
    call("refusal", "claude-a", 100, 10, 1000, 5);
    call("format_error", "claude-b", 100, 10, 1000, 5);
    call("error", "claude-b", null, null, null, null);
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, latency_ms, outcome,
                created_at)
            VALUES ('x', 'claude-b', 'v', 1, 'ok', :at)
            """)
        .param("at", Timestamp.from(END))
        .update();

    stats.run();

    Map<String, Object> row = row();
    assertThat(row.get("generations")).isEqualTo(6);
    assertThat(row.get("generation_errors")).isEqualTo(2);
    assertThat(row.get("input_tokens")).isEqualTo(500L);
    assertThat(row.get("output_tokens")).isEqualTo(50L);
    assertThat(row.get("cache_read_tokens")).isEqualTo(5000L);
    assertThat(row.get("cache_write_tokens")).isEqualTo(25L);
    assertThat(row.get("model")).isEqualTo("claude-a");
  }

  @Test
  @DisplayName("응답을 맞아요와 아니에요로 나눠 센다")
  void countsFeedback() {
    feedback("a", "yes", INSIDE);
    feedback("b", "no", INSIDE);
    feedback("a", "yes", INSIDE);
    feedback("a", "yes", END);

    stats.run();

    assertThat(row().get("fb_yes")).isEqualTo(2);
    assertThat(row().get("fb_no")).isEqualTo(1);
  }

  @Test
  @DisplayName("아무 일도 없던 날도 0으로 한 줄 넣는다")
  void emptyDay() {
    stats.run();

    Map<String, Object> row = row();
    assertThat(row.get("sessions_created")).isEqualTo(0);
    assertThat(row.get("generations")).isEqualTo(0);
    assertThat(row.get("input_tokens")).isEqualTo(0L);
    assertThat(row.get("model")).isNull();
  }

  @Test
  @DisplayName("여러 번 돌면 같은 날 줄을 새 수로 덮어쓴다")
  void overwrites() {
    session(INSIDE, null, null, null, null);
    stats.run();
    session(INSIDE, null, null, null, null);

    stats.run();

    assertThat(jdbc.sql("SELECT count(*) FROM daily_stats").query(Long.class).single())
        .isEqualTo(1);
    assertThat(row().get("sessions_created")).isEqualTo(2);
  }

  private void session(
      Instant created, Instant bAt, Instant completed, String result, String relation) {
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, relation, b_submitted_at,
                result_status, completed_at, created_at, expires_at, view_until)
            VALUES (:id, :state, '가', '글', :relation, :bAt, :result, :completed, :created,
                :created, :created)
            """)
        .param("id", UUID.randomUUID().toString())
        .param("state", completed == null ? (bAt == null ? "waiting" : "generating") : "done")
        .param("relation", relation)
        .param("bAt", bAt == null ? null : Timestamp.from(bAt))
        .param("result", result)
        .param("completed", completed == null ? null : Timestamp.from(completed))
        .param("created", Timestamp.from(created))
        .update();
  }

  private void call(
      String outcome,
      String model,
      Integer input,
      Integer output,
      Integer cacheRead,
      Integer cacheWrite) {
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, input_tokens, output_tokens,
                cache_read_tokens, cache_write_tokens, latency_ms, outcome, created_at)
            VALUES ('x', :model, 'v', :input, :output, :cacheRead, :cacheWrite, 1, :outcome, :at)
            """)
        .param("model", model)
        .param("input", input)
        .param("output", output)
        .param("cacheRead", cacheRead)
        .param("cacheWrite", cacheWrite)
        .param("outcome", outcome)
        .param("at", Timestamp.from(INSIDE))
        .update();
  }

  private void feedback(String who, String answer, Instant at) {
    jdbc.sql(
            """
            INSERT INTO feedback (session_id, who, answer, created_at)
            VALUES (:session, :who, :answer, :at)
            """)
        .param("session", UUID.randomUUID().toString())
        .param("who", who)
        .param("answer", answer)
        .param("at", Timestamp.from(at))
        .update();
  }

  private Map<String, Object> row() {
    return jdbc.sql("SELECT * FROM daily_stats WHERE day = :day")
        .param("day", YESTERDAY)
        .query()
        .singleRow();
  }
}
