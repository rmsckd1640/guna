package com.guna.interpret;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 실제 Anthropic을 불러 걸리는 시간과 토큰 수를 잰다 (T-30). 돈이 들므로 {@code GUNA_REAL_CALL=1}과 키가 있을 때만 돈다. 글은 지어낸
 * 사례이고, 결과는 {@code build/real-call.md}에 쓴다. 제한 시간을 재려는 것이므로 시도마다의 제한을 넉넉히 두고 재시도는 하지 않는다. 모델은 환경 변수
 * {@code MODEL}을 따른다. {@code max_tokens}와 {@code effort}는 아래에 직접 적었으므로, {@code application.yml}의
 * {@code guna.ai}를 바꾸면 여기도 맞춰 바꾼다.
 */
@EnabledIfEnvironmentVariable(named = "GUNA_REAL_CALL", matches = "1")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class RealCallTimingTest {

  private static final Statements SHORT =
      new Statements(
          "하늘",
          "주말에 같이 본가에 가기로 했는데 바다가 전날 밤에 피곤하다고 못 가겠대요. 엄마가 음식까지 다 해 놓으셨는데 저 혼자 가서 변명했어요. 미리 말해 줬으면 덜 속상했을 거예요.",
          "바다",
          "한 주 내내 야근해서 정말 몸이 안 좋았어요. 가기 싫어서가 아니라 갈 힘이 없었는데, 하늘이는 제 상태보다 약속만 신경 쓰는 것 같아서 서운했어요.");

  private static final Statements LONG =
      new Statements(
          "수아",
          """
          같이 산 지 1년이 넘었는데 집안일 나누는 문제로 또 싸웠어요. 처음에 정할 때는 요리는 제가, 설거지와 빨래는 도윤이가 하기로 했어요. \
          그런데 몇 달 전부터 도윤이가 회사 일이 많다며 설거지를 미루기 시작했고, 싱크대에 그릇이 이틀씩 쌓여 있는 날이 많아졌어요. \
          저도 일을 하고 들어와서 저녁을 차리는데, 차리려고 보면 쓸 그릇이 없어서 먼저 설거지부터 해야 해요. 그게 몇 번이면 괜찮은데 거의 매일이 되니까 \
          제가 이 집의 가정부가 된 것 같은 기분이 들었어요. 어제도 그릇이 쌓여 있길래 오늘은 꼭 해 달라고 했더니 도윤이가 알았다고만 하고 게임을 했어요. \
          결국 밤 열한 시에 제가 했고, 그걸 보고도 도윤이는 고맙다는 말 한마디 없이 잤어요. 아침에 그 얘기를 꺼냈더니 그깟 설거지 가지고 왜 그러냐고 했어요. \
          저한테는 그깟 설거지가 아니에요. 제가 부탁한 걸 가볍게 넘기는 게 반복되니까, 제 말이 이 사람한테 별로 중요하지 않은 것 같아서 서글퍼요. \
          청소도 마찬가지예요. 주말마다 같이 하기로 했는데 지난 세 번은 도윤이가 친구 약속이 있다고 빠졌어요. 저는 쉬는 날에도 혼자 집을 치우고 있었어요. \
          돈 문제도 아니고 시간 문제도 아니라, 같이 사는 집을 같이 돌본다는 느낌이 없는 게 제일 힘들어요. 바라는 건 크지 않아요. 약속한 건 지켜 주고, \
          못 지킬 것 같으면 미리 말해 주고, 제가 대신 했을 때 알아봐 주는 것. 그 정도면 돼요.\
          """,
          "도윤",
          """
          요즘 회사에서 큰 프로젝트를 맡아서 거의 매일 밤 아홉 시가 넘어서 들어와요. 들어오면 진짜 아무것도 하기 싫을 정도로 지쳐 있어요. \
          설거지를 미룬 건 맞아요. 그런데 안 하려는 게 아니라 다음 날 아침에 하려고 했던 건데, 아침에는 또 늦잠을 자서 못 하고 나가게 되더라고요. \
          어제 게임을 한 건 머리를 좀 식히려고 삼십 분만 하려던 거였어요. 끝나고 하려고 했는데 수아가 먼저 해 버려서 타이밍을 놓쳤어요. \
          고맙다는 말을 안 한 건 제가 잘못했어요. 근데 그때는 수아가 화난 얼굴로 그릇을 탁탁 내려놓고 있어서 말을 걸기가 무서웠어요. \
          아침에 그깟 설거지라고 한 건 말이 잘못 나온 거예요. 설거지가 별것 아니라는 게 아니라, 이걸로 이렇게까지 크게 싸울 일인가 싶어서 그랬어요. \
          주말 청소는 빠진 게 미안해요. 친구들도 이번 프로젝트 때문에 몇 달 못 보다가 겨우 잡은 약속이었어요. 미리 말했어야 했는데 말하면 싫은 소리 들을까 봐 \
          그냥 나가 버렸어요. 저도 같이 사는 집을 같이 돌보고 싶어요. 다만 지금처럼 바쁜 시기에는 원래 나눈 대로 하기가 솔직히 버거워요. \
          프로젝트가 끝나는 다음 달까지만이라도 나누는 방식을 잠깐 바꿨으면 좋겠는데, 그 얘기를 꺼내면 핑계 대는 걸로 들릴까 봐 말을 못 했어요.\
          """);

  @Test
  @DisplayName("실제 호출 시간과 토큰 수를 잰다")
  void measure() throws IOException {
    var properties =
        new AiProperties(
            System.getenv("ANTHROPIC_API_KEY"),
            System.getenv().getOrDefault("MODEL", "claude-sonnet-5-5"),
            Duration.ofMinutes(5),
            0,
            16000,
            "medium");
    List<String> lines = new ArrayList<>();
    lines.add("| 사례 | 종료 사유 | status | 걸린 시간 | 입력 | 출력 | 캐시 읽기 | 캐시 쓰기 |");
    lines.add("|---|---|---|---|---|---|---|---|");
    List<String> answers = new ArrayList<>();
    try (var interpreter = new AnthropicInterpreter(properties)) {
      for (var c :
          List.of(
              new Object[] {"짧은 글 1", SHORT},
              new Object[] {"짧은 글 2 (캐시 확인)", SHORT},
              new Object[] {"긴 글", LONG})) {
        String name = (String) c[0];
        long started = System.nanoTime();
        try {
          AiReply r = interpreter.interpret((Statements) c[1]);
          Answer a = r.answer();
          lines.add(
              "| %s | %s | %s | %.1f초 | %d | %d | %s | %s |"
                  .formatted(
                      name,
                      r.stopReason(),
                      a == null ? "-" : a.status(),
                      r.took().toMillis() / 1000.0,
                      r.inputTokens(),
                      r.outputTokens(),
                      r.cacheReadTokens(),
                      r.cacheWriteTokens()));
          if (a != null) {
            answers.add(
                "### %s\n\n- status: %s\n- message: %s\n- a.feeling: %s\n- b.feeling: %s\n- suggestion: %s\n"
                    .formatted(
                        name,
                        a.status(),
                        a.message(),
                        a.a() == null ? null : a.a().feeling(),
                        a.b() == null ? null : a.b().feeling(),
                        a.suggestion()));
          }
        } catch (RuntimeException e) {
          // 예외 메시지에는 답 원문이 들어갈 수 있어 클래스 이름만 남긴다.
          lines.add(
              "| %s | 예외 %s | - | %.1f초 | - | - | - | - |"
                  .formatted(
                      name, e.getClass().getSimpleName(), (System.nanoTime() - started) / 1e9));
        }
      }
    }
    Path out = Path.of("build", "real-call.md");
    Files.writeString(
        out,
        "모델: "
            + properties.model()
            + "\n\n"
            + String.join("\n", lines)
            + "\n\n"
            + String.join("\n", answers),
        StandardCharsets.UTF_8);
  }
}
