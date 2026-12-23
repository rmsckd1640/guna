package com.guna.common;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * 입력 크기 제한. 글자 수는 화면(JS {@code length}, {@code maxlength})과 같게 UTF-16 단위로 센다.
 *
 * @param textMax 글 최대 글자 수 (R-01)
 * @param nameMax 별칭 최대 글자 수 (R-02)
 * @param noteMax 한 줄 최대 글자 수 (R-06)
 * @param opinionMax 의견 최대 글자 수 (R-08)
 * @param bodyMax 요청 본문 최대 크기
 */
@ConfigurationProperties("guna.input")
public record InputLimits(int textMax, int nameMax, int noteMax, int opinionMax, DataSize bodyMax) {

  // 설정이 빠지거나 틀리면 첫 요청이 아니라 앱이 뜰 때 실패하게 한다.
  public InputLimits {
    if (textMax <= 0 || nameMax <= 0 || noteMax <= 0 || opinionMax <= 0) {
      throw new IllegalArgumentException("guna.input의 글자 수는 0보다 커야 합니다.");
    }
    if (bodyMax == null || bodyMax.toBytes() <= 0) {
      throw new IllegalArgumentException("guna.input.body-max는 0보다 커야 합니다.");
    }
  }
}
