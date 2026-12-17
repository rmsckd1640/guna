package com.guna.feedback;

/** A-05 응답. 받은 한 줄은 다시 내려주지 않는다 (R-21). */
public record FeedbackResponse(boolean ok) {}
