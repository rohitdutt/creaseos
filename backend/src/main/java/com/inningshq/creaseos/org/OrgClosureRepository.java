package com.inningshq.creaseos.org;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/**
 * Maintains the org_closure table (ancestor, descendant, depth). Every org has a depth-0 row to itself.
 * All methods must run inside the caller's transaction.
 */
@Repository
public class OrgClosureRepository {

	private final EntityManager em;

	public OrgClosureRepository(EntityManager em) {
		this.em = em;
	}

	/** Adds the self row plus one row per ancestor of the parent. */
	public void insertForNewOrg(UUID orgId, UUID parentId) {
		em.createNativeQuery("INSERT INTO org_closure (ancestor_id, descendant_id, depth) VALUES (:id, :id, 0)")
				.setParameter("id", orgId).executeUpdate();
		if (parentId != null) {
			em.createNativeQuery("INSERT INTO org_closure (ancestor_id, descendant_id, depth) "
					+ "SELECT c.ancestor_id, :id, c.depth + 1 FROM org_closure c WHERE c.descendant_id = :parent")
					.setParameter("id", orgId).setParameter("parent", parentId).executeUpdate();
		}
	}

	/** True when {@code descendant} is {@code ancestor} itself or lies below it. Takes a locking read. */
	public boolean isSelfOrDescendantForUpdate(UUID ancestor, UUID descendant) {
		Number n = (Number) em.createNativeQuery("SELECT COUNT(*) FROM org_closure "
				+ "WHERE ancestor_id = :a AND descendant_id = :d FOR UPDATE")
				.setParameter("a", ancestor).setParameter("d", descendant).getSingleResult();
		return n.longValue() > 0;
	}

	/** Takes row locks on the given orgs in a stable order so concurrent moves serialize instead of deadlocking. */
	public void lockOrgs(UUID a, UUID b) {
		em.createNativeQuery("SELECT id FROM organizations WHERE id IN (:a, :b) ORDER BY id FOR UPDATE")
				.setParameter("a", a).setParameter("b", b == null ? a : b).getResultList();
	}

	/** Detaches the subtree rooted at {@code orgId} from its old ancestors. */
	public void detachSubtree(UUID orgId) {
		em.createNativeQuery("DELETE d FROM org_closure d "
				+ "JOIN org_closure sub ON d.descendant_id = sub.descendant_id AND sub.ancestor_id = :org "
				+ "JOIN org_closure anc ON d.ancestor_id = anc.ancestor_id AND anc.descendant_id = :org AND anc.ancestor_id <> :org")
				.setParameter("org", orgId).executeUpdate();
	}

	/** Attaches the subtree rooted at {@code orgId} below {@code newParentId}. */
	public void attachSubtree(UUID orgId, UUID newParentId) {
		em.createNativeQuery("INSERT INTO org_closure (ancestor_id, descendant_id, depth) "
				+ "SELECT sup.ancestor_id, sub.descendant_id, sup.depth + sub.depth + 1 "
				+ "FROM org_closure sup JOIN org_closure sub ON sub.ancestor_id = :org "
				+ "WHERE sup.descendant_id = :parent")
				.setParameter("org", orgId).setParameter("parent", newParentId).executeUpdate();
	}

	/** Rewrites org_path of the whole subtree after the root moved from {@code oldPath} to {@code newPath}. */
	public void rewritePaths(UUID orgId, String oldPath, String newPath) {
		em.createNativeQuery("UPDATE organizations o JOIN org_closure c ON c.descendant_id = o.id AND c.ancestor_id = :org "
				+ "SET o.org_path = CONCAT(:newPath, SUBSTRING(o.org_path, CHAR_LENGTH(:oldPath) + 1)), "
				+ "o.version = o.version + 1, o.updated_at = CURRENT_TIMESTAMP(6)")
				.setParameter("org", orgId).setParameter("newPath", newPath).setParameter("oldPath", oldPath)
				.executeUpdate();
	}

	public void setParent(UUID orgId, UUID parentId) {
		em.createNativeQuery("UPDATE organizations SET parent_org_id = :p WHERE id = :org")
				.setParameter("p", parentId).setParameter("org", orgId).executeUpdate();
	}

	/** Bulk native updates bypass the persistence context; drop stale entities before reading them again. */
	public void flushAndClear() {
		em.flush();
		em.clear();
	}

	public int depth(UUID ancestor, UUID descendant) {
		Object r = em.createNativeQuery("SELECT depth FROM org_closure WHERE ancestor_id = :a AND descendant_id = :d")
				.setParameter("a", ancestor).setParameter("d", descendant).getResultStream().findFirst().orElse(-1);
		return ((Number) r).intValue();
	}
}
