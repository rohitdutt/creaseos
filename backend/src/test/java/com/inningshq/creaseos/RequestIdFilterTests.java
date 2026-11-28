package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.common.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTests {

	@Test
	void generatesIdWhenAbsentAndKeepsSafeClientId() throws Exception {
		var filter = new RequestIdFilter();
		var res = new MockHttpServletResponse();
		filter.doFilter(new MockHttpServletRequest(), res, new MockFilterChain());
		assertThat(res.getHeader(RequestIdFilter.HEADER)).isNotBlank();

		var req = new MockHttpServletRequest();
		req.addHeader(RequestIdFilter.HEADER, "abc-123");
		var res2 = new MockHttpServletResponse();
		filter.doFilter(req, res2, new MockFilterChain());
		assertThat(res2.getHeader(RequestIdFilter.HEADER)).isEqualTo("abc-123");

		var bad = new MockHttpServletRequest();
		bad.addHeader(RequestIdFilter.HEADER, "bad id\nwith newline");
		var res3 = new MockHttpServletResponse();
		filter.doFilter(bad, res3, new MockFilterChain());
		assertThat(res3.getHeader(RequestIdFilter.HEADER)).doesNotContain("\n").isNotEqualTo("bad id\nwith newline");
	}
}
