package com.studyhub.common.exception;

import org.hibernate.QueryTimeoutException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RestControllerAdvice
@RequiredArgsConstructor
@Slf4j
public class GlobalExceptionHandler {

	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException e) {
		ErrorCode errorCode = e.getErrorCode();
		return ResponseEntity.status(errorCode.getStatus())
			.body(new ErrorResponse(errorCode.getCode(), e.getMessage()));
	}

	// @Valid 검증 실패
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
		CommonErrorCode errorCode = CommonErrorCode.VALIDATION_ERROR;
		String message = e.getBindingResult().getFieldErrors()
			.stream()
			.findFirst()
			.map(FieldError::getDefaultMessage)
			.orElse(errorCode.getMessage());
		return ResponseEntity.status(errorCode.getStatus()).body(new ErrorResponse(errorCode.getCode(), message));
	}

	// @PreAuthorize 권한 검증 실패 (Exception 핸들러에 잡혀 500이 되지 않도록 403으로 변환)
	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException e) {
		CommonErrorCode errorCode = CommonErrorCode.FORBIDDEN;
		return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleException(Exception e) {
		log.error(e.getMessage(), e);
		CommonErrorCode errorCode = CommonErrorCode.INTERNAL_SERVER_ERROR;
		return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
	}

	// 메서드 파라미터 검증 실패 (@NotEmpty List, List 요소의 @Valid 등)
	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<ErrorResponse> handleHandlerMethodValidationException(HandlerMethodValidationException e) {
		CommonErrorCode errorCode = CommonErrorCode.VALIDATION_ERROR;
		String message = e.getAllErrors()
			.stream()
			.findFirst()
			.map(MessageSourceResolvable::getDefaultMessage)
			.orElse(errorCode.getMessage());
		return ResponseEntity.status(errorCode.getStatus()).body(new ErrorResponse(errorCode.getCode(), message));
	}

	// 요청 본문을 객체로 변환하지 못한 경우 (enum에 없는 값, 타입 불일치, 잘못된 JSON, 본문 없음)
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
		CommonErrorCode errorCode = CommonErrorCode.INVALID_REQUEST_BODY;
		return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
	}

	// Redis 예외 처리
	@ExceptionHandler({RedisConnectionFailureException.class, QueryTimeoutException.class})
	public ResponseEntity<ErrorResponse> handleRedisUnavailableException(DataAccessException e) {
		log.error(e.getMessage(), e);
		CommonErrorCode errorCode = CommonErrorCode.SERVICE_UNAVAILABLE;
		return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
	}
}
