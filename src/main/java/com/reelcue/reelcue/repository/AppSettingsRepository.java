package com.reelcue.reelcue.repository;

import com.reelcue.reelcue.entity.AppSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppSettingsRepository extends JpaRepository<AppSettings, Long> {
}