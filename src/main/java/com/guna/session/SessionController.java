package com.guna.session;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

  /** A-03. */
  @PostMapping("/api/sessions/{id}/b")
  SessionResponse submitB(@PathVariable String id, @RequestBody SubmitBRequest request) {
    return sessions.submitB(id, request.name(), request.text());
  }

  /** A-04. 본문은 읽지 않는다. */
  @PostMapping("/api/sessions/{id}/retry")
  SessionResponse retry(@PathVariable String id) {
    return sessions.retry(id);
  }

  /** A-02. */
  @GetMapping("/api/sessions/{id}")
  SessionResponse get(@PathVariable String id) {
    return sessions.get(id);
  }
}
