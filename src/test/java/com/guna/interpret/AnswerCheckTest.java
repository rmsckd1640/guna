package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AnswerCheckTest {

  @Test
  @DisplayName("정상 답은 통과한다. 영어가 섞여도 형식 실패가 아니다")
  void wellFormed() {
    assertThat(AnswerCheck.wellFormed(ok("Mina는 서운했어요", "B의 마음", "제안"))).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{", "}", "<", ">", "마음</br>", "','b':null}", " ", ""})
  @DisplayName("칸 안에 괄호나 태그가 섞이거나 칸이 비면 형식 실패다")
  void broken(String bad) {
    assertThat(AnswerCheck.wellFormed(ok(bad, "B", "제안"))).isFalse();
    assertThat(AnswerCheck.wellFormed(ok("A", bad, "제안"))).isFalse();
    assertThat(AnswerCheck.wellFormed(ok("A", "B", bad))).isFalse();
  }

  @Test
  @DisplayName("칸이 없거나 status가 정해진 값이 아니면 형식 실패다")
  void missing() {
    assertThat(AnswerCheck.wellFormed(null)).isFalse();
    assertThat(AnswerCheck.wellFormed(new Answer("ok", "", null, new Answer.Side("B"), "제안")))
        .isFalse();
    assertThat(AnswerCheck.wellFormed(ok(null, "B", "제안"))).isFalse();
    assertThat(AnswerCheck.wellFormed(new Answer("maybe", "", null, null, null))).isFalse();
    assertThat(AnswerCheck.wellFormed(new Answer(null, "", null, null, null))).isFalse();
  }

  @Test
  @DisplayName("형식이 맞지 않는 이유와 걸린 칸을 알려 준다. 줄바꿈은 괜찮고 널 문자 같은 제어 문자는 실패다")
  void problem() {
    assertThat(AnswerCheck.problem(ok("A", "B", "제안"))).isNull();
    assertThat(AnswerCheck.problem(ok("첫 줄\n둘째 줄", "B", "제안"))).isNull();
    assertThat(AnswerCheck.problem(new Answer("maybe", "", null, null, null)))
        .isEqualTo(new AnswerCheck.Problem("status", null));
    assertThat(AnswerCheck.problem(ok("A", " ", "제안")))
        .isEqualTo(new AnswerCheck.Problem("blank", "b_feeling"));
    assertThat(AnswerCheck.problem(ok("A", "B", "제안\u0000")))
        .isEqualTo(new AnswerCheck.Problem("control", "suggestion"));
    assertThat(AnswerCheck.problem(ok("A</br>", "B", "제안")))
        .isEqualTo(new AnswerCheck.Problem("bracket", "a_feeling"));
  }

  @Test
  @DisplayName("insufficient면 마음과 제안 칸은 보지 않는다")
  void insufficient() {
    assertThat(AnswerCheck.wellFormed(new Answer("Insufficient", "{", null, null, null))).isTrue();
    assertThat(AnswerCheck.status(new Answer("Insufficient", "", null, null, null)))
        .isEqualTo("insufficient");
  }

  @Test
  @DisplayName("답 만들기 설정이 틀리면 앱이 뜨지 않는다")
  void badRules() {
    Duration two = Duration.ofMinutes(2);
    Duration five = Duration.ofMinutes(5);
    Duration one = Duration.ofMinutes(1);
    assertThatCode(() -> new AnswerRules(10, 1, two, two, five, one)).doesNotThrowAnyException();
    assertThatThrownBy(() -> new AnswerRules(0, 1, two, two, five, one))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AnswerRules(10, -1, two, two, five, one))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AnswerRules(10, 1, null, two, five, one))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AnswerRules(10, 1, two, Duration.ofSeconds(-1), five, one))
        .isInstanceOf(IllegalArgumentException.class);
    // 다시 만들기를 시작하는 마감이 복구보다 앞서야 한다.
    assertThatThrownBy(() -> new AnswerRules(10, 1, two, two, two, one))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AnswerRules(10, 1, two, two, five, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Answer ok(String a, String b, String suggestion) {
    return new Answer("ok", "", new Answer.Side(a), new Answer.Side(b), suggestion);
  }
}
