package com.krikbuzz.repository;

import com.krikbuzz.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface Users extends JpaRepository<User, String> {
  Optional<User> findByGoogleSubject(String subject);
  Optional<User> findByEmail(String email);
}
