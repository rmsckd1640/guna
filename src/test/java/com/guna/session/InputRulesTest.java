package com.guna.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.guna.common.ApiException;
import com.guna.common.InputLimits;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;

class InputRulesTest {

  private final InputRules rules =
      new InputRules(new InputLimits(2000, 8, 300, 500, DataSize.ofKilobytes(64)));

  private static void assertRejected(Runnable call, String detail) {
    assertThatThrownBy(call::run)
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> {
              assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
              assertThat(e.getBody().getDetail()).isEqualTo(detail);
            });
  }

  @Nested
  @DisplayName("글 (R-01, R-05)")
  class Text {

    @Test
    @DisplayName("앞뒤 공백을 빼고, 가운데 줄바꿈은 둔다")
    void strips() {
      assertThat(rules.text("  어제\n싸웠어요 \t")).isEqualTo("어제\n싸웠어요");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n\t", "<a_statement></a_statement>", " <B_STATEMENT> "})
    @DisplayName("비었거나 공백과 태그뿐이면 '내용을 적어주세요.'")
    void empty(String raw) {
      assertRejected(() -> rules.text(raw), InputRules.EMPTY_TEXT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u00A0", "\u202F", "\uFEFF", "\u3000", "\u2028"})
    @DisplayName("화면의 trim()이 빼는 공백만 있으면 빈 글로 본다")
    void jsWhitespace(String space) {
      assertRejected(() -> rules.text(space + space), InputRules.EMPTY_TEXT);
      assertThat(rules.text(space + "안녕" + space)).isEqualTo("안녕");
    }

    @Test
    @DisplayName("화면이 공백으로 보지 않는 U+0085는 그대로 둔다")
    void keepsNel() {
      assertThat(rules.text("안녕 \u0085")).isEqualTo("안녕 \u0085");
    }

    @Test
    @DisplayName("가운데 긴 공백이 있어도 다듬기가 빨리 끝난다")
    void longInnerSpaces() {
      String raw = "a" + " ".repeat(60_000) + "b";
      assertTimeoutPreemptively(
          Duration.ofSeconds(1),
          () -> assertRejected(() -> rules.text(raw), ApiException.DEFAULT_DETAIL));
    }

    @Test
    @DisplayName("2,000자는 받는다")
    void max() {
      assertThat(rules.text("가".repeat(2000))).hasSize(2000);
    }

    @Test
    @DisplayName("2,000자를 넘으면 '요청을 처리하지 못했어요.'")
    void tooLong() {
      assertRejected(() -> rules.text("가".repeat(2001)), ApiException.DEFAULT_DETAIL);
    }

    @Test
    @DisplayName("앞뒤 공백은 글자 수에 넣지 않는다")
    void maxAfterStrip() {
      assertThat(rules.text("  " + "가".repeat(2000) + "  ")).hasSize(2000);
    }

    @Test
    @DisplayName("이모지는 화면처럼 2자로 센다")
    void emojiCountsTwo() {
      assertThat(rules.text("😀".repeat(1000))).hasSize(2000);
      assertRejected(() -> rules.text("😀".repeat(1000) + "가"), ApiException.DEFAULT_DETAIL);
    }

    @Test
    @DisplayName("구분 태그를 지운다. 대소문자를 가리지 않는다")
    void removesTags() {
      assertThat(rules.text("<a_statement>안녕</A_STATEMENT><b_statement>x</b_statement>"))
          .isEqualTo("안녕x");
    }

    @Test
    @DisplayName("지운 자리에서 새로 생긴 태그도 지운다")
    void removesNestedTags() {
      assertThat(rules.text("<a_<a_statement>statement>안녕")).isEqualTo("안녕");
    }

    @Test
    @DisplayName("태그를 지운 뒤에 글자 수를 센다")
    void countsAfterTags() {
      assertThat(rules.text("<a_statement>" + "가".repeat(2000) + "</a_statement>")).hasSize(2000);
    }

    @Test
    @DisplayName("구분 태그가 아닌 꺾쇠는 그대로 둔다")
    void keepsOtherBrackets() {
      assertThat(rules.text("<3 너무 좋아 <b>")).isEqualTo("<3 너무 좋아 <b>");
    }
  }

  @Nested
  @DisplayName("별칭 (R-02, R-03)")
  class Name {

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
          "민수|민수",
          "  민수  |민수",
          "<민수>|민수",
          "민   수|민 수",
          "가나다라마바사아자|가나다라마바사아",
          "가나다라마바사 아|가나다라마바사",
          "가나다   라마바사아|가나다 라마바사",
        })
    @DisplayName("줄바꿈·탭·꺾쇠 지우기 → 공백 줄이기 → 앞뒤 공백 빼기 → 8자로 자르기 → 다시 앞뒤 공백 빼기")
    void trims(String raw, String expected) {
      assertThat(rules.name(raw, "A")).isEqualTo(expected);
    }

    @Test
    @DisplayName("줄바꿈, 탭은 공백으로 바꾸지 않고 지운다")
    void dropsLineBreaks() {
      assertThat(rules.name("민\n수", "A")).isEqualTo("민수");
      assertThat(rules.name("민\r\n수", "A")).isEqualTo("민수");
      assertThat(rules.name("민\t수", "A")).isEqualTo("민수");
      assertThat(rules.name("민\u2028수", "A")).isEqualTo("민수");
      assertThat(rules.name("민\u0085수", "A")).isEqualTo("민수");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n", "<>", "< >"})
    @DisplayName("비면 기본 이름을 쓴다")
    void fallback(String raw) {
      assertThat(rules.name(raw, "A")).isEqualTo("A");
      assertThat(rules.name(raw, "B")).isEqualTo("B");
    }

    @Test
    @DisplayName("전각 공백, 줄바꿈 없는 공백도 하나로 줄이고 앞뒤에서 뺀다")
    void unicodeSpaces() {
      assertThat(rules.name("\u3000민\u3000\u3000수\u00A0", "A")).isEqualTo("민 수");
    }

    @Test
    @DisplayName("이모지 가운데서 자르지 않는다")
    void cutsBeforeEmoji() {
      assertThat(rules.name("가나다라마바사😀", "A")).isEqualTo("가나다라마바사");
    }
  }

  @Nested
  @DisplayName("B의 별칭과 글 (R-04)")
  class B {

    @Test
    @DisplayName("별칭이 A와 다르면 받는다")
    void accepts() {
      assertThat(rules.b("민수", "지영", "글")).isEqualTo(new InputRules.Statement("지영", "글"));
    }

    @Test
    @DisplayName("별칭이 A와 같으면 받지 않는다")
    void sameName() {
      assertRejected(() -> rules.b("민수", "민수", "글"), InputRules.NAME_TAKEN);
    }

    @Test
    @DisplayName("다듬은 뒤 비교한다")
    void comparesAfterTrim() {
      assertRejected(() -> rules.b("민 수", " 민\t  수 ", "글"), InputRules.NAME_TAKEN);
    }

    @Test
    @DisplayName("대소문자를 구분한다")
    void caseSensitive() {
      assertThat(rules.b("Kim", "kim", "글").name()).isEqualTo("kim");
    }

    @Test
    @DisplayName("A가 별칭을 B로 적고 B가 비우면 받지 않는다")
    void aNamedB() {
      assertRejected(() -> rules.b("B", "", "글"), InputRules.NAME_TAKEN);
      assertRejected(() -> rules.b("B", null, "글"), InputRules.NAME_TAKEN);
    }

    @Test
    @DisplayName("둘 다 비우면 A와 B라서 받는다")
    void bothEmpty() {
      assertThat(rules.b(rules.a("", "글").name(), "", "글").name()).isEqualTo("B");
    }

    @Test
    @DisplayName("별칭이 같으면서 글도 비었으면 별칭 문구가 먼저 나온다")
    void nameCheckedFirst() {
      assertRejected(() -> rules.b("민수", "민수", ""), InputRules.NAME_TAKEN);
    }

    @Test
    @DisplayName("별칭이 다르고 글이 비었으면 글 문구가 나온다")
    void thenText() {
      assertRejected(() -> rules.b("민수", "지영", " "), InputRules.EMPTY_TEXT);
    }
  }

  @Nested
  @DisplayName("한 줄 (R-06)")
  class Note {

    @Test
    @DisplayName("300자를 넘으면 잘라서 쓴다")
    void cuts() {
      assertThat(rules.note("가".repeat(301))).hasSize(300);
      assertThat(rules.note("가".repeat(300))).hasSize(300);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("비면 없는 것으로 본다")
    void empty(String raw) {
      assertThat(rules.note(raw)).isNull();
    }

    @Test
    @DisplayName("앞뒤 공백을 뺀다")
    void strips() {
      assertThat(rules.note("  서운했어요 ")).isEqualTo("서운했어요");
    }
  }
}
