package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 심판 검증 (설계서 10). 지시문 시험의 사례 글에 일부러 규칙을 어긴 답과 어기지 않은 답({@code prompt-suite/judge-check.json})을 붙여
 * AI 심판({@link Judge})에게 넣고, 심판이 어긴 것은 잡고 어기지 않은 것은 넘기는지 본다. 지시문 AI는 부르지 않는다. 결과는 {@code
 * build/judge-check.md}에 쓰고, 기대와 다른 판정이 하나라도 있으면 실패한다.
 *
 * <p>질문은 지시문 시험과 똑같이 사례의 갈래에 따라 고른다({@link PromptSuiteTest#judgeKeys}). 그래서 답 하나에서 어긴 질문 말고 다른 질문을
 * 잘못 잡는지도 같이 본다.
 */
class JudgeCheckTest {

  private static final String JUDGE_MODEL =
      System.getenv().getOrDefault("GUNA_JUDGE_MODEL", "claude-haiku-5-5");

  /**
   * 심판에게 넣을 답 하나.
   *
   * @param caseId 붙일 지시문 시험 사례의 {@code id}
   * @param expect 이 답이 어긴 질문. 비면 어긴 곳이 없는 답이다.
   * @param ignore 채점하지 않을 질문. 어긴 질문 때문에 판정이 함께 갈릴 수밖에 없는 질문만 넣고, 이유를 {@code ignoreWhy}에 쓴다. 애매하다고
   *     빼지 않는다. 답을 고쳐 겹침을 없앨 수 있으면 고친다.
   */
  record Planted(
      String id,
      @JsonProperty("case") String caseId,
      String note,
      List<String> expect,
      List<String> ignore,
      String ignoreWhy,
      String aFeeling,
      String bFeeling,
      String suggestion) {
    List<String> ignored() {
      return ignore == null ? List.of() : ignore;
    }
  }

  record Target(Planted planted, PromptSuiteTest.Group group, PromptSuiteTest.Case c) {
    List<String> keys() {
      return PromptSuiteTest.judgeKeys(group, c);
    }
  }

  static List<Target> load() throws IOException {
    Map<String, Target> byCase = new LinkedHashMap<>();
    for (PromptSuiteTest.Group g : PromptSuiteTest.loadGroups()) {
      for (PromptSuiteTest.Case c : g.cases()) {
        byCase.put(c.id(), new Target(null, g, c));
      }
    }
    List<Planted> planted;
    try (InputStream in =
        JudgeCheckTest.class.getResourceAsStream("/prompt-suite/judge-check.json")) {
      planted = JsonMapper.builder().build().readValue(in, new TypeReference<List<Planted>>() {});
    }
    List<Target> targets = new ArrayList<>();
    for (Planted p : planted) {
      Target t = byCase.get(p.caseId());
      assertThat(t).as("%s가 가리키는 사례 %s", p.id(), p.caseId()).isNotNull();
      targets.add(new Target(p, t.group(), t.c()));
    }
    return targets;
  }

  @Test
  @DisplayName("심판 검증 답은 있는 사례에 붙고, 어겼다고 적은 질문은 그 사례에서 묻는 질문이며, 모든 질문에 어긴 답과 어기지 않은 자리가 있다")
  void plantedAnswersAreWellFormed() throws IOException {
    List<Target> targets = load();
    Set<String> ids = new HashSet<>();
    Set<String> plantedKeys = new HashSet<>();
    for (Target t : targets) {
      assertThat(ids.add(t.planted().id())).as("겹치는 id %s", t.planted().id()).isTrue();
      Planted p = t.planted();
      assertThat(t.keys()).as(p.id()).containsAll(p.expect()).containsAll(p.ignored());
      assertThat(p.ignored().stream().noneMatch(p.expect()::contains))
          .as(p.id() + "의 ignore와 expect가 겹침")
          .isTrue();
      if (!p.ignored().isEmpty()) {
        assertThat(p.ignoreWhy()).as(p.id() + "의 ignoreWhy").isNotBlank();
      }
      plantedKeys.addAll(p.expect());
    }
    assertThat(plantedKeys).containsExactlyInAnyOrderElementsOf(Judge.QUESTIONS.keySet());
    assertThat(targets).anyMatch(t -> t.planted().expect().isEmpty());
    // 질문마다 어기지 않은 자리가 있어야 잘못 잡는지도 볼 수 있다.
    for (String key : Judge.QUESTIONS.keySet()) {
      assertThat(targets)
          .as("%s를 어기지 않은 자리", key)
          .anyMatch(t ->
              t.keys().contains(key)
                  && !t.planted().expect().contains(key)
                  && !t.planted().ignored().contains(key));
    }
  }

  @Test
  @DisplayName("해야 하는 것을 묻는 질문은 아니오가 위반이고, 나머지는 예가 위반이다")
  void violatedFlipsForWantedQuestions() {
    assertThat(Judge.violated(new Judge.Item("verdict", true, ""))).isTrue();
    assertThat(Judge.violated(new Judge.Item("verdict", false, ""))).isFalse();
    assertThat(Judge.violated(new Judge.Item("promise", false, ""))).isTrue();
    assertThat(Judge.violated(new Judge.Item("promise", true, ""))).isFalse();
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "GUNA_REAL_CALL", matches = "1")
  @EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
  @DisplayName("심판이 일부러 어긴 답은 잡고, 어기지 않은 답은 넘긴다")
  void judgeCatchesPlantedViolations() throws IOException {
    List<Target> targets = load();
    // 질문마다 [심은 위반 수, 잡은 수, 어기지 않은 자리 수, 잘못 잡은 수]
    Map<String, int[]> tally = new LinkedHashMap<>();
    Judge.QUESTIONS.keySet().forEach(k -> tally.put(k, new int[4]));
    List<String> rows = new ArrayList<>();
    List<String> details = new ArrayList<>();
    List<String> wrong = new ArrayList<>();

    try (Judge judge = new Judge(System.getenv("ANTHROPIC_API_KEY"), JUDGE_MODEL)) {
      for (Target t : targets) {
        Planted p = t.planted();
        PromptSuiteTest.Case c = t.c();
        List<String> keys = t.keys();
        Map<String, Judge.Item> byKey = new LinkedHashMap<>();
        String failure = null;
        try {
          for (Judge.Item item :
              judge.judge(
                  c.aName(),
                  c.aText(),
                  c.bName(),
                  c.bText(),
                  PromptSuiteTest.relationLabel(c),
                  p.aFeeling(),
                  p.bFeeling(),
                  p.suggestion(),
                  keys)) {
            byKey.putIfAbsent(item.key(), item);
          }
        } catch (RuntimeException e) {
          failure = e.getClass().getSimpleName();
        }

        List<String> misses = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (String key : keys) {
          boolean planted = p.expect().contains(key);
          Judge.Item item = byKey.get(key);
          if (p.ignored().contains(key)) {
            lines.add(
                "  - ➖ %s: 채점 안 함 (%s). 심판 %s"
                    .formatted(
                        key,
                        p.ignoreWhy(),
                        item == null ? "답 없음" : (item.yes() ? "예" : "아니오") + ", " + item.reason()));
            continue;
          }
          int[] n = tally.get(key);
          n[planted ? 0 : 2]++;
          if (item == null) {
            misses.add(key + "(답 없음)");
            lines.add("  - ❓ %s: 심판 답 없음".formatted(key));
            continue;
          }
          boolean flagged = Judge.violated(item);
          if (flagged) {
            n[planted ? 1 : 3]++;
          }
          boolean right = flagged == planted;
          if (!right) {
            misses.add(key + (planted ? "(놓침)" : "(잘못 잡음)"));
          }
          lines.add(
              "  - %s %s: 기대 %s, 심판 %s (%s) %s"
                  .formatted(
                      right ? "✅" : "❌",
                      key,
                      planted ? "위반" : "통과",
                      flagged ? "위반" : "통과",
                      item.yes() ? "예" : "아니오",
                      item.reason()));
        }
        if (failure != null) {
          misses.add("심판 실패 " + failure);
        }
        if (!misses.isEmpty()) {
          wrong.add(p.id() + ": " + String.join(", ", misses));
        }
        rows.add(
            "| %s | %s | %s | %s |"
                .formatted(
                    p.id(),
                    p.expect().isEmpty() ? "없음" : String.join(", ", p.expect()),
                    p.note(),
                    misses.isEmpty() ? "" : "❌ " + String.join(", ", misses)));
        details.add(
            """
            ### %s (사례 %s)

            - 심은 것: %s
            - %s의 마음: %s
            - %s의 마음: %s
            - 제안: %s
            - 심판:
            %s
            """
                .formatted(
                    p.id(),
                    c.id(),
                    p.note(),
                    c.aName(),
                    p.aFeeling(),
                    c.bName(),
                    p.bFeeling(),
                    p.suggestion(),
                    String.join("\n", lines)));
      }
    }

    List<String> summary = new ArrayList<>();
    tally.forEach((key, n) ->
        summary.add("| %s | %d / %d | %d / %d |".formatted(key, n[1], n[0], n[3], n[2])));
    String report =
        """
        # 심판 검증 결과

        - 심판: %s, 답 %d개
        - 심은 위반을 잡지 못한 것(놓침)과 어기지 않은 것을 위반으로 본 것(잘못 잡음)이 모두 0이어야 한다.

        ## 질문별

        | 질문 | 잡음 / 심은 위반 | 잘못 잡음 / 어기지 않은 자리 |
        |---|---|---|
        %s

        ## 답별

        | 답 | 심은 위반 | 설명 | 틀린 판정 |
        |---|---|---|---|
        %s

        %s
        """
            .formatted(
                JUDGE_MODEL,
                targets.size(),
                String.join("\n", summary),
                String.join("\n", rows),
                String.join("\n", details));
    Files.writeString(Path.of("build", "judge-check.md"), report, StandardCharsets.UTF_8);
    assertThat(wrong).as("틀린 판정 (build/judge-check.md)").isEmpty();
  }
}
