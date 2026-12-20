package com.guna.interpret;

import static com.guna.FixedClockConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.guna.FixedClockConfiguration;
import com.guna.TestcontainersConfiguration;
import com.guna.interpret.AiCallFailed.Kind;
import com.guna.ops.SentryEvents;
import com.guna.session.SessionRepository;
import com.guna.session.StuckRecovery;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 설계서 5.3의 경우를 가짜 AI로 확인한다. 실제 Anthropic은 부르지 않는다. */
@Import({
  TestcontainersConfiguration.class,
  FixedClockConfiguration.class,
  AnswerWorkTest.FakeAi.class
})
// 예약 복구가 테스트가 넣은 줄을 먼저 바꾸지 않게 한다. 복구는 테스트에서 직접 부른다.
@SpringBootTest(properties = "guna.answer.recover-every=1d")
class AnswerWorkTest {

  private static final String LONG_A = "약속에 늦어서 서운했어요";
  private static final String LONG_B = "일이 늦게 끝나서 어쩔 수 없었어요";
  private static final Instant OPEN_UNTIL = NOW.plus(Duration.ofDays(5));

  @Autowired AnswerWork work;
  @Autowired AnswerJobs jobs;
  @Autowired ScriptedInterpreter ai;
  @Autowired AnswerStore store;
  @Autowired JdbcClient jdbc;
  @Autowired StuckRecovery recovery;
  @Autowired SessionRepository sessions;

  @TestConfiguration(proxyBeanMethods = false)
  static class FakeAi {
    // 앱이 만든 AI 빈(테스트에서는 예시 결과)이 늘 있으므로, 둘 중 이것을 쓰게 한다.
    @Bean
    @Primary
    ScriptedInterpreter scriptedInterpreter() {
      return new ScriptedInterpreter();
    }
  }

  /** 미리 넣어 둔 답이나 오류를 차례로 돌려준다. */
  static class ScriptedInterpreter implements Interpreter {
    final Deque<Object> script = new ArrayDeque<>();
    volatile int calls;
    volatile Runnable onCall = () -> {};

    @Override
    public String model() {
      return "test-model";
    }

    @Override
    public String promptVersion() {
      return "abcd1234";
    }

    @Override
    public synchronized AiReply interpret(Statements statements) {
      calls++;
      onCall.run();
      Object next = script.poll();
      if (next instanceof RuntimeException e) {
        throw e;
      }
      if (next == null) {
        throw new IllegalStateException("준비한 답이 없습니다.");
      }
      return (AiReply) next;
    }

    synchronized void then(Object... replies) {
      for (Object r : replies) {
        script.add(r);
      }
    }
  }

  @BeforeEach
  void reset() {
    synchronized (ai) {
      ai.script.clear();
      ai.calls = 0;
      ai.onCall = () -> {};
    }
  }

