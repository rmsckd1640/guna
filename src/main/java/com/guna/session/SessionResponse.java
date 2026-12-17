package com.guna.session;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A-02 응답 (설계서 4.2). 칸은 항상 보내고 값이 없으면 {@code null}이다. 글, 한 줄, 관계는 넣지 않는다 (R-20, R-21, R-24).
 *
 * @param error {@code state}가 {@code error}일 때 화면에 보여 줄 문장 (S-07)
 * @param result {@code state}가 {@code done}일 때의 답
 * @param mock 예시 결과 모드면 {@code true}. 아니면 칸을 넣지 않는다 (설계서 4.2)
 */
public record SessionResponse(
    String id,
    String state,
    String aName,
    String bName,
    String error,
    Result result,
    @JsonInclude(JsonInclude.Include.NON_NULL) Boolean mock) {

  /** 일시적인 문제 (S-07). */
  public static final String TEMPORARY = "잠시 뒤 다시 시도해주세요. 두 사람의 글은 그대로 있어요.";

  /** 하루 상한, 계정 한도, 인증 실패 (S-07). */
  public static final String CAPACITY = "지금은 답을 만들 수 없어요. 나중에 다시 시도해주세요. 두 사람의 글은 그대로 있어요.";

  /** 답. 글 부족이면 {@code status}만 있고 나머지는 {@code null}이다. */
  public record Result(String status, Feeling a, Feeling b, String suggestion) {}

  /** 한 사람의 마음. */
  public record Feeling(String feeling) {}

  static SessionResponse from(SessionRow row, boolean example) {
    return new SessionResponse(
        row.id(),
        row.state(),
        row.aName(),
        row.bName(),
        error(row),
        result(row),
        example ? Boolean.TRUE : null);
  }

  private static String error(SessionRow row) {
    if (!"error".equals(row.state())) {
      return null;
    }
    return "capacity".equals(row.errorCode()) ? CAPACITY : TEMPORARY;
  }

  private static Result result(SessionRow row) {
    if (!"done".equals(row.state())) {
      return null;
    }
    if ("ok".equals(row.resultStatus())) {
      return new Result(
          "ok", new Feeling(row.aFeeling()), new Feeling(row.bFeeling()), row.suggestion());
    }
    return new Result("insufficient", null, null, null);
  }
}
