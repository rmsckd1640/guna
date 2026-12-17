package com.guna.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** 예상한 오류. 전역 처리기가 {@link ProblemDetail} 응답으로 바꾼다. */
public class ApiException extends ErrorResponseException {

  /** 명세서 1.7에 문장이 없는 오류에 쓰는 문장. */
  public static final String DEFAULT_DETAIL = "요청을 처리하지 못했어요.";

  public ApiException(HttpStatus status, String detail) {
    super(status, ProblemDetail.forStatusAndDetail(status, detail), null);
  }
}