  @Test
  @DisplayName("정상 답이면 결과를 저장하고 결과를 볼 기한을 지금부터 7일로 다시 잡는다 (R-48)")
  void ok() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("ok", "A의 마음", "B의 마음", "제안")));

    work.run(id, 1);

    Map<String, Object> row = row(id);
    assertThat(row)
        .containsEntry("state", "done")
        .containsEntry("result_status", "ok")
        .containsEntry("a_feeling", "A의 마음")
        .containsEntry("b_feeling", "B의 마음")
        .containsEntry("suggestion", "제안")
        .containsEntry("completed_at", Timestamp.from(NOW))
        .containsEntry("view_until", Timestamp.from(NOW.plus(Duration.ofDays(7))));
    assertThat(ai.calls).isEqualTo(1);
    List<Map<String, Object>> calls = calls(id);
    assertThat(calls).hasSize(1);
    assertThat(calls.getFirst())
        .containsEntry("model", "test-model")
        .containsEntry("prompt_version", "abcd1234")
        .containsEntry("input_tokens", 100)
        .containsEntry("output_tokens", 50)
        .containsEntry("cache_read_tokens", null)
        .containsEntry("stop_reason", "end_turn")
        .containsEntry("outcome", "ok")
        .containsEntry("cache_write_tokens", null)
        .containsEntry("created_at", Timestamp.from(NOW));
    assertThat((Integer) calls.getFirst().get("latency_ms")).isNotNull().isGreaterThanOrEqualTo(0);
  }

  @Test
  @DisplayName("status는 대소문자와 앞뒤 공백을 가리지 않는다")
  void statusCase() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer(" OK ", "A의 마음", "B의 마음", "제안")));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "done").containsEntry("result_status", "ok");
  }

  @Test
  @DisplayName("AI가 해석할 수 없다고 하면 글 부족으로 저장하고 마음과 제안은 비운다")
  void insufficient() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("insufficient", "무시", "무시", "무시")));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "done")
        .containsEntry("result_status", "insufficient")
        .containsEntry("a_feeling", null)
        .containsEntry("suggestion", null);
  }

  @Test
  @DisplayName("거절은 글 부족과 같게 저장한다 (S-06)")
  void refusal() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("refusal", null));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "done")
        .containsEntry("result_status", "insufficient");
    assertThat(outcomes(id)).containsExactly("refusal");
  }

  @Test
  @DisplayName("답이 길이 초과로 잘리면 다시 만들지 않고 잠시 뒤 다시 할 오류다")
  void maxTokens() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("max_tokens", null));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "temporary");
    assertThat(ai.calls).isEqualTo(1);
    assertThat(calls(id).getFirst())
        .containsEntry("outcome", "error")
        .containsEntry("stop_reason", "max_tokens");
  }

  @Test
  @DisplayName("칸 안에 괄호나 태그가 섞이면 1번 다시 만들고, 정상이면 그 답을 저장한다")
  void regenerates() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(
        reply("end_turn", answer("ok", "A의 마음','b':null}</br>", "B의 마음", "제안")),
        reply("end_turn", answer("ok", "A의 마음", "B의 마음", "제안")));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "done").containsEntry("a_feeling", "A의 마음");
    assertThat(ai.calls).isEqualTo(2);
    // 다시 만들기 전의 실패도 따로 남아 셀 수 있다 (T-35).
    assertThat(outcomes(id)).containsExactly("format_error", "ok");
  }

  @Test
  @DisplayName("다시 만든 답도 깨지면 더 부르지 않고 잠시 뒤 다시 할 오류다")
  void regeneratesOnce() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(
        reply("end_turn", answer("ok", "A", "B의 마음 <br>", "제안")),
        reply("end_turn", answer("ok", "A", "B", "제안 {")));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "temporary");
    assertThat(ai.calls).isEqualTo(2);
    assertThat(outcomes(id)).containsExactly("format_error", "format_error");
  }

  @Test
  @DisplayName("JSON이 깨지거나 status가 정해진 값이 아니어도 형식 실패로 보고 다시 만든다")
  void otherFormatFailures() {
    String broken = generating(1, LONG_A, LONG_B);
    ai.then(
        new AiReply("end_turn", null, true, 10, 10, null, null, Duration.ofSeconds(1), null),
        reply("end_turn", answer("ok", "A", "B", "제안")));
    work.run(broken, 1);
    assertThat(row(broken)).containsEntry("state", "done");
    assertThat(outcomes(broken)).containsExactly("format_error", "ok");

    String badStatus = generating(1, LONG_A, LONG_B);
    ai.then(
        reply("end_turn", answer("maybe", "A", "B", "제안")),
        reply("end_turn", answer("ok", "A", "B", "제안")));
    work.run(badStatus, 1);
    assertThat(row(badStatus)).containsEntry("state", "done");
    assertThat(ai.calls).isEqualTo(4);
  }

  @Test
  @DisplayName("생성을 시작한 지 2분이 지났으면 형식이 깨져도 다시 만들지 않는다")
  void noRegenerateAfterTwoMinutes() {
    String id = generating(1, LONG_A, LONG_B, NOW.minus(Duration.ofMinutes(2)), OPEN_UNTIL);
    ai.then(reply("end_turn", answer("ok", "A {", "B", "제안")));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "temporary");
    assertThat(ai.calls).isEqualTo(1);
  }

  @Test
  @DisplayName("호출이 실패하면 그 종류대로 오류를 저장하고 다시 만들지 않는다")
  void callFailures() {
    String temporary = generating(1, LONG_A, LONG_B);
    ai.then(new AiCallFailed(Kind.TEMPORARY, 529, "OverloadedException"));
    work.run(temporary, 1);
    assertThat(row(temporary)).containsEntry("error_code", "temporary");
    // 응답을 받지 못했으므로 토큰 수와 종료 사유는 비어 있다 (설계서 3.3).
    assertThat(calls(temporary).getFirst())
        .containsEntry("outcome", "error")
        .containsEntry("input_tokens", null)
        .containsEntry("stop_reason", null);

    String capacity = generating(1, LONG_A, LONG_B);
    ai.then(new AiCallFailed(Kind.CAPACITY, 400, "BadRequestException"));
    work.run(capacity, 1);
    assertThat(row(capacity))
        .containsEntry("state", "error")
        .containsEntry("error_code", "capacity");
    assertThat(ai.calls).isEqualTo(2);
  }

  @Test
  @DisplayName("오류 추적으로는 AI가 막힌 때의 알림과 예상하지 못한 예외만 보내고, 잠시 뒤 다시 할 실패는 보내지 않는다 (설계서 5.3, 8)")
  void reportsToErrorTracking() {
    try (SentryEvents events = SentryEvents.start()) {
      ai.then(new AiCallFailed(Kind.TEMPORARY, 529, "OverloadedException"));
      work.run(generating(1, LONG_A, LONG_B), 1);
      assertThat(events.all()).isEmpty();

      ai.then(new AiCallFailed(Kind.CAPACITY, 400, "BadRequestException"));
      work.run(generating(1, LONG_A, LONG_B), 1);
      assertThat(events.all()).singleElement().asString().contains("AI 호출이 막힘: status=400");

      ai.then(new IllegalStateException("뜻밖의 오류 " + LONG_A));
      work.run(generating(1, LONG_A, LONG_B), 1);
      assertThat(events.all())
          .hasSize(2)
          .last()
          .asString()
          .contains("\"type\":\"IllegalStateException\"", "AnswerWork")
          .doesNotContain(LONG_A);
    }
  }

  @Test
  @DisplayName("예상하지 못한 예외도 밖으로 던지지 않고 잠시 뒤 다시 할 오류로 바꾼다")
  void unexpected() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(new IllegalStateException("뜻밖의 오류"));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "error").containsEntry("error_code", "temporary");
    // 부른 뒤의 실패일 수 있으므로 기록은 남긴다 (R-51, R-70).
    assertThat(outcomes(id)).containsExactly("error");
  }

  @Test
  @DisplayName("한 글이라도 공백을 뺀 글자가 10자 미만이면 AI를 부르지 않고 글 부족이다 (R-67)")
  void shortText() {
    String id = generating(1, "가 나 다 라 마\n바 사 아 자", LONG_B);

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "done")
        .containsEntry("result_status", "insufficient")
        .containsEntry("view_until", Timestamp.from(NOW.plus(Duration.ofDays(7))));
    assertThat(ai.calls).isZero();
    assertThat(calls(id)).isEmpty();
  }

  @Test
  @DisplayName("공백을 뺀 글자가 딱 10자면 AI를 부른다")
  void tenCharacters() {
    String id = generating(1, LONG_A, "가나다라마 바사아자차");
    ai.then(reply("end_turn", answer("ok", "A", "B", "제안")));

    work.run(id, 1);

    assertThat(ai.calls).isEqualTo(1);
    assertThat(row(id)).containsEntry("state", "done");
  }

  @Test
  @DisplayName("다시 시도로 generation이 바뀌었으면 이전 작업은 아무것도 하지 않는다 (R-13)")
  void staleGeneration() {
    String id = generating(2, LONG_A, LONG_B);

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "generating");
    assertThat(ai.calls).isZero();
    assertThat(calls(id)).isEmpty();
  }

  @Test
  @DisplayName("부르는 사이 다시 시도가 시작됐으면 늦게 온 답은 버린다 (R-13)")
  void retriedMeanwhile() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("ok", "A", "B", "제안")));
    // 부르는 사이 멈춘 생성 복구와 다시 시도가 일어난 것처럼 generation을 올린다.
    ai.onCall =
        () ->
            jdbc.sql("UPDATE sessions SET generation = 2 WHERE id = :id").param("id", id).update();

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "generating").containsEntry("generation", 2);
  }

  @Test
  @DisplayName("기한이 지난 뒤 온 답은 버리고 링크를 다시 열지 않는다 (R-44, R-48)")
  void closedLink() {
    String id = generating(1, LONG_A, LONG_B, NOW, NOW);
    ai.then(reply("end_turn", answer("ok", "A", "B", "제안")));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "generating")
        .containsEntry("view_until", Timestamp.from(NOW));
  }

  @Test
  @DisplayName("기한이 지났어도 오류는 저장한다. 기한은 바꾸지 않는다 (설계서 5.1)")
  void errorIgnoresDeadline() {
    String id = generating(1, LONG_A, LONG_B, NOW, NOW);
    ai.then(new AiCallFailed(Kind.TEMPORARY, 0, "AnthropicIoException"));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "error")
        .containsEntry("view_until", Timestamp.from(NOW));
  }

  @Test
  @DisplayName("start는 바로 돌아오고 작업은 가상 스레드에서 따로 돌아 결과를 저장한다 (설계서 5.1)")
  void startRunsInBackground() throws InterruptedException {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("ok", "A", "B", "제안")));
    var virtual = new java.util.concurrent.atomic.AtomicBoolean();
    ai.onCall = () -> virtual.set(Thread.currentThread().isVirtual());

    jobs.start(id, 1);

    long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
    while (!"done".equals(row(id).get("state")) && System.nanoTime() < deadline) {
      Thread.sleep(20);
    }
    assertThat(row(id)).containsEntry("state", "done");
    assertThat(virtual).isTrue();
  }

  @Test
  @DisplayName("호출 기록을 남기지 못해도 답은 저장한다")
  void recordFailureDoesNotBlock() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("ok", "A", "B", "제안")));
    // 하루 상한을 센 뒤, 부르는 동안 기록할 테이블을 없앤다.
    ai.onCall = () -> jdbc.sql("ALTER TABLE llm_calls RENAME TO llm_calls_off").update();
    try {
      work.run(id, 1);
    } finally {
      jdbc.sql("ALTER TABLE llm_calls_off RENAME TO llm_calls").update();
    }

    assertThat(row(id)).containsEntry("state", "done");
    assertThat(calls(id)).isEmpty();
  }

  @Test
  @DisplayName("칸 앞뒤의 공백과 줄바꿈만 지우고 저장한다 (설계서 5.3)")
  void stripsEnds() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(reply("end_turn", answer("ok", " A의 마음\n", "B의\n마음 ", "\n제안\n\n")));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("a_feeling", "A의 마음")
        .containsEntry("b_feeling", "B의\n마음")
        .containsEntry("suggestion", "제안");
  }

  @Test
  @DisplayName("널 문자가 섞인 답은 저장하지 않고 형식 실패로 다시 만든다 (T-35)")
  void controlCharRegenerates() {
    String id = generating(1, LONG_A, LONG_B);
    ai.then(
        reply("end_turn", answer("ok", "A의 마음\u0000", "B", "제안")),
        reply("end_turn", answer("ok", "A의 마음", "B", "제안")));

    work.run(id, 1);

    assertThat(row(id)).containsEntry("state", "done").containsEntry("a_feeling", "A의 마음");
    assertThat(outcomes(id)).containsExactly("format_error", "ok");
  }

  @Test
  @DisplayName("시작한 지 5분 넘게 generating이면 error(temporary)로 바꾸고, 5분 안이면 두다 (R-12)")
  void recoversStuck() {
    String stuck = generating(1, LONG_A, LONG_B, NOW.minus(Duration.ofMinutes(6)), OPEN_UNTIL);
    String recent = generating(1, LONG_A, LONG_B, NOW.minus(Duration.ofMinutes(4)), OPEN_UNTIL);

    assertThat(recovery.recover()).isPositive();

    assertThat(row(stuck)).containsEntry("state", "error").containsEntry("error_code", "temporary");
    assertThat(row(recent)).containsEntry("state", "generating");
    // 여러 번 돌아도 결과가 같다 (설계서 6장).
    assertThat(recovery.recover()).isZero();
    assertThat(row(recent)).containsEntry("state", "generating");
  }

  @Test
  @DisplayName("복구 뒤 다시 시도했으면, 늦게 끝난 이전 작업은 결과를 덮어쓰지 않는다 (R-12)")
  void lateJobAfterRecovery() {
    String id = generating(1, LONG_A, LONG_B, NOW.minus(Duration.ofMinutes(6)), OPEN_UNTIL);
    // 이전 작업이 AI 답을 기다리는 사이에 복구되고, 사용자가 다시 시도한다.
    ai.onCall =
        () -> {
          recovery.recover();
          assertThat(sessions.retry(id, NOW)).contains(2);
        };
    ai.then(reply("end_turn", answer("ok", "늦은 A", "늦은 B", "늦은 제안")));

    work.run(id, 1);

    assertThat(row(id))
        .containsEntry("state", "generating")
        .containsEntry("generation", 2)
        .containsEntry("a_feeling", null);
  }

  private List<Map<String, Object>> calls(String id) {
    return jdbc.sql("SELECT * FROM llm_calls WHERE session_id = :id ORDER BY id")
        .param("id", id)
        .query()
        .listOfRows();
  }

  private List<String> outcomes(String id) {
    return calls(id).stream().map(r -> (String) r.get("outcome")).toList();
  }

  private String generating(int generation, String aText, String bText) {
    return generating(generation, aText, bText, NOW, OPEN_UNTIL);
  }

  private String generating(
      int generation, String aText, String bText, Instant since, Instant viewUntil) {
    String id = UUID.randomUUID().toString();
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, created_at,
                b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', 'A', :aText, 'B', :bText, :since, :since, :since,
                :generation, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("aText", aText)
        .param("bText", bText)
        .param("since", Timestamp.from(since))
        .param("generation", generation)
        .param("expires", Timestamp.from(NOW.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(viewUntil))
        .update();
    return id;
  }

  private Map<String, Object> row(String id) {
    return jdbc.sql(
            """
            SELECT state, result_status, a_feeling, b_feeling, suggestion, error_code,
                completed_at, view_until, generation
            FROM sessions WHERE id = :id
            """)
        .param("id", id)
        .query()
        .singleRow();
  }

  private static Answer answer(String status, String a, String b, String suggestion) {
    return new Answer(status, "", a, b, suggestion);
  }

  private static AiReply reply(String stopReason, Answer answer) {
    return new AiReply(stopReason, answer, false, 100, 50, null, null, Duration.ofSeconds(1), null);
  }
}
