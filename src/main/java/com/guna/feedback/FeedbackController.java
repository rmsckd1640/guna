package com.guna.feedback;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 응답 API (설계서 4.2). */
@RestController
public class FeedbackController {

  private final FeedbackService feedback;

  public FeedbackController(FeedbackService feedback) {
    this.feedback = feedback;
  }

  /** A-05. */
  @PostMapping("/api/sessions/{id}/feedback")
  FeedbackResponse save(@PathVariable String id, @RequestBody FeedbackRequest request) {
    feedback.save(id, request.who(), request.answer(), request.note());
    return new FeedbackResponse(true);
  }
}
