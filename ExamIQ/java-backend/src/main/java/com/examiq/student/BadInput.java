package com.examiq.student;

/** Thrown by validation code; ApiErrors turns it into HTTP 400 {"message": ...}. */
public class BadInput extends RuntimeException {
    public BadInput(String message) {
        super(message);
    }
}
