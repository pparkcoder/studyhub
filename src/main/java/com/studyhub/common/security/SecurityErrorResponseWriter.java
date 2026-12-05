package com.studyhub.common.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.studyhub.common.exception.ErrorCode;
import com.studyhub.common.exception.ErrorResponse;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {

	private final ObjectMapper objectMapper;

	public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
		response.setStatus(errorCode.getStatus().value());    // 상태 코드 지정
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);    // 본문이 JSON이라고 알림
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());    // 한글이 깨지지 않게 UTF-8 지정
		response.getWriter()
			.write(
				objectMapper.writeValueAsString(ErrorResponse.of(errorCode)));    // ErrorResponse를 JSON 문자열로 바꿔 본문에 씀
	}

}
