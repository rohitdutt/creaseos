package com.inningshq.creaseos.finance;

import com.inningshq.creaseos.common.ApiException;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Configuration
@EnableConfigurationProperties(RazorpayProperties.class)
public class GatewayConfig {

	@Bean
	PaymentGateway paymentGateway(RazorpayProperties props) {
		return props.live() ? new LiveGateway(props) : new MockGateway();
	}

	/** Local development and tests: order ids are made up, nothing leaves the process. */
	static final class MockGateway implements PaymentGateway {
		@Override
		public String createOrder(UUID orgId, long amountPaise, String receipt) {
			return "order_mock_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
		}

		@Override
		public String publicKeyId(UUID orgId) {
			return null;
		}
	}

	/** Razorpay Orders API. Not exercised by automated tests (needs live credentials). */
	static final class LiveGateway implements PaymentGateway {
		private final RazorpayProperties props;
		private final RestClient client = RestClient.builder().baseUrl("https://api.razorpay.com/v1").build();

		LiveGateway(RazorpayProperties props) {
			this.props = props;
		}

		@Override
		public String createOrder(UUID orgId, long amountPaise, String receipt) {
			RazorpayProperties.Account a = props.accountFor(orgId);
			if (a == null || a.keyId() == null || a.keySecret() == null) {
				throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENTS_NOT_CONFIGURED",
						"No Razorpay account is configured for this association");
			}
			try {
				JsonNode res = client.post().uri("/orders")
						.headers(h -> h.setBasicAuth(a.keyId(), a.keySecret()))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.body(java.util.Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt))
						.retrieve().body(JsonNode.class);
				return res.get("id").asString();
			} catch (RuntimeException e) {
				throw new ApiException(HttpStatus.BAD_GATEWAY, "GATEWAY_ERROR", "The payment gateway did not create the order");
			}
		}

		@Override
		public String publicKeyId(UUID orgId) {
			RazorpayProperties.Account a = props.accountFor(orgId);
			return a == null ? null : a.keyId();
		}
	}
}
