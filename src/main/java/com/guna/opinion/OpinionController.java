package com.guna.opinion;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 의견 보내기 API (설계서 4.2). */
@RestController
public class OpinionController {

  private final OpinionService opinions;

  public OpinionController(OpinionService opinions) {
    this.opinions = opinions;
  }

  /** A-07. */
  @PostMapping("/api/opinions")
  OpinionResponse save(@RequestBody OpinionRequest request) {
    opinions.save(request.text());
    return new OpinionResponse(true);
  }
}
