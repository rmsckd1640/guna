package com.guna.session;

/** A-01 응답. 번호만 넣는다. 글과 관계는 돌려주지 않는다 (R-20, R-24). */
public record CreateSessionResponse(String id) {}
