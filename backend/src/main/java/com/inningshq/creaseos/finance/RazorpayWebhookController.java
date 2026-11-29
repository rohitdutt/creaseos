package com.inningshq.creaseos.finance;

import com.inningshq.creaseos.finance.FinanceRepositories.TransactionRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Razorpay webhooks. The signature is checked against the secret of the association that owns the order named in the
 * payload; reading the order id before verifying has no side effects. Bad signature: 401. A verified event for an order
 * we do not know is acknowledged with 200 so Razorpay stops retrying.
 */
@RestController
@RequestMapping("/api/v1/webhooks")
public class RazorpayWebhookController {

	private static final Logger log = LoggerFactory.getLogger(RazorpayWebhookController.class);
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private final FinanceService service;
	private final TransactionRepository txns;
	private final RazorpayProperties props;

	public RazorpayWebhookController(FinanceService service, TransactionRepository txns, RazorpayProperties props) {
		this.service = service;
		this.txns = txns;
		this.props = props;
	}

	@PostMapping("/razorpay")
	public ResponseEntity<String> handle(@RequestBody byte[] body,
			@RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
		JsonNode root;
		try {
			root = MAPPER.readTree(body);
		} catch (RuntimeException e) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("invalid");
		}
		String event = text(root.path("event"));
		JsonNode payment = root.path("payload").path("payment").path("entity");
		JsonNode refund = root.path("payload").path("refund").path("entity");
		String orderId = text(payment.path("order_id"));
		String paymentId = text(payment.has("id") ? payment.path("id") : refund.path("payment_id"));

		UUID orgId = null;
		if (orderId != null) {
			orgId = txns.findByRazorpayOrderId(orderId).map(FinanceTransaction::getOrgId).orElse(null);
		} else if (paymentId != null) {
			orgId = txns.findByRazorpayPaymentId(paymentId).map(FinanceTransaction::getOrgId).orElse(null);
		}
		RazorpayProperties.Account account = props.accountFor(orgId);
		if (account == null || !WebhookSignature.valid(body, signature, account.webhookSecret())) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("invalid signature");
		}
		String outcome = switch (event == null ? "" : event) {
			case "payment.captured", "order.paid" -> orderId == null || paymentId == null ? "IGNORED"
					: service.onCaptured(orderId, paymentId, payment.path("amount").asLong());
			case "payment.failed" -> orderId == null ? "IGNORED" : service.onFailed(orderId);
			case "refund.processed" -> paymentId == null ? "IGNORED" : service.refundByPayment(paymentId);
			default -> "IGNORED";
		};
		log.info("Razorpay webhook {} -> {}", event, outcome);
		return ResponseEntity.ok(outcome);
	}

	private static String text(JsonNode n) {
		return n == null || n.isMissingNode() || n.isNull() ? null : n.asString();
	}
}
