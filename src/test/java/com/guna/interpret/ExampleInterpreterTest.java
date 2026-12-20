package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExampleInterpreterTest {

  @Test
  @DisplayName("설계서 9의 고정 예시 문장을 정상 답으로 준다")
  void sentences() {
    AiReply reply =
        new ExampleInterpreter(Duration.ZERO)
            .interpret(new Statements("민준", "A의 글", "지수", "B의 글", null));

    assertThat(reply.stopReason()).isEqualTo("end_turn");
    assertThat(reply.formatFailed()).isFalse();
    assertThat(AnswerCheck.wellFormed(reply.answer())).isTrue();
    assertThat(reply.answer().aFeeling()).isEqualTo("(예시 결과) 민준이 왜 그런 마음이었을지 여기에 한 문장으로 나와요.");
    assertThat(reply.answer().bFeeling()).isEqualTo("지수가 왜 그런 마음이었을지 여기에 한 문장으로 나와요.");
    assertThat(reply.answer().suggestion())
        .isEqualTo("민준과 지수 두 사람 모두에게 이렇게 해 보면 좋겠다는 제안이 여기에 한 문장으로 나와요.");
  }

  @ParameterizedTest
  @CsvSource({"민준, 이, 과", "지수, 가, 와", "A, 가, 와", "Mina, 가, 와", "곰1, 가, 와", "닭, 이, 과"})
  @DisplayName("이름 끝 글자에 받침이 있으면 이/과, 없거나 한글이 아니면 가/와를 붙인다")
  void particles(String name, String subject, String with) {
    assertThat(ExampleInterpreter.subject(name)).isEqualTo(subject);
    assertThat(ExampleInterpreter.with(name)).isEqualTo(with);
  }

  @Test
  @DisplayName("정한 시간만큼 기다린 뒤 답한다")
  void waits() {
    long started = System.nanoTime();
    new ExampleInterpreter(Duration.ofMillis(200))
        .interpret(new Statements("A", "글", "B", "글", null));
    assertThat(Duration.ofNanos(System.nanoTime() - started))
        .isGreaterThanOrEqualTo(Duration.ofMillis(200));
  }
}
