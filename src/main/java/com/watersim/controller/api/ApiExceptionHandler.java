package com.watersim.controller.api;

import com.watersim.config.Messages;
import com.watersim.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// API 에서 예외가 발생했을 때 "화면이 읽을 수 있는 JSON"으로 바꿔 응답하는 클래스
//
// @RestControllerAdvice : 지정한 패키지의 컨트롤러에서 발생한 예외를 한곳에서 처리한다
//                         (컨트롤러마다 try-catch 를 쓰지 않아도 된다)
// basePackages          : 이 패키지(controller.api)의 컨트롤러에만 적용한다. 화면용 컨트롤러에는 영향이 없다
// @ExceptionHandler     : 이 종류의 예외가 나면 아래 메서드가 실행된다
// @ResponseStatus       : 응답의 HTTP 상태 코드
//
// 예외 종류 -> 상태 코드
//   ResourceNotFoundException  -> 404 (없거나 내 것이 아님)
//   IllegalArgumentException   -> 400 (잘못된 값, 예: 목표 수위가 용량 초과)
//   IllegalStateException      -> 409 (지금 상태에서는 할 수 없음, 예: 이미 실행 중 / 실행 중이 아님)
// ResourceNotFoundException 은 IllegalArgumentException 의 자식이지만, 더 구체적인 쪽이 먼저 적용된다
@RestControllerAdvice(basePackages = "com.watersim.controller.api")
@RequiredArgsConstructor
public class ApiExceptionHandler {

    // 예외에 담긴 메시지 키를 지금 선택된 언어의 문구로 바꿔 준다 (한국어/일본어)
    private final Messages messages;

    // 오류 응답의 모양: { "message": "..." }
    public record ApiError(String message) {
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError handleNotFound(ResourceNotFoundException e) {
        return new ApiError(messages.get(e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleBadRequest(IllegalArgumentException e) {
        return new ApiError(messages.get(e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError handleConflict(IllegalStateException e) {
        return new ApiError(messages.get(e.getMessage()));
    }

    // 숫자 자리에 글자가 들어왔거나(targetLevel=abc), 꼭 필요한 값이 빠진 경우
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleBadParameter(Exception e) {
        return new ApiError(messages.get("error.request.invalid"));
    }
}
