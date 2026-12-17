package com.guna.session;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 세션 API (설계서 4.2). */
@RestController
public class SessionController {

  private final SessionService sessions;

  public SessionController(SessionService sessions) {
    this.sessions = sessions;
  }

  /** A-01. 응답에는 번호만 넣는다. 글과 관계는 돌려주지 않는다 (R-20, R-24). */
  @PostMapping("/api/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse create(@RequestBody CreateRequest request) {
    return new CreatedResponse(sessions.create(request.name(), request.text(), request.relation()));
  }

  record CreateRequest(String text, String name, String relation) {}

  record CreatedResponse(String id) {}
}
