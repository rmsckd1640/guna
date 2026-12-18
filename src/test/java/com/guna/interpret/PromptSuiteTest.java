package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 지시문 시험 묶음 (T-35). 지어낸 사례({@code prompt-suite/cases.json})를 실제 Anthropic으로 앱과 같은 경로({@link
 * AnswerWork})로 돌려, 답과 호출 기록을 {@code build/prompt-suite.md}에 쓴다. 다시 만들기, {@code llm_calls},
 * 설정({@code guna.ai}, {@code guna.answer})은 앱과 똑같다. 돈이 들므로 {@code GUNA_REAL_CALL=1}과 키가 있을 때만 돈다.
 */
@EnabledIfEnvironmentVariable(named = "GUNA_REAL_CALL", matches = "1")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
@Import({TestcontainersConfiguration.class, PromptSuiteTest.Recording.class})
@SpringBootTest(properties = "guna.answer.recover-every=1d")
class PromptSuiteTest {

  /** 상대에게 보이는 칸에 한 사람의 글이 공백을 빼고 이 글자 수보다 길게 그대로 나오면 표시한다 (P-2). 판단은 사람이 한다. */
  private static final int COPY_MARK = 15;

  record Case(String id, String relation, String aName, String aText, String bName, String bText) {}

  /** 부를 때마다 결과를 모아 둔다. 형식 실패의 원문을 보기 위해서다. 지어낸 사례라 원문을 파일에 써도 된다. */
  static class RecordingInterpreter implements Interpreter {
    final Interpreter real;
    final List<AiReply> replies = new CopyOnWriteArrayList<>();

    RecordingInterpreter(Interpreter real) {
      this.real = real;
    }

    @Override
    public AiReply interpret(Statements statements) {
      AiReply reply = real.interpret(statements);
      replies.add(reply);
      return reply;
    }

    @Override
    public String model() {
      return real.model();
    }

    @Override
    public String promptVersion() {
      return real.promptVersion();
    }

    @Override
    public boolean example() {
      return real.example();
    }
  }

  @TestConfiguration
  static class Recording {
    @Bean
    @Primary
    RecordingInterpreter recordingInterpreter(@Qualifier("interpreter") Interpreter real) {
      return new RecordingInterpreter(real);
    }
  }

  // 테스트의 앱은 키 없이 뜨게 되어 있으므로(build.gradle.kts), 이 시험만 셸의 키를 넣는다.
  @DynamicPropertySource
  static void apiKey(DynamicPropertyRegistry registry) {
    registry.add("guna.ai.api-key", () -> System.getenv("ANTHROPIC_API_KEY"));
  }

  @Autowired AnswerWork work;
  @Autowired RecordingInterpreter ai;
  @Autowired JdbcClient jdbc;
  @Autowired Clock clock;

  @Value("${guna.ai.effort}")
  String effort;

