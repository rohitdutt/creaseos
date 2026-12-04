package com.inningshq.creaseos.security;

import com.inningshq.creaseos.common.ApiException;
import jakarta.persistence.EntityManager;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Who operates the platform itself. Holding any organization role, SUPER_ADMIN included, grants nothing here. */
@Component
public class PlatformAdmins {

	public record Admin(UUID userId, String phone) {
	}

	private final EntityManager em;

	public PlatformAdmins(EntityManager em) {
		this.em = em;
	}

	public boolean contains(UUID userId) {
		Number n = (Number) em.createNativeQuery("SELECT COUNT(*) FROM platform_admins WHERE user_id = :u")
				.setParameter("u", userId).getSingleResult();
		return n.longValue() > 0;
	}

	public void require(UUID userId) {
		if (!contains(userId)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Platform administrator access is required");
		}
	}

	@Transactional
	public void add(UUID userId) {
		em.createNativeQuery("INSERT INTO platform_admins (user_id) VALUES (:u) ON DUPLICATE KEY UPDATE user_id = user_id")
				.setParameter("u", userId).executeUpdate();
	}

	@SuppressWarnings("unchecked")
	public List<Admin> all() {
		List<Object[]> rows = em.createNativeQuery("SELECT p.user_id, u.phone FROM platform_admins p "
				+ "JOIN users u ON u.id = p.user_id ORDER BY p.created_at, u.phone").getResultList();
		return rows.stream().map(r -> new Admin(toUuid(r[0]), (String) r[1])).toList();
	}

	private static UUID toUuid(Object o) {
		if (o instanceof UUID u) {
			return u;
		}
		ByteBuffer bb = ByteBuffer.wrap((byte[]) o);
		return new UUID(bb.getLong(), bb.getLong());
	}
}
