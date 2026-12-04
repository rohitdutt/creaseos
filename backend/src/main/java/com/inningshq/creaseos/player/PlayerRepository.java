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

	boolean existsByAadhaarHmac(String hmac);

	@Query("select p.id as id, u.fullName as name, p.playerCode as code, p.kycStatus as kycStatus from Player p, com.inningshq.creaseos.user.User u "
			+ "where u.id = p.userId and p.id in :ids")
	List<NameRow> namesOf(Collection<UUID> ids);

	interface NameRow {
		UUID getId();

		String getName();

		String getCode();

		KycStatus getKycStatus();
	}

	/** Players holding an active PLAYER membership at {@code orgId} or anywhere below it; {@code q} is a LIKE pattern. */
	@Query(value = "SELECT p.* FROM players p JOIN users u ON u.id = p.user_id WHERE EXISTS ("
			+ "SELECT 1 FROM org_memberships m JOIN org_closure c ON c.descendant_id = m.org_id "
			+ "WHERE m.user_id = p.user_id AND m.role = 'PLAYER' AND m.status = 'ACTIVE' AND c.ancestor_id = :orgId) "
			+ "AND (:q IS NULL OR LOWER(u.full_name) LIKE :q OR LOWER(p.player_code) LIKE :q) "
			+ "ORDER BY u.full_name, p.player_code LIMIT 200", nativeQuery = true)
	List<Player> findInOrg(UUID orgId, String q);
}
