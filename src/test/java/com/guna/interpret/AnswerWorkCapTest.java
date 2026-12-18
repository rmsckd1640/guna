package com.guna.interpret;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 하루 상한에 닿으면 답 만들기가 AI를 부르지 않는다 (R-51, R-52, 설계서 5.1). 세는 방법은 {@code ops.DailyCapTest}에서 본다. */
@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  AnswerWorkTest.FakeAi.class
})
@SpringBootTest(properties = {"guna.generation.daily-cap=2", "guna.answer.recover-every=1d"})
class AnswerWorkCapTest {

  private static final String LONG_A = "약속에 늦어서 서운했어요";
  private static final String LONG_B = "일이 늦게 끝나서 어쩔 수 없었어요";

  @Autowired AnswerWork work;
  @Autowired AnswerWorkTest.ScriptedInterpreter ai;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void reset() {
    jdbc.sql("DELETE FROM llm_calls").update();
    synchronized (ai) {
      ai.script.clear();
      ai.calls = 0;
    }
  }

  @Test
  @DisplayName("상한에 닿으면 AI를 부르지 않고 error(capacity)로 끝내며, 호출 기록을 남기지 않는다 (R-52)")
  void stopsWork() {
    call(NOW, "ok");
    call(NOW, "ok");
    String id = generating();

    work.run(id, 1);

    assertThat(ai.calls).isZero();
    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "capacity");
    assertThat(jdbc.sql("SELECT count(*) FROM llm_calls").query(Long.class).single()).isEqualTo(2);
  }

  @Test
  @DisplayName("다시 만들기 전에도 상한을 본다. 형식이 깨진 첫 호출로 상한에 닿으면 다시 부르지 않는다")
  void stopsRegeneration() {
    call(NOW, "ok");
    String id = generating();
    ai.then(new AiReply("end_turn", null, true, 10, 20, null, null, Duration.ofSeconds(1), null));

    work.run(id, 1);

    assertThat(ai.calls).isEqualTo(1);
    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "capacity");
  }

  private void call(Instant at, String outcome) {
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, latency_ms, outcome, created_at)
            VALUES ('s', 'm', 'v', 1, :outcome, :at)
            """)
        .param("outcome", outcome)
        .param("at", Timestamp.from(at))
        .update();
  }

  private String generating() {
    String id = UUID.randomUUID().toString();
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, created_at,
                b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', 'A', :aText, 'B', :bText, :now, :now, :now, 1,
                :expires, :viewUntil)
            """)
        .param("id", id)
        .param("aText", LONG_A)
        .param("bText", LONG_B)
        .param("now", Timestamp.from(NOW))
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(NOW.plus(Duration.ofDays(5))))
        .update();
    return id;
  }

  private Map<String, Object> row(String id) {
    return jdbc.sql("SELECT state, error_code FROM sessions WHERE id = :id")
        .param("id", id)
        .query()
        .singleRow();
  }
}
