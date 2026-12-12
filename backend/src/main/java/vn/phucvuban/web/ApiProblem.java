package vn.phucvuban.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

public class ApiProblem extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final Map<String, Object> details;

    public ApiProblem(HttpStatus status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public ApiProblem(HttpStatus status, String code, String message, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public ProblemDetail body() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, getMessage());
        problem.setProperty("code", code);
        details.forEach(problem::setProperty);
        return problem;
    }

    public static ApiProblem missing(String message) {
        return new ApiProblem(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static ApiProblem conflict(String code, String message) {
        return new ApiProblem(HttpStatus.CONFLICT, code, message);
    }

    public static ApiProblem invalid(String code, String message) {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
