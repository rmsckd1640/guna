package com.guna.common;

import com.guna.ops.ErrorReports;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 전역 처리기를 거치지 않은 오류(필터 예외, {@code sendError})도 같은 모양으로 답한다. */
@RestController
public class ErrorPageController implements ErrorController {

  @RequestMapping("/error")
  ResponseEntity<ProblemDetail> error(HttpServletRequest request) {
    HttpStatusCode status =
        request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code
            ? HttpStatusCode.valueOf(code)
            : HttpStatus.INTERNAL_SERVER_ERROR;
    // 필터에서 난 예외는 전역 처리기를 거치지 않으므로 여기서 보낸다 (설계서 8).
    if (request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable e) {
      ErrorReports.exception(e);
    }
    return ResponseEntity.status(status)
        .body(ProblemDetail.forStatusAndDetail(status, ApiException.defaultDetail(status)));
  }
}
