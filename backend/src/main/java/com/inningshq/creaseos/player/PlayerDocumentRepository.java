package com.inningshq.creaseos.player;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlayerDocumentRepository extends JpaRepository<PlayerDocument, UUID> {

	List<PlayerDocument> findByPlayerId(UUID playerId);

	Optional<PlayerDocument> findByIdAndPlayerId(UUID id, UUID playerId);
}
