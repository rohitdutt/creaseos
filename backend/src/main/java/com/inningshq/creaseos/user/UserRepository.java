package com.inningshq.creaseos.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

	Optional<User> findByPhone(String phone);

	Optional<User> findByEmail(String email);

	boolean existsByPhone(String phone);

	boolean existsByEmail(String email);
}
