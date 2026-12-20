package com.guna.common;

import com.guna.ops.ErrorReports;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 컨트롤러에서 난 모든 예외를 한국어 {@code detail}을 가진 {@link ProblemDetail}로 바꾼다. */
@RestControllerAdvice
public class ApiExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ProblemDetail> handleApi(ApiException e) {
    return respond(e.getStatusCode(), e.getBody().getDetail());
  }

  /** 깨진 JSON, 숫자 자리에 글자 같은 요청 문제. 스프링이 상태 코드를 붙이지 않는 예외라 따로 잡는다. */
  @ExceptionHandler({HttpMessageNotReadableException.class, TypeMismatchException.class})
  ResponseEntity<ProblemDetail> handleUnreadable(Exception e) {
    return respond(HttpStatus.BAD_REQUEST, ApiException.DEFAULT_DETAIL);
  }

  /** 스프링이 만든 오류(알 수 없는 주소, 405, 415 등)와 예상하지 못한 오류. */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> handleOther(Exception e) {
    if (e instanceof ErrorResponse spring) {
      // 405의 Allow, 415의 Accept 같은 스프링이 붙인 헤더는 그대로 둔다.
      return ResponseEntity.status(spring.getStatusCode())
          .headers(spring.getHeaders())
          .body(
              ProblemDetail.forStatusAndDetail(
                  spring.getStatusCode(), ApiException.defaultDetail(spring.getStatusCode())));
    }
    // 메시지에 사용자 글이 섞일 수 있어 예외 클래스 이름만 남긴다 (R-22).
    log.error("예상하지 못한 오류: {}", e.getClass().getName());
    ErrorReports.exception(e);
    return respond(HttpStatus.INTERNAL_SERVER_ERROR, ApiException.SERVER_DETAIL);
  }

  private static ResponseEntity<ProblemDetail> respond(HttpStatusCode status, String detail) {
    return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
  }
}
