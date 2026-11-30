package com.inningshq.creaseos.player;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PlayerRepository extends JpaRepository<Player, UUID> {

	Optional<Player> findByQrToken(UUID qrToken);

	Optional<Player> findByPlayerCodeIgnoreCase(String playerCode);

	List<Player> findByUserIdIn(Collection<UUID> userIds);

	boolean existsByAadhaarHmac(String hmac);

	@Query("select p.id as id, u.fullName as name from Player p, com.inningshq.creaseos.user.User u "
			+ "where u.id = p.userId and p.id in :ids")
	List<NameRow> namesOf(Collection<UUID> ids);

	interface NameRow {
		UUID getId();

		String getName();
	}
}
