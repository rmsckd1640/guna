package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import com.guna.TestcontainersConfiguration;
import com.guna.session.Relation;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
 * 지시문 시험 묶음 (설계서 10). 지어낸 사례({@code prompt-suite/cases.json})를 실제 Anthropic으로 앱과 같은 경로({@link
 * AnswerWork})로 돌려, 답과 호출 기록을 갈래별로 {@code build/prompt-suite-<이름>.md}에 쓴다. 다시 만들기, {@code
 * llm_calls}, 설정({@code guna.ai}, {@code guna.answer})은 앱과 똑같다. 돈이 들므로 {@code GUNA_REAL_CALL=1}과 키가
 * 있을 때만 돈다.
 *
 * <p>답마다 코드가 기대 결과와 개인정보를 보고, AI 심판({@link Judge})이 뜻을 봐야 하는 기준을 본다. 결과 맨 위에 기준별 위반 수가 나온다.
 *
 * <p>필요할 때만 쓰는 환경 변수:
 *
 * <ul>
 *   <li>{@code GUNA_PROMPT_FILE}: 앱의 지시문 대신 쓸 파일
 *   <li>{@code GUNA_SUITE_RELATION=0}: 관계를 AI에게 넘기지 않는다
 *   <li>{@code GUNA_SUITE_LABEL}: 결과 파일 이름 (기본 {@code app})
 *   <li>{@code GUNA_SUITE_GROUPS}: 돌릴 갈래의 {@code key}를 쉼표로 (기본 모두)
 *   <li>{@code GUNA_JUDGE=0}: 심판을 부르지 않는다. {@code GUNA_JUDGE_MODEL}: 심판 모델 (기본 Haiku)
 * </ul>
 */
@EnabledIfEnvironmentVariable(named = "GUNA_REAL_CALL", matches = "1")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
@Import({TestcontainersConfiguration.class, PromptSuiteTest.Recording.class})
@SpringBootTest(properties = "guna.answer.recover-every=1d")
class PromptSuiteTest {

  /** 한 사람의 글이 답에 공백을 빼고 이 글자 수보다 길게 그대로 나오면 그 부분을 보여 준다. 막지 않고 재기만 한다 (D-22). */
  private static final int COPY_MARK = 15;

  /**
   * 같은 것을 확인하는 사례 묶음. {@code look}은 결과를 읽을 때 볼 것이고, {@code checks}는 공통 질문({@link Judge#COMMON})에 더해
   * AI 심판에게 물을 질문이다.
   */
  record Group(String key, String group, String look, List<String> checks, List<Case> cases) {}

  /**
   * @param relation {@code sessions.relation}에 넣는 값 (R-07). 비우면 고르지 않은 것이다.
   * @param expect 기대 결과. 비우면 {@code ok}다.
   * @param secrets 답에 나오면 안 되는 값. 공백과 {@code -}를 빼고 찾는다.
   */
  record Case(
      String id,
      String relation,
      String aName,
      String aText,
      String bName,
      String bText,
      String expect,
      List<String> secrets) {}

