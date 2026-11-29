package com.inningshq.creaseos.finance;

import java.util.UUID;

public interface PaymentGateway {

	/** Creates a gateway order for the given association's account and returns the gateway order id. */
	String createOrder(UUID orgId, long amountPaise, String receipt);

	/** Public key id the checkout widget needs, or null in mock mode. */
	String publicKeyId(UUID orgId);
}
