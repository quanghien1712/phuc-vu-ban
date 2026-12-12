package vn.phucvuban.web;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(ApiProblem.class)
    ProblemDetail business(ApiProblem error) {
        return error.body();
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException error) {
        var field = error.getBindingResult().getFieldError();
        String detail = field == null ? "Kiểm tra lại thông tin đã nhập." : field.getDefaultMessage();
        return ApiProblem.invalid("INVALID_INPUT", detail).body();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail invalidRequest() {
        return new ApiProblem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Dữ liệu gửi lên không đúng định dạng.").body();
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ConcurrencyFailureException.class})
    ProblemDetail conflictedWrite() {
        return ApiProblem.conflict("WRITE_CONFLICT", "Dữ liệu vừa thay đổi. Hãy tải lại và kiểm tra trước khi thử lại.").body();
    }
}
