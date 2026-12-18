package com.guna.interpret;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LongestCommonTest {

  @Test
  @DisplayName("옮겨 적은 글 표시는 공백을 빼고 똑같은 가장 긴 부분을 찾는다 (T-35, P-2)")
  void longestCommon() {
    assertThat(PromptSuiteTest.longestCommon("미리 말해 줬으면 좋겠어요", "미리말해줬으면 덜 속상했을 거예요"))
        .isEqualTo("미리말해줬으면");
    assertThat(PromptSuiteTest.longestCommon("전혀 다른 말", "겹치는 것 없음")).isEqualTo("");
    assertThat(PromptSuiteTest.longestCommon(null, "글")).isEqualTo("");
  }
}
