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

  /** A-01. */
  @PostMapping("/api/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  CreateSessionResponse create(@RequestBody CreateSessionRequest request) {
    return new CreateSessionResponse(
        sessions.create(request.name(), request.text(), request.relationText()));
  }
}
