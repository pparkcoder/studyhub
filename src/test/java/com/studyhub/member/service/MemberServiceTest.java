package com.studyhub.member.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.studyhub.common.exception.BusinessException;
import com.studyhub.common.exception.MemberErrorCode;
import com.studyhub.common.security.TokenInvalidator;
import com.studyhub.member.domain.Member;
import com.studyhub.member.domain.Role;
import com.studyhub.member.dto.request.SignUpRequest;
import com.studyhub.member.dto.request.WithdrawRequest;
import com.studyhub.member.dto.response.SignUpResponse;
import com.studyhub.member.port.ReservationQueryPort;
import com.studyhub.member.repository.MemberRepository;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {
	@Mock
	private MemberRepository memberRepository;

	@Mock
	private PasswordEncoder passwordEncoder;

	@Mock
	private ReservationQueryPort reservationQueryPort;

	@Mock
	TokenInvalidator tokenInvalidator;

	@InjectMocks
	MemberService memberService;

	@Test
	@DisplayName("이미 사용 중인 username이면 DUPLICATE_USERNAME 예외가 발생한다")
	void duplicateUsername() {
		SignUpRequest request = mock(SignUpRequest.class);
		given(request.getUsername()).willReturn("user1");
		given(memberRepository.findByUsername("user1")).willReturn(Optional.of(mock(Member.class)));

		assertThatThrownBy(() -> memberService.signup(request)) // signup을 호출하면 예외가 던져져야 한다
			.isInstanceOf(BusinessException.class) // 던져진 예외의 종류가 BusinessException
			.extracting("errorCode").isEqualTo(MemberErrorCode.DUPLICATE_USERNAME); // 예외 안의 오류 코드가 DUPLICATE_USERNAME

		verify(memberRepository, never()).save(any());
	}

	@Test
	@DisplayName("정상 가입")
	void signup_success() {
		// given
		SignUpRequest request = mock(SignUpRequest.class);
		given(request.getUsername()).willReturn("user1");
		given(request.getNickname()).willReturn("nickname1");
		given(request.getEmail()).willReturn("test@test.com");
		given(request.getRole()).willReturn(Role.MEMBER);
		given(request.getPassword()).willReturn("pw1234");
		given(memberRepository.findByUsername("user1")).willReturn(Optional.empty());
		given(passwordEncoder.encode("pw1234")).willReturn("encoded_pw");

		Member savedMember = mock(Member.class);
		given(savedMember.getId()).willReturn(1L);
		given(memberRepository.save(any(Member.class))).willReturn(savedMember);

		// when
		SignUpResponse response = memberService.signup(request);

		// then
		assertThat(response.getMemberId()).isEqualTo(1L);
		ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
		verify(memberRepository).save(captor.capture());
		assertThat(captor.getValue().getPassword()).isEqualTo("encoded_pw");
	}

	@Test
	@DisplayName("탈퇴 시 비밀번호가 틀리면 PASSWORD_MISMATCH 예외가 발생한다")
	void withdraw_wrongPassword_throwsException() {
		// given
		Long memberId = 1L;
		WithdrawRequest request = mock(WithdrawRequest.class);
		given(request.getPassword()).willReturn("wrong_pw");

		Member member = mock(Member.class);
		given(member.getPassword()).willReturn("encoded_pw");
		given(memberRepository.findById(memberId)).willReturn(Optional.of(member));
		given(passwordEncoder.matches("wrong_pw", "encoded_pw")).willReturn(false);

		// when & then
		assertThatThrownBy(() -> memberService.withdraw(memberId, request, "Bearer Token"))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(MemberErrorCode.PASSWORD_MISMATCH);

		verify(member, never()).withdraw();
		verify(tokenInvalidator, never()).invalidate(any(), any());
	}
}