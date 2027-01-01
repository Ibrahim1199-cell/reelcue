package com.reelcue.reelcue.repository;

import com.reelcue.reelcue.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByLetterboxdUsernameIgnoreCase(String letterboxdUsername);
    boolean existsByLetterboxdUsernameIgnoreCase(String letterboxdUsername);
}