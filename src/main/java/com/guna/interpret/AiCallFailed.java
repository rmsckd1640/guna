package com.guna.interpret;

/**
 * AI 호출이 답 없이 실패했다 (설계서 5.3). 원래 예외의 메시지에는 답 원문이나 서버 문장이 들어갈 수 있어 담지 않고, 상태 코드와 예외 클래스 이름만 남긴다
 * (R-22).
 *
 * @param kind 사용자에게 보일 오류 종류
 * @param status HTTP 상태 코드. 응답을 못 받았으면 {@code 0}
 * @param causeClass 원래 예외 클래스 이름
 */
public final class AiCallFailed extends RuntimeException {

  /** 오류 종류. 세션의 {@code error_code}에 그대로 들어간다. */
  public enum Kind {
    /** 잠시 뒤 다시 하면 될 수 있다. */
    TEMPORARY("temporary"),
    /** 운영자가 손보기 전까지 다시 해도 같다. */
    CAPACITY("capacity");

    private final String code;

    Kind(String code) {
      this.code = code;
    }

    public String code() {
      return code;
    }
  }

  private final Kind kind;
  private final int status;
  private final String causeClass;

  public AiCallFailed(Kind kind, int status, String causeClass) {
    super(
        "AI 호출 실패: " + kind.code() + ", status=" + status + ", " + causeClass, null, false, false);
    this.kind = kind;
    this.status = status;
    this.causeClass = causeClass;
  }

  public Kind kind() {
    return kind;
  }

  public int status() {
    return status;
  }

  public String causeClass() {
    return causeClass;
  }
}
