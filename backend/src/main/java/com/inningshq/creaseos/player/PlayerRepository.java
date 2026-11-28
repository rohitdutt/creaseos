package com.inningshq.creaseos.player;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlayerRepository extends JpaRepository<Player, UUID> {

	Optional<Player> findByQrToken(UUID qrToken);

	boolean existsByAadhaarHmac(String hmac);
}