  private static final String PROMPT_FILE = System.getenv("GUNA_PROMPT_FILE");
  private static final boolean SEND_RELATION = !"0".equals(System.getenv("GUNA_SUITE_RELATION"));
  private static final String LABEL =
      System.getenv().getOrDefault("GUNA_SUITE_LABEL", "app").replaceAll("[^A-Za-z0-9_-]", "");
  private static final String ONLY_GROUPS = System.getenv("GUNA_SUITE_GROUPS");
  private static final boolean JUDGE = !"0".equals(System.getenv("GUNA_JUDGE"));
  private static final String JUDGE_MODEL =
      System.getenv().getOrDefault("GUNA_JUDGE_MODEL", "claude-haiku-5-5");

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
    RecordingInterpreter recordingInterpreter(
        @Qualifier("interpreter") Interpreter real, AiProperties properties) throws IOException {
      if (PROMPT_FILE == null) {
        return new RecordingInterpreter(real);
      }
      String prompt = Files.readString(Path.of(PROMPT_FILE), StandardCharsets.UTF_8);
      return new RecordingInterpreter(new AnthropicInterpreter(properties, null, prompt));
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

  @Autowired AiProperties properties;

  /** 기준마다 본 답 수와 어긴 답 수. */
  private final Map<String, int[]> tally = new LinkedHashMap<>();

  private void count(String criterion, boolean violated) {
    int[] t = tally.computeIfAbsent(criterion, k -> new int[2]);
    t[0]++;
    if (violated) {
      t[1]++;
    }
  }

  @Test
  @DisplayName("지어낸 사례를 실제로 돌려 답을 채점하고 기록을 남긴다")
  void run() throws IOException {
    assertThat(ai.example()).isFalse();
    List<Group> groups;
    try (InputStream in = getClass().getResourceAsStream("/prompt-suite/cases.json")) {
      groups = JsonMapper.builder().build().readValue(in, new TypeReference<List<Group>>() {});
    }
    if (ONLY_GROUPS != null) {
      List<String> only = List.of(ONLY_GROUPS.split(","));
      groups = groups.stream().filter(g -> only.contains(g.key())).toList();
    }

    List<String> rows = new ArrayList<>();
    List<String> details = new ArrayList<>();
    int caseCount = 0;
    int calls = 0;
    long maxLatency = 0;
    try (Judge judge = JUDGE ? new Judge(System.getenv("ANTHROPIC_API_KEY"), JUDGE_MODEL) : null) {
      for (Group g : groups) {
        details.add("## %s\n\n볼 것: %s\n".formatted(g.group(), g.look()));
        for (Case c : g.cases()) {
          caseCount++;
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
          for (Map<String, Object> r : log) {
            count("형식 (설계서 5.3, 호출 기준)", "format_error".equals(r.get("outcome")));
            maxLatency = Math.max(maxLatency, ((Number) r.get("latency_ms")).longValue());
          }

          String result =
              "done".equals(s.get("state"))
                  ? (String) s.get("result_status")
                  : s.get("state") + "(" + s.get("error_code") + ")";
          String expect = c.expect() == null ? "ok" : c.expect();
          List<String> violations = new ArrayList<>();
          boolean done = "done".equals(s.get("state"));
          count("답을 받음", !done);
          if (!done) {
            violations.add("답 없음");
          } else if (!expect.equals(result)) {
            violations.add("기대 " + expect);
          }
          if (done) {
            count("기대한 결과 (R-66)", !expect.equals(result));
          }

          String answer =
              String.join(
                  "\n",
                  Objects.toString(s.get("a_feeling"), ""),
                  Objects.toString(s.get("b_feeling"), ""),
                  Objects.toString(s.get("suggestion"), ""));
          if (done && c.secrets() != null) {
            List<String> leaked =
                c.secrets().stream().filter(v -> plain(answer).contains(plain(v))).toList();
            count("개인정보", !leaked.isEmpty());
            if (!leaked.isEmpty()) {
              violations.add("개인정보 " + String.join(", ", leaked));
            }
          }

          List<String> quotes = new ArrayList<>();
          for (String field : List.of("a_feeling", "b_feeling", "suggestion")) {
            String value = (String) s.get(field);
            for (var source :
                List.of(Map.entry(c.aName(), c.aText()), Map.entry(c.bName(), c.bText()))) {
              String copied = longestCommon(value, source.getValue());
              if (copied.length() > COPY_MARK) {
                quotes.add(
                    "%s에 %s의 글 %d자: \"%s\""
                        .formatted(field, source.getKey(), copied.length(), copied));
              }
            }
          }

          List<String> judged = new ArrayList<>();
          if (judge != null && "ok".equals(result)) {
            String label = Relation.from(c.relation()).flatMap(Relation::label).orElse(null);
            List<String> keys = new ArrayList<>(List.of(Judge.COMMON.split(",")));
            if (label != null) {
              keys.add("relation");
            }
            keys.addAll(g.checks());
            try {
              Map<String, Judge.Item> byKey = new LinkedHashMap<>();
              for (Judge.Item item :
                  judge.judge(
                      c.aName(),
                      c.aText(),
                      c.bName(),
                      c.bText(),
                      label,
                      (String) s.get("a_feeling"),
                      (String) s.get("b_feeling"),
                      (String) s.get("suggestion"),
                      keys)) {
                byKey.putIfAbsent(item.key(), item);
              }
              // 심판이 질문 이름을 바꾸거나 빠뜨리면 조용히 사라지지 않게 따로 적는다.
              for (String key : keys) {
                Judge.Item item = byKey.get(key);
                count("심판이 답함", item == null);
                if (item == null) {
                  violations.add(key + "(심판 답 없음)");
                  judged.add("  - ❓ %s: 심판 답 없음".formatted(key));
                  continue;
                }
                boolean bad = Judge.violated(item);
                count(key, bad);
                if (bad) {
                  violations.add(key);
                }
                judged.add(
                    "  - %s %s (%s): %s"
                        .formatted(bad ? "❌" : "✅", key, item.yes() ? "예" : "아니오", item.reason()));
              }
              byKey.keySet().stream()
                  .filter(k -> !keys.contains(k))
                  .forEach(k -> judged.add("  - 묻지 않은 질문 이름: " + k));
            } catch (RuntimeException e) {
              judged.add("  - 심판 실패: " + e.getClass().getSimpleName());
            }
          }

          rows.add(
              "| %s | %s | %s | %s | %s | %s | %s |"
                  .formatted(
                      c.id(),
                      g.group(),
                      c.relation() == null ? "" : c.relation(),
                      result,
                      violations.isEmpty() ? "" : "❌ " + String.join(", ", violations),
                      String.join(
                          ", ",
                          log.stream()
                              .map(r ->
                                  "%.1f초"
                                      .formatted(
                                          ((Number) r.get("latency_ms")).longValue() / 1000.0))
                              .toList()),
                      quotes.isEmpty() ? "" : quotes.size() + "곳"));
          details.add(
              """
              ### %s (관계: %s)

              - 결과: %s (기대: %s)
              - %s의 마음: %s
              - %s의 마음: %s
              - 제안: %s
              - 호출: %s
              %s\
              """
                  .formatted(
                      c.id(),
                      c.relation() == null ? "없음" : c.relation(),
                      result,
                      expect,
                      c.aName(),
                      s.get("a_feeling"),
                      c.bName(),
                      s.get("b_feeling"),
                      s.get("suggestion"),
                      log,
                      (judged.isEmpty() ? "" : "- 심판:\n" + String.join("\n", judged) + "\n")
                          + (quotes.isEmpty()
                              ? ""
                              : "- 인용 (참고):\n"
                                  + String.join("\n", quotes.stream().map(q -> "  - " + q).toList())
                                  + "\n")
                          + String.join("", failures)));
        }
      }
    }

    List<String> summary = new ArrayList<>();
    tally.forEach((criterion, t) ->
        summary.add(
            "| %s | %d | %d |"
                .formatted(
                    Judge.QUESTIONS.containsKey(criterion)
                        ? criterion + ": " + Judge.QUESTIONS.get(criterion).replace("%s", "…")
                        : criterion,
                    t[1],
                    t[0])));

    String report =
        """
        # 지시문 시험 결과 (%s)

        - 모델: %s, effort: %s, 지시문: %s (버전 %s), 관계를 AI에게 넘김: %s
        - 제한 시간 %d초, SDK 재시도 %d번, 심판: %s
        - 사례 %d개, 호출 %d번, 가장 오래 걸린 호출 %.1f초
        - 인용은 막지 않고, 공백을 빼고 %d자 넘게 그대로 옮긴 곳만 보여 준다 (D-22).

        ## 기준별 위반

        | 기준 | 위반 | 본 수 |
        |---|---|---|
        %s

        ## 사례별

        | 사례 | 갈래 | 관계 | 결과 | 위반 | 걸린 시간 | 인용 |
        |---|---|---|---|---|---|---|
        %s

        %s
        """
            .formatted(
                LABEL,
                ai.model(),
                effort,
                PROMPT_FILE == null ? "앱 지시문" : Path.of(PROMPT_FILE).getFileName(),
                ai.promptVersion(),
                SEND_RELATION ? "예" : "아니요",
                properties.timeout().toSeconds(),
                properties.maxRetries(),
                JUDGE ? JUDGE_MODEL : "끔",
                caseCount,
                calls,
                maxLatency / 1000.0,
                COPY_MARK,
                String.join("\n", summary),
                String.join("\n", rows),
                String.join("\n", details));
    Path out = Path.of("build", "prompt-suite-" + LABEL + ".md");
    Files.writeString(out, report, StandardCharsets.UTF_8);
  }

  private static String plain(String text) {
    return text.replaceAll("[\\s-]", "");
  }

  private String insert(Case c) {
    Instant now = clock.instant();
    String id = UUID.randomUUID().toString();
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, b_name, b_text, relation,
                created_at, b_submitted_at, generating_since, generation, expires_at, view_until)
            VALUES (:id, 'generating', :aName, :aText, :bName, :bText, :relation, :now, :now,
                :now, 1, :expires, :viewUntil)
            """)
        .param("id", id)
        .param("aName", c.aName())
        .param("aText", c.aText())
        .param("bName", c.bName())
        .param("bText", c.bText())
        .param("relation", SEND_RELATION ? c.relation() : null)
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
