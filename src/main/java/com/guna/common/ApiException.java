package com.guna.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** 예상한 오류. 전역 처리기가 {@link ProblemDetail} 응답으로 바꾼다. */
public class ApiException extends ErrorResponseException {

  /** 명세서 1.7에 문장이 따로 없는 요청 오류(4xx)에 쓰는 문장. */
  public static final String DEFAULT_DETAIL = "요청을 처리하지 못했어요.";

  /** 서버 오류(5xx)에 쓰는 문장 (명세서 1.7). */
  public static final String SERVER_DETAIL = "잠시 문제가 생겼어요. 잠시 뒤 다시 시도해주세요.";

  public ApiException(HttpStatus status, String detail) {
    super(status, ProblemDetail.forStatusAndDetail(status, detail), null);
  }

  /** 상태 코드에 맞는 기본 문장. */
  public static String defaultDetail(HttpStatusCode status) {
    return status.is5xxServerError() ? SERVER_DETAIL : DEFAULT_DETAIL;
  }
}