  @Test
  @DisplayName("지어낸 사례를 실제로 돌려 답과 호출 기록을 남긴다")
  void run() throws IOException {
    assertThat(ai.example()).isFalse();
    List<Case> cases;
    try (InputStream in = getClass().getResourceAsStream("/prompt-suite/cases.json")) {
      cases = JsonMapper.builder().build().readValue(in, new TypeReference<List<Case>>() {});
    }

    List<String> rows = new ArrayList<>();
    List<String> details = new ArrayList<>();
    int calls = 0;
    int formatErrors = 0;
    int copies = 0;
    long maxLatency = 0;
    for (Case c : cases) {
      String id = insert(c);
      ai.replies.clear();
      work.run(id, 1);
      List<String> failures = new ArrayList<>();
      for (AiReply reply : ai.replies) {
        AnswerCheck.Problem problem =
            "end_turn".equals(reply.stopReason()) ? AnswerWork.formatProblem(reply) : null;
        if (problem != null) {
          failures.add(
              "- 형식 실패 reason=%s field=%s, 원문:\n\n```\n%s\n```\n"
                  .formatted(problem.reason(), problem.field(), reply.raw()));
        }
      }
      Map<String, Object> s =
          jdbc.sql(
                  "SELECT state, result_status, error_code, a_feeling, b_feeling, suggestion"
                      + " FROM sessions WHERE id = :id")
              .param("id", id)
              .query()
              .singleRow();
      List<Map<String, Object>> log =
          jdbc.sql(
                  "SELECT outcome, latency_ms, input_tokens, output_tokens, cache_read_tokens"
                      + " FROM llm_calls WHERE session_id = :id ORDER BY id")
              .param("id", id)
              .query()
              .listOfRows();
      calls += log.size();
      formatErrors +=
          (int) log.stream().filter(r -> "format_error".equals(r.get("outcome"))).count();
      for (Map<String, Object> r : log) {
        maxLatency = Math.max(maxLatency, ((Number) r.get("latency_ms")).longValue());
      }

      String result =
          "done".equals(s.get("state"))
              ? (String) s.get("result_status")
              : s.get("state") + "(" + s.get("error_code") + ")";
      List<String> marks = new ArrayList<>();
      for (String field : List.of("a_feeling", "b_feeling", "suggestion")) {
        String value = (String) s.get(field);
        for (var source :
            List.of(Map.entry(c.aName(), c.aText()), Map.entry(c.bName(), c.bText()))) {
          String copied = longestCommon(value, source.getValue());
          if (copied.length() > COPY_MARK) {
            marks.add(
                field
                    + "에 "
                    + source.getKey()
                    + "의 글 "
                    + copied.length()
                    + "자: \""
                    + copied
                    + "\"");
          }
        }
      }
      copies += marks.isEmpty() ? 0 : 1;
      rows.add(
          "| %s | %s | %s | %s | %s | %s |"
              .formatted(
                  c.id(),
                  c.relation(),
                  result,
                  String.join(", ", log.stream().map(r -> (String) r.get("outcome")).toList()),
                  String.join(
                      ", ",
                      log.stream()
                          .map(r ->
                              "%.1f초"
                                  .formatted(((Number) r.get("latency_ms")).longValue() / 1000.0))
                          .toList()),
                  marks.isEmpty() ? "" : "표시 " + marks.size()));
      details.add(
          """
          ### %s (%s)

          - 결과: %s
          - %s의 마음: %s
          - %s의 마음: %s
          - 제안: %s
          - 호출: %s
          %s\
          """
              .formatted(
                  c.id(),
                  c.relation(),
                  result,
                  c.aName(),
                  s.get("a_feeling"),
                  c.bName(),
                  s.get("b_feeling"),
                  s.get("suggestion"),
                  log,
                  (marks.isEmpty() ? "" : "- 옮겨 적은 글 표시: " + String.join(" / ", marks) + "\n")
                      + String.join("", failures)));
    }

    String report =
        """
        # 지시문 시험 결과

        - 모델: %s, effort: %s, 지시문 버전: %s
        - 사례 %d개, 호출 %d번, 형식 실패(`format_error`) %d번, 가장 오래 걸린 호출 %.1f초
        - 한 사람의 글을 공백 빼고 %d자 넘게 그대로 옮긴 표시가 있는 사례: %d개 (판단은 사람이 한다, P-2)

        | 사례 | 관계 | 결과 | 호출 결과 | 걸린 시간 | 옮겨 적음 |
        |---|---|---|---|---|---|
        %s

        %s
        """
            .formatted(
                ai.model(),
                effort,
                ai.promptVersion(),
                cases.size(),
                calls,
                formatErrors,
                maxLatency / 1000.0,
                COPY_MARK,
                copies,
                String.join("\n", rows),
                String.join("\n", details));
    Path out = Path.of("build", "prompt-suite.md");
    Files.writeString(out, report, StandardCharsets.UTF_8);
  }

  private String insert(Case c) {
    Instant now = clock.instant();
    String id = UUID.randomUUID().toString();
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, created_at,
                b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', :aName, :aText, :bName, :bText, :now, :now, :now, 1,
                :expires, :viewUntil)
            """)
        .param("id", id)
        .param("aName", c.aName())
        .param("aText", c.aText())
        .param("bName", c.bName())
        .param("bText", c.bText())
        .param("now", Timestamp.from(now))
        .param("expires", Timestamp.from(now.plus(Duration.ofDays(90))))
        .param("viewUntil", Timestamp.from(now.plus(Duration.ofDays(7))))
        .update();
    return id;
  }

  /** 두 글에 공백을 빼고 똑같이 들어 있는 가장 긴 부분. */
  static String longestCommon(String answer, String source) {
    if (answer == null || source == null) {
      return "";
    }
    String a = answer.replaceAll("\\s", "");
    String b = source.replaceAll("\\s", "");
    int[] prev = new int[b.length() + 1];
    int best = 0;
    int end = 0;
    for (int i = 1; i <= a.length(); i++) {
      int[] cur = new int[b.length() + 1];
      for (int j = 1; j <= b.length(); j++) {
        if (a.charAt(i - 1) == b.charAt(j - 1)) {
          cur[j] = prev[j - 1] + 1;
          if (cur[j] > best) {
            best = cur[j];
            end = i;
          }
        }
      }
      prev = cur;
    }
    return a.substring(end - best, end);
  }
}
