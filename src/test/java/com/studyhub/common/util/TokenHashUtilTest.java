package com.studyhub.common.util;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TokenHashUtilTest {

	private final TokenHashUtil tokenHashUtil = new TokenHashUtil();

	@Test
	@DisplayName("같은 토큰은 항상 같은 해시가 나온다")
	void hash_sameToken_returnsSameHash() {
		// given
		String token = "sample-token";

		// when
		String firstToken = tokenHashUtil.hash(token);
		String secondToken = tokenHashUtil.hash(token);

		// then
		assertThat(firstToken).isEqualTo(secondToken);
	}

	@Test
	@DisplayName("다른 토큰은 다른 해시가 나온다")
	void hash_differentToken_returnsDifferentHash() {
		// given
		String token1 = "sample-token1";
		String token2 = "sample-token2";

		// when
		String hashToken1 = tokenHashUtil.hash(token1);
		String hashToken2 = tokenHashUtil.hash(token2);

		// then
		assertThat(hashToken1).isNotEqualTo(hashToken2);
	}

	@Test
	@DisplayName("해시 결과는 원문과 다르다")
	void hash_different_returnOriginal() {
		// given
		String token = "sample-token";

		// when
		String hashToken = tokenHashUtil.hash(token);

		// then
		assertThat(hashToken).isNotEqualTo(token);
	}

}